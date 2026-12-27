package com.wmods.wppenhacer.xposed.features.customization

import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.wmods.wppenhacer.ui.widget.GlassBarLayout
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.ViewHookDispatcher
import com.wmods.wppenhacer.xposed.utils.Utils
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.min

class FloatingBottomBar(loader: ClassLoader, preferences: SharedPreferences) :
    Feature(loader, preferences) {

    companion object {
        private const val CORNER_RADIUS_DP = 64f
        private const val SIDE_MARGIN_DP = 12f
        private const val BOTTOM_MARGIN_DP = 16f
        private const val ELEVATION_DP = 4f
        private const val BACKGROUND_ALPHA = 0.90f
        private const val STROKE_ALPHA = 0.40f
        private const val GLASS_SIDE_MARGIN_DP = 16f
        private const val GLASS_BOTTOM_MARGIN_DP = 4f
        private const val OLD_DEFAULT_RADIUS_DP = 24
        private const val FAB_GAP_DP = 8f
        private val FAB_RESOURCE_NAMES = arrayOf("fab", "fab_second", "extended_mini_fab")
    }

    private val processedBars = WeakHashMap<ViewGroup, Boolean>()
    private val setupAttempts = WeakHashMap<ViewGroup, Int>()
    private val baseBottomPadding = WeakHashMap<ViewGroup, Int>()
    private val paddingGuarded = WeakHashMap<ViewGroup, Boolean>()
    private val fabLiftListeners = WeakHashMap<View, ViewTreeObserver.OnPreDrawListener>()
    private var fabIds: Set<Int> = emptySet()

    override fun doHook() {
        if (!xprefs.getBoolean("floating_bottom_bar", false)) return

        val bottomNavId = Utils.getID("bottom_nav", "id")
        if (bottomNavId <= 0) return
        fabIds = FAB_RESOURCE_NAMES.mapNotNull { name ->
            Utils.getID(name, "id").takeIf { id -> id > 0 }
        }.toSet()

        ViewHookDispatcher.onAttachedToWindow(this) { view ->
            if (view.id == bottomNavId) {
                val bar = view as? ViewGroup ?: return@onAttachedToWindow
                scheduleSetup(bar)
                return@onAttachedToWindow
            }
            if (view.id in fabIds) {
                view.post { trackFab(view) }
            }
        }

        ViewHookDispatcher.onDetachedFromWindow(this) { view ->
            if (view.id in fabIds) {
                untrackFab(view)
                return@onDetachedFromWindow
            }
            if (view.id != bottomNavId) return@onDetachedFromWindow
            val bar = view as? ViewGroup ?: return@onDetachedFromWindow
            setupAttempts.remove(bar)
            processedBars.remove(bar)
        }
    }

    private fun scheduleSetup(bar: ViewGroup) {
        if (processedBars.containsKey(bar)) {
            ensureBarOverlay(bar)
            return
        }

        bar.post {
            if (setupFloatingBar(bar)) {
                processedBars[bar] = true
                setupAttempts.remove(bar)
                return@post
            }
            retrySetup(bar)
        }
    }

    private fun retrySetup(bar: ViewGroup) {
        val attempt = setupAttempts[bar] ?: 0
        if (attempt >= 3) return
        setupAttempts[bar] = attempt + 1
        bar.postDelayed({
            if (processedBars.containsKey(bar)) return@postDelayed
            if (setupFloatingBar(bar)) {
                processedBars[bar] = true
                setupAttempts.remove(bar)
            } else {
                retrySetup(bar)
            }
        }, 100L)
    }

    private fun ensureBarOverlay(bar: ViewGroup) {
        val container = bar.parent as? ViewGroup ?: return
        if (container.parent !is FrameLayout) {
            bar.post { setupFloatingBar(bar) }
        }
    }

    private fun setupFloatingBar(bar: ViewGroup): Boolean {
        try {
            val container = bar.parent as? ViewGroup ?: return false
            val rootView = findRootView(bar) ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setupGlassBar(rootView, container, bar)
                trackFabs(rootView)
                return true
            }
            if (container.parent === rootView) {
                updateOverlayLayout(rootView, container, bar)
                applyTransparentShadowStyle(container, bar)
                trackFabs(rootView)
                return true
            }

            (container.parent as? ViewGroup)?.removeView(container)

            val rootParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM
                bottomMargin = navigationBarInset(rootView) + Utils.dipToPixels(BOTTOM_MARGIN_DP)
            }
            rootView.addView(container, rootParams)

            applyTransparentShadowStyle(container, bar)
            trackFabs(rootView)

            logDebug("FloatingBottomBar applied as overlay")
            return true
        } catch (e: Throwable) {
            log(e)
            return false
        }
    }

    private fun updateOverlayLayout(rootView: FrameLayout, container: ViewGroup, bar: ViewGroup) {
        val params = container.layoutParams as? FrameLayout.LayoutParams ?: return
        val bottomMargin = navigationBarInset(rootView) + Utils.dipToPixels(BOTTOM_MARGIN_DP)
        if (params.gravity != Gravity.BOTTOM
            || params.width != ViewGroup.LayoutParams.MATCH_PARENT
            || params.height != ViewGroup.LayoutParams.WRAP_CONTENT
            || params.bottomMargin != bottomMargin
        ) {
            params.gravity = Gravity.BOTTOM
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            params.bottomMargin = bottomMargin
            container.layoutParams = params
        }
        val barParams = bar.layoutParams
        if (barParams.width != ViewGroup.LayoutParams.MATCH_PARENT
            || barParams.height != ViewGroup.LayoutParams.WRAP_CONTENT
        ) {
            barParams.width = ViewGroup.LayoutParams.MATCH_PARENT
            barParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            bar.layoutParams = barParams
        }
    }

    private fun navigationBarInset(view: View): Int {
        return ViewCompat.getRootWindowInsets(view)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())
            ?.bottom ?: 0
    }

    private fun findRootView(startView: View): FrameLayout? {
        var current: View? = startView
        var lastFrameLayout: FrameLayout? = null
        while (current != null) {
            if (current is FrameLayout) {
                lastFrameLayout = current
            }
            current = current.parent as? View
        }
        return lastFrameLayout
    }


    private fun applyTransparentShadowStyle(container: ViewGroup, bar: ViewGroup) {
        container.setBackgroundColor(Color.TRANSPARENT)

        val parent = container.parent as? ViewGroup
        parent?.clipChildren = false
        parent?.clipToPadding = false
        container.clipChildren = false
        container.clipToPadding = false

        val dividerId = Utils.getID("bottom_nav_divider", "id")
        if (dividerId > 0) {
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                if (child.id == dividerId) {
                    child.visibility = View.GONE
                    break
                }
            }
        }

        val barColor = resolveBarColor(bar)
        val radius = cornerRadius()
        bar.background = createPlainBackground(barColor, radius)
        bar.outlineProvider = ViewOutlineProvider.BACKGROUND
        bar.clipToOutline = true
        bar.elevation = Utils.dipToPixels(ELEVATION_DP).toFloat()

        val sideMargin = Utils.dipToPixels(SIDE_MARGIN_DP)
        val params = bar.layoutParams as? ViewGroup.MarginLayoutParams
        if (params != null && (params.width != ViewGroup.LayoutParams.MATCH_PARENT
                    || params.height != ViewGroup.LayoutParams.WRAP_CONTENT
                    || params.leftMargin != sideMargin || params.topMargin != 0
                    || params.rightMargin != sideMargin || params.bottomMargin != 0)
        ) {
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            params.setMargins(sideMargin, 0, sideMargin, 0)
            bar.layoutParams = params
        }

        stripBottomInset(bar)
        installPaddingGuard(bar)
    }

    private fun cornerRadius(): Float {
        val radius = xprefs.getInt("floating_bottom_bar_radius", CORNER_RADIUS_DP.toInt())
        // The settings screen stored the old default without being asked to.
        val chosen = if (radius == OLD_DEFAULT_RADIUS_DP) CORNER_RADIUS_DP else radius.toFloat()
        return Utils.dipToPixels(chosen).toFloat()
    }

    /** Real glass needs Android 12. Older versions keep the translucent bar. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun setupGlassBar(rootView: FrameLayout, container: ViewGroup, bar: ViewGroup) {
        val glass = container.parent as? GlassBarLayout ?: run {
            val oldParent = container.parent as? ViewGroup
            val layout = GlassBarLayout(bar.context, rootView, bar, resolveBarColor(bar), cornerRadius())
            oldParent?.removeView(container)
            layout.addView(
                container,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            rootView.addView(layout, FrameLayout.LayoutParams(0, 0))
            rootView.clipChildren = false
            container.setBackgroundColor(Color.TRANSPARENT)
            container.clipChildren = false
            container.clipToPadding = false
            hideDivider(container)
            bar.background = null
            bar.elevation = 0f
            oldParent?.let { extendContent(it, rootView) }
            layout
        }
        val side = Utils.dipToPixels(GLASS_SIDE_MARGIN_DP)
        val bottom = navigationBarInset(rootView) + Utils.dipToPixels(GLASS_BOTTOM_MARGIN_DP)
        glass.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply { setMargins(side, 0, side, bottom) }
        (bar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            params.setMargins(0, 0, 0, 0)
            bar.layoutParams = params
        }
        stripBottomInset(bar)
        installPaddingGuard(bar)
    }

    /**
     * WhatsApp ends its pages above the system navigation bar. They have to reach the edge of the
     * screen, or a plain strip stays below the glass. Other paddings, as for the keyboard, are kept.
     */
    private fun extendContent(start: View, rootView: View) {
        var view: View? = start
        while (view != null && view !== rootView) {
            val current: View = view
            val strip = {
                val inset = navigationBarInset(current)
                if (inset > 0 && current.paddingBottom == inset) {
                    current.setPaddingRelative(
                        current.paddingStart, current.paddingTop, current.paddingEnd, 0
                    )
                }
                val params = current.layoutParams as? ViewGroup.MarginLayoutParams
                if (inset > 0 && params?.bottomMargin == inset) {
                    params.bottomMargin = 0
                    current.layoutParams = params
                }
            }
            strip()
            current.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> current.post(strip) }
            view = current.parent as? View
        }
    }

    private fun hideDivider(container: ViewGroup) {
        val dividerId = Utils.getID("bottom_nav_divider", "id")
        if (dividerId > 0) container.findViewById<View>(dividerId)?.visibility = View.GONE
    }

    private fun createPlainBackground(barColor: Int, radius: Float): Drawable {
        val stroke = if (isLightColor(barColor)) 0 else 255
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor((barColor and 0x00FFFFFF) or ((BACKGROUND_ALPHA * 255).toInt() shl 24))
            setStroke(
                Utils.dipToPixels(1.5f),
                Color.argb((STROKE_ALPHA * 255).toInt(), stroke, stroke, stroke)
            )
        }
    }

    private fun stripBottomInset(bar: ViewGroup) {
        val basePadding = baseBottomPadding.getOrPut(bar) {
            (bar.paddingBottom - navigationBarInset(bar)).coerceAtLeast(0)
        }
        if (bar.paddingBottom != basePadding) {
            bar.setPaddingRelative(bar.paddingStart, bar.paddingTop, bar.paddingEnd, basePadding)
        }
    }

    // WDSBottomBar (Material BottomNavigationView) re-applies the navigation bar inset as
    // bottom padding on every insets dispatch (e.g. when switching tabs), which made the
    // floating bar grow taller. The bar already sits above the navigation bar via its margin,
    // so the bottom inset is ignored and the base padding is enforced on every layout.
    private fun installPaddingGuard(bar: ViewGroup) {
        if (paddingGuarded.put(bar, true) != null) return
        ViewCompat.setOnApplyWindowInsetsListener(bar) { view, insets ->
            stripBottomInset(view as ViewGroup)
            insets
        }
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            stripBottomInset(bar)
            val params = bar.layoutParams
            if (params != null && params.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT
                bar.layoutParams = params
            }
        }
    }

    private fun trackFabs(rootView: ViewGroup) {
        for (id in fabIds) {
            rootView.findViewById<View>(id)?.let { trackFab(it) }
        }
    }

    private fun trackFab(fab: View) {
        if (!fab.isAttachedToWindow) return
        untrackFab(fab)
        val listener = ViewTreeObserver.OnPreDrawListener {
            liftFabAboveBar(fab)
            true
        }
        fab.viewTreeObserver.addOnPreDrawListener(listener)
        fabLiftListeners[fab] = listener
        liftFabAboveBar(fab)
        bringToFrontIfNeeded(fab)
    }

    private fun untrackFab(fab: View) {
        val listener = fabLiftListeners.remove(fab) ?: return
        val observer = fab.viewTreeObserver
        if (observer.isAlive) observer.removeOnPreDrawListener(listener)
    }

    private fun liftFabAboveBar(fab: View) {
        if (!fab.isAttachedToWindow) return
        val bar = processedBars.keys.firstOrNull {
            it.isAttachedToWindow && it.isShown && it.rootView === fab.rootView
        } ?: return
        val barLocation = IntArray(2)
        // The glass is lower than the bar inside of it.
        val glass = (bar.parent as? View)?.parent as? View
        val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glass is GlassBarLayout) glass else bar
        top.getLocationOnScreen(barLocation)
        val limit = barLocation[1] - Utils.dipToPixels(FAB_GAP_DP).toFloat()
        val stack = (fab.parent as? ViewGroup)?.let { parent ->
            (0 until parent.childCount).map(parent::getChildAt).filter {
                it.id in fabIds && it.isVisible
            }
        }.orEmpty().ifEmpty { listOf(fab) }
        val target = min(0f, stack.minOf { limit - layoutBottomOnScreen(it) })
        if (abs(fab.translationY - target) > 0.5f) fab.translationY = target
    }

    private fun layoutBottomOnScreen(view: View): Float {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return location[1] - view.translationY + view.height
    }

    private fun bringToFrontIfNeeded(view: View) {
        val parent = view.parent as? ViewGroup ?: return
        if (parent.indexOfChild(view) != parent.childCount - 1) view.bringToFront()
    }

    private fun resolveBarColor(bar: ViewGroup): Int {
        val currentBg = bar.background
        if (currentBg is ColorDrawable) {
            return currentBg.color
        }
        return try {
            val typedValue = TypedValue()
            bar.context.theme.resolveAttribute(android.R.attr.colorBackground, typedValue, true)
            typedValue.data
        } catch (_: Throwable) {
            0xFF121212.toInt()
        }
    }

    private fun isLightColor(color: Int): Boolean {
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        return (red * 299 + green * 587 + blue * 114) / 1000 > 180
    }

    override fun getPluginName(): String {
        return "Floating Bottom Bar"
    }
}
