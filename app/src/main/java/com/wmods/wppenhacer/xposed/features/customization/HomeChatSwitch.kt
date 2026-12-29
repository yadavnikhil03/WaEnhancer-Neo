package com.wmods.wppenhacer.xposed.features.customization

import android.os.SystemClock
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.core.view.children
import androidx.core.view.isVisible
import com.wmods.wppenhacer.ui.widget.ChatSwitchView
import com.wmods.wppenhacer.xposed.utils.DesignUtils
import com.wmods.wppenhacer.xposed.utils.Utils
import java.lang.reflect.Method
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shows chats, groups and businesses as a switch in the title bar of the home screen. The [tabs],
 * the chats first, stay pages of the [pager], next to each other, but share one tab in the bottom
 * bar. Until everything it needs is found, nothing changes and all of them keep their own tab.
 */
class HomeChatSwitch(
    private val pager: ViewGroup,
    private val tabs: List<Int>,
    private val currentItem: Method,
    private val showPage: Method
) : ViewTreeObserver.OnPreDrawListener {

    private val headerId = Utils.getID("header", "id")
    private val toolbarId = Utils.getID("toolbar", "id")
    private val barId = Utils.getID("bottom_nav", "id")
    private var toolbar: ViewGroup? = null
    private var bar: View? = null
    private var menu: Menu? = null
    private var view: ChatSwitchView? = null
    private var counts = emptyMap<Int, Int>()

    /** The place of each of the [tabs] in the pager. */
    private val pages = IntArray(tabs.size)
    private var lastPage = -1
    private var pageChangedAt = 0L
    private val place = IntArray(2)
    private val parentPlace = IntArray(2)

    private val page get() = currentItem.invoke(pager) as Int
    private val chats get() = SeparateGroup.tabs.indexOf(SeparateGroup.CHATS)

    /** Whether the switch has taken the place of the tabs. */
    val isActive get() = view != null

    fun attach() {
        detach()
        pager.viewTreeObserver.addOnPreDrawListener(this)
    }

    fun detach() {
        pager.viewTreeObserver.removeOnPreDrawListener(this)
    }

    /** [value] has the number of unread chats for each of the tabs. */
    fun setCounts(value: Map<Int, Int>) {
        counts = value
        tabs.forEachIndexed { index, tab -> view?.setCount(index, value[tab] ?: 0) }
    }

    override fun onPreDraw(): Boolean {
        // A home screen that is built differently must not take the app down.
        runCatching { update() }.onFailure { detach() }
        return true
    }

    /** Finds the [pages] and returns whether they are next to each other. */
    private fun locate(): Boolean {
        for (index in tabs.indices) {
            pages[index] = SeparateGroup.tabs.indexOf(tabs[index])
            if (pages[index] < 0) return false
        }
        val step = pages[1] - pages[0]
        return abs(step) == 1 && pages.indices.all { pages[it] == pages[0] + it * step }
    }

    private fun update() {
        if (pager.width == 0 || !pager.isShown || !locate()) return
        val first = pages.first()
        val last = pages.last()
        val switch = view ?: create() ?: return

        val current = page
        if (current != lastPage) {
            lastPage = current
            pageChangedAt = SystemClock.uptimeMillis()
        }
        syncBar()

        val scrolled = pager.scrollX.toFloat() / pager.width
        switch.position = if (last > first) scrolled - first else first - scrolled
        val away = max(0f, max(min(first, last) - scrolled, scrolled - max(first, last)))
        val toolbar = toolbar ?: return
        val visible = away < FADE && toolbar.isShown && !isCovered(switch)
        val visibility = if (visible) View.VISIBLE else View.INVISIBLE
        if (switch.visibility != visibility) switch.visibility = visibility
        setAlpha(switch, 1 - away / FADE)
        for (child in toolbar.children) {
            if (isTitle(child)) setAlpha(child, (away - FADE) / (1 - FADE))
        }
        if (visible) align(switch, toolbar)
    }

    private fun setAlpha(view: View, alpha: Float) {
        val value = alpha.coerceIn(0f, 1f)
        if (abs(view.alpha - value) > 0.004f || (value == 0f || value == 1f) && view.alpha != value) {
            view.alpha = value
        }
    }

    private fun isMenu(view: View) = view.javaClass.name.endsWith("ActionMenuView")

    private fun isTitle(view: View) = !isMenu(view) && view !is ImageButton

    private fun create(): ChatSwitchView? {
        val root = pager.rootView
        val header = root.findViewById<View>(headerId) ?: return null
        val parent = header.parent as? FrameLayout ?: return null
        val toolbar = header.findViewById<ViewGroup>(toolbarId) ?: return null
        val bar = root.findViewById<View>(barId) ?: return null
        val menu = bar.javaClass.getMethod("getMenu").invoke(bar) as? Menu ?: return null
        val titles = tabs.map {
            menu.findItem(it)?.title?.toString()?.takeIf(String::isNotBlank) ?: return null
        }
        val switch = ChatSwitchView(
            pager.context, titles, DesignUtils.isNightMode(), DesignUtils.getUnSeenColor()
        ) { index ->
            val target = pages[index]
            // The page that is open already scrolls to its start, as with the bottom bar.
            if (target == page) pager.javaClass.getMethod("setCurrentItem", Int::class.javaPrimitiveType)
                .invoke(pager, target)
            else showPage.invoke(pager, target, true)
        }
        // The pages do not turn around in languages that are written from right to left.
        switch.layoutDirection =
            if (pages[1] > pages[0]) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
        val params = FrameLayout.LayoutParams(0, Utils.dipToPixels(HEIGHT_DP), Gravity.TOP or Gravity.START)
        params.marginStart = Utils.dipToPixels(SIDE_DP)
        switch.layoutParams = params
        switch.elevation = header.elevation
        switch.outlineProvider = null
        parent.addView(switch, parent.indexOfChild(header) + 1)
        this.toolbar = toolbar
        this.bar = bar
        this.menu = menu
        view = switch
        setCounts(counts)
        return switch
    }

    private fun align(switch: View, toolbar: ViewGroup) {
        val menuView = toolbar.children.firstOrNull { isMenu(it) && it.isVisible && it.width > 0 }
        val rtl = toolbar.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val free = when {
            menuView == null -> toolbar.width
            rtl -> toolbar.width - menuView.right
            else -> menuView.left
        }
        val room = min(free - Utils.dipToPixels(SIDE_DP + GAP_DP), Utils.dipToPixels(MAX_CELL_DP * tabs.size))
        (switch as ChatSwitchView).setRoom(room)
        toolbar.getLocationInWindow(place)
        (switch.parent as View).getLocationInWindow(parentPlace)
        val y = place[1] - parentPlace[1] + (toolbar.height - switch.height) / 2f - switch.top
        if (abs(switch.translationY - y) > 0.5f) switch.translationY = y
    }

    /** The search opens over the title bar. */
    private fun isCovered(switch: View): Boolean {
        val parent = switch.parent as ViewGroup
        val x = switch.left + switch.width / 2f
        val y = switch.y + switch.height / 2f
        return (parent.indexOfChild(switch) + 1 until parent.childCount).map(parent::getChildAt).any {
            it.isVisible && it.alpha > 0 && x > it.x && x < it.x + it.width && y > it.y && y < it.y + it.height
        }
    }

    /** Only the chats have a tab in the bar, so it is marked for the others too. */
    fun syncBar() {
        val menu = menu ?: return
        for (index in 1 until tabs.size) {
            menu.findItem(tabs[index])?.let { if (it.isVisible) it.isVisible = false }
            bar?.findViewById<View>(tabs[index])?.let { if (it.isVisible) it.visibility = View.GONE }
        }
        val tab = SeparateGroup.tabs.getOrNull(page)
        if (tab == SeparateGroup.CHATS || tab !in tabs) return
        val chatsItem = menu.findItem(SeparateGroup.CHATS) ?: return
        if (!chatsItem.isChecked) chatsItem.isChecked = true
    }

    /**
     * After a swipe from the next page WhatsApp selects the tab of the chats, which is marked already.
     * It would take that for a second tap and scroll the list to its start.
     */
    fun isFalseTap(target: Int): Boolean {
        if (!isActive || target != chats || page != target) return false
        return lastPage != target || SystemClock.uptimeMillis() - pageChangedAt < SETTLE_MS
    }

    private companion object {
        const val HEIGHT_DP = 44f
        const val SIDE_DP = 16f
        const val GAP_DP = 10f
        const val MAX_CELL_DP = 130f
        const val FADE = 0.45f
        const val SETTLE_MS = 300L
    }
}
