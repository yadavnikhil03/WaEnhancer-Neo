package com.wmods.wppenhacer.xposed.features.customization

import android.app.Activity
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.ui.widget.BackChevron
import com.wmods.wppenhacer.ui.widget.GlassShape
import com.wmods.wppenhacer.ui.widget.IosSwitchPainter
import com.wmods.wppenhacer.ui.widget.RoundBubble
import com.wmods.wppenhacer.ui.widget.RowLine
import com.wmods.wppenhacer.ui.widget.TitleDrawable
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.ViewHookDispatcher
import com.wmods.wppenhacer.xposed.core.WppCore
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import com.wmods.wppenhacer.xposed.utils.DesignUtils
import com.wmods.wppenhacer.xposed.utils.Utils
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Gives the screens of WhatsApp an iOS look: font, titles, glass buttons, switches, bubbles, list
 * lines and message field. Only the look of views changes, never what they do, and a part that a
 * WhatsApp version does not have is left as it is.
 */
class IosStyle(loader: ClassLoader, preferences: SharedPreferences) : Feature(loader, preferences) {

    private val density = Utils.application.resources.displayMetrics.density
    private val night get() = DesignUtils.isNightMode()
    private val toolbarClass by lazy { find("androidx.appcompat.widget.Toolbar") }
    private val menuViewClass by lazy { find("androidx.appcompat.widget.ActionMenuView") }

    private fun find(name: String): Class<*>? =
        runCatching { classLoader.loadClass(name) }.getOrNull()

    private fun id(name: String) = Utils.getID(name, "id").takeIf { it > 0 } ?: NO_ID

    override fun doHook() {
        if (!xprefs.getBoolean("ios_style", false)) return

        // Looked up now, or opening the first chat would have to wait for it.
        runCatching { conversationClass }

        // One part that does not fit a WhatsApp version must not stop the others.
        part("font", ::hookFont)
        part("switches", ::hookSwitches)
        part("bubbles", ::hookBubbles)
        part("views", ::hookViews)
    }

    private fun part(name: String, install: () -> Unit) {
        runCatching(install).onFailure { log("iOS style, $name: $it") }
    }

    // region Font

    private val fonts by lazy {
        val resources = Utils.application.resources
        listOf(R.font.inter_tight, R.font.neo_medium, R.font.neo_semibold, R.font.neo_bold)
            .map { resources.getFont(it) }
    }
    private val replacements = HashMap<Typeface, Typeface>()

    private fun font(weight: Int) = fonts[when {
        weight < 450 -> 0
        weight < 550 -> 1
        weight < 650 -> 2
        else -> 3
    }]

    /** Fonts that were chosen on purpose, as for text statuses and code, stay. */
    private fun isSystemFont(typeface: Typeface): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val family = typeface.systemFontFamilyName
            if (family != null) return family == "sans-serif" || family.startsWith("sans-serif-medium")
        }
        return systemFonts.any { it == typeface }
    }

    private val systemFonts by lazy {
        listOf(
            Typeface.DEFAULT, Typeface.DEFAULT_BOLD, Typeface.SANS_SERIF,
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        ).flatMap { base -> (0..3).map { Typeface.create(base, it) } }
    }

    private fun iosFont(typeface: Typeface?): Typeface? {
        if (typeface == null) return fonts[0]
        if (typeface in fonts) return typeface
        return synchronized(replacements) {
            replacements.getOrPut(typeface) {
                if (!isSystemFont(typeface)) return@getOrPut typeface
                val font = font(typeface.weight)
                if (typeface.isItalic) Typeface.create(font, Typeface.ITALIC) else font
            }
        }
    }

    private fun hookFont() {
        fonts
        TextView::class.java.resolve().firstMethod {
            name = "setTypeface"
            parameters(Typeface::class.java)
        }.hook {
            before { args[0] = iosFont(args[0] as Typeface?) }
        }
        ViewHookDispatcher.onAttachedToWindow(this) { view ->
            // Texts without a font of their own never call the method above.
            if (view is TextView) {
                val wanted = iosFont(view.typeface)
                if (view.typeface !== wanted) view.typeface = wanted
            }
        }
    }

    // endregion

    // region Switches

    private fun hookSwitches() {
        val switchClass = find("androidx.appcompat.widget.SwitchCompat") ?: return
        val position = switchClass.getMethod("getThumbPosition")
        val painter = IosSwitchPainter(density)
        val accent by lazy { DesignUtils.getUnSeenColor() }

        listOfNotNull(switchClass, find("com.whatsapp.ui.wds.components.toggle.WDSSwitch")).forEach { type ->
            type.resolve().optional(silent = true).firstMethodOrNull {
                name = "onDraw"
                parameters(Canvas::class.java)
            }?.hook {
                before {
                    val view = instance as TextView
                    // A switch with a label also has to draw its text.
                    if (!view.text.isNullOrEmpty()) return@before
                    painter.draw(args[0] as Canvas, view, position.invoke(view) as Float, accent, night)
                    result = null
                }
            }
        }
    }

    // endregion

    // region Bubbles

    private fun hookBubbles() {
        val bodies = HashMap<String, RoundBubble.Body?>()
        // A row that is shown again gets its bubble back instead of a new one.
        val bubbles = WeakHashMap<Drawable, WeakReference<RoundBubble>>()
        val size = Utils.dipToPixels(96)
        val radius = Utils.dipToPixels(BUBBLE_RADIUS_DP).toFloat()

        Unobfuscator.loadBubbleDrawableMethod(classLoader).hook {
            after {
                val drawable = result as? Drawable ?: return@after
                if (drawable is RoundBubble) return@after
                bubbles[drawable]?.get()?.let {
                    it.colorFilter = drawable.colorFilter
                    result = it
                    return@after
                }
                val key = args.filter { it is Int || it is Boolean }.joinToString() + night
                val body = synchronized(bodies) {
                    bodies.getOrPut(key) { runCatching { RoundBubble.measure(drawable, size) }.getOrNull() }
                } ?: return@after
                result = RoundBubble(drawable, body, radius).also { bubbles[drawable] = WeakReference(it) }
            }
        }
    }

    // endregion

    // region Views

    private val rowIds by lazy { setOf(id("contact_row_container"), id("status_row_container")) - NO_ID }
    private val fabIds by lazy { setOf(id("fab"), id("fab_second"), id("extended_mini_fab")) - NO_ID }
    private val logoId by lazy { id("toolbar_logo") }
    private val inputId by lazy { id("input_layout") }
    private val chatBackId by lazy { id("back") }
    private val chatBackIconId by lazy { id("whatsapp_toolbar_home") }
    private val voiceId by lazy { id("voice_note_btn") }
    private val guarded = WeakHashMap<View, Drawable>()

    private val textColor get() = if (night) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()

    private fun glass(maxHeightDp: Float = 0f, maxWidthDp: Float = 0f, maxRadiusDp: Float = 0f): GlassShape {
        fun limit(dp: Float) = if (dp == 0f) Float.MAX_VALUE else dp * density
        return GlassShape(
            density,
            if (night) 0xFF1E1E20.toInt() else 0xFFFFFFFF.toInt(),
            if (night) 0x40FFFFFF else 0x24000000,
            limit(maxHeightDp), limit(maxWidthDp), limit(maxRadiusDp)
        )
    }

    private fun hookViews() {
        ViewHookDispatcher.onAttachedToWindow(this) { view ->
            when {
                view.id in rowIds -> styleRow(view)
                view.id in fabIds -> styleFab(view)
                view.id == logoId -> styleLogo(view as? ImageView ?: return@onAttachedToWindow)
                view.id == inputId && isIn(view, conversationClass) -> keepBackground(view, glass(maxRadiusDp = 22f))
                view.id == voiceId && view is ImageView -> styleVoiceButton(view)
                view.id == chatBackId && isInToolbar(view) -> keepBackground(view, glass(maxHeightDp = BUTTON_DP))
                view.id == chatBackIconId && view is ImageView -> view.setImageDrawable(BackChevron(density, textColor))
                menuViewClass?.isInstance(view) == true -> styleMenu(view)
                toolbarClass?.isInstance(view.parent) == true -> styleToolbarChild(view)
            }
        }
    }

    private val conversationClass by lazy {
        Unobfuscator.findFirstClassUsingName(
            classLoader, StringMatchType.EndsWith, ".Conversation"
        )
    }

    private fun activityOf(view: View): Activity? {
        var context = view.context
        while (context is ContextWrapper) {
            if (context is Activity) return context
            context = context.baseContext
        }
        return null
    }

    private fun isIn(view: View, activity: Class<*>) = activity.isInstance(activityOf(view))

    private fun isInToolbar(view: View): Boolean {
        var parent = view.parent
        while (parent is View) {
            if (toolbarClass?.isInstance(parent) == true) return true
            parent = parent.parent
        }
        return false
    }

    /** WhatsApp sets some backgrounds again when the state of the screen changes. */
    private fun keepBackground(view: View, background: Drawable) {
        val known = guarded.put(view, background) != null
        view.background = background
        if (known) return
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val wanted = guarded[view]
            if (wanted != null && view.background !== wanted) view.background = wanted
        }
    }

    private fun styleRow(row: View) {
        if (row.foreground != null) return
        row.foreground = RowLine(row, ROW_TEXT_START_DP * density, if (night) 0xFF2C2C2E.toInt() else 0xFFE2E2E5.toInt())
    }

    private fun styleFab(fab: View) {
        fab.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val size = minOf(view.width, view.height)
                // An extended button keeps its text, a normal one becomes a circle.
                outline.setRoundRect(0, 0, view.width, view.height, size / 2f)
            }
        }
        fab.clipToOutline = true
    }

    private fun styleMenu(menu: View) {
        menu.background = glass(maxHeightDp = BUTTON_DP)
        val toolbar = menu.parent as? View ?: return
        val end = Utils.dipToPixels(TOOLBAR_END_DP)
        if (toolbarClass?.isInstance(toolbar) == true && toolbar.paddingEnd < end) {
            toolbar.setPaddingRelative(toolbar.paddingStart, toolbar.paddingTop, end, toolbar.paddingBottom)
        }
    }

    private fun styleToolbarChild(view: View) {
        val toolbar = view.parent as ViewGroup
        if (view is ImageButton) {
            // The icon may also be a cross, which stays.
            view.background = glass(maxHeightDp = BUTTON_DP, maxWidthDp = BUTTON_DP)
            return
        }
        if (view !is TextView) return
        if (isIn(view, WppCore.homeActivityClass)) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, TITLE_DP)
            view.typeface = fonts[3]
        } else if ((0 until toolbar.childCount).any { toolbar.getChildAt(it) is ImageButton }) {
            runCatching {
                toolbar.javaClass.getMethod("setTitleCentered", Boolean::class.javaPrimitiveType).invoke(toolbar, true)
            }
        }
    }

    /** The first tab shows the logo instead of a title. */
    private fun styleLogo(logo: ImageView) {
        if (!isInToolbar(logo) || !isIn(logo, WppCore.homeActivityClass)) return
        val title = TitleDrawable(firstTabName(logo), fonts[3], TITLE_DP * density, textColor)
        val full = ViewGroup.LayoutParams.MATCH_PARENT

        fun isShown(): Boolean {
            val params = logo.layoutParams
            return logo.drawable === title && params.height == full &&
                    (params as? ViewGroup.MarginLayoutParams)?.bottomMargin == 0
        }

        // WhatsApp gives the logo its own image and size again when the screen is refreshed.
        fun show() {
            if (isShown()) return
            logo.setImageDrawable(title)
            logo.imageTintList = null
            logo.colorFilter = null
            logo.scaleType = ImageView.ScaleType.CENTER
            logo.setPadding(0, 0, 0, 0)
            logo.layoutParams = logo.layoutParams.apply {
                width = ViewGroup.LayoutParams.WRAP_CONTENT
                height = full
                (this as? ViewGroup.MarginLayoutParams)?.setMargins(0, 0, 0, 0)
            }
            (logo.parent as? LinearLayout)?.let { column ->
                for (index in 0 until column.childCount) {
                    val child = column.getChildAt(index)
                    if (child !== logo && child.javaClass == View::class.java) child.visibility = View.GONE
                }
            }
        }

        show()
        logo.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!isShown()) logo.post(::show)
        }
    }

    private fun firstTabName(view: View): String {
        val bar = view.rootView.findViewById<ViewGroup>(id("bottom_nav"))
        val label = bar?.findViewById<TextView>(id("navigation_bar_item_large_label_view"))
        return label?.text?.toString()?.takeIf { it.isNotBlank() } ?: "WhatsApp"
    }

    /** iOS keeps the green for sending. */
    private fun styleVoiceButton(button: ImageView) {
        if (!isIn(button, conversationClass)) return
        keepBackground(button, glass())
        button.imageTintList = ColorStateList.valueOf(textColor)
    }

    // endregion

    override fun getPluginName() = "iOS Style"

    private companion object {
        const val NO_ID = -2
        const val BUTTON_DP = 44f
        const val TITLE_DP = 30f
        const val TOOLBAR_END_DP = 10
        const val ROW_TEXT_START_DP = 72f
        const val BUBBLE_RADIUS_DP = 17f
    }
}
