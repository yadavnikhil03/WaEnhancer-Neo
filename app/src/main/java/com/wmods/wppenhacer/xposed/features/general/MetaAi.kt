package com.wmods.wppenhacer.xposed.features.general

import android.content.SharedPreferences
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.ViewHookDispatcher
import com.wmods.wppenhacer.xposed.utils.Utils
import java.util.Collections
import java.util.WeakHashMap

/**
 * Hides the ways into Meta AI that WhatsApp still shows when its own switches are off. The
 * switches are in [Others].
 */
class MetaAi(classLoader: ClassLoader, preferences: SharedPreferences) :
    Feature(classLoader, preferences) {

    private val entryIds by lazy { idsOf(ENTRY_VIEWS) }
    private val buttonIds by lazy { idsOf(SHARED_BUTTONS) }

    /** Shared buttons that WhatsApp wants to show and that are hidden because of their label. */
    private val hiddenButtons = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    override fun doHook() {
        if (!xprefs.getBoolean("metaai", false)) return

        ViewHookDispatcher.onAttachedToWindow(this) { view ->
            if (view.isVisible && isMetaAi(view)) hide(view)
        }

        ViewHookDispatcher.onSetFlags(this) { view, flags, mask ->
            if (mask and VISIBILITY_MASK == 0) return@onSetFlags flags
            if (flags and VISIBILITY_MASK != View.VISIBLE) {
                if (view.id in buttonIds) hiddenButtons.remove(view)
                return@onSetFlags flags
            }
            if (!isMetaAi(view)) return@onSetFlags flags
            if (view.id in buttonIds) hiddenButtons.add(view)
            (flags and VISIBILITY_MASK.inv()) or View.GONE
        }

        // The tabs share the second round button, and its label can change after it is shown.
        View::class.java.resolve().firstMethod {
            name = "setContentDescription"
            parameters(CharSequence::class)
        }.hook {
            after {
                val view = instance as View
                if (view.id !in buttonIds) return@after
                if (isMetaAi(view)) {
                    if (view.isVisible) hide(view)
                } else if (hiddenButtons.remove(view)) {
                    view.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun hide(view: View) {
        view.visibility = View.GONE
        if (view.id in buttonIds) hiddenButtons.add(view)
    }

    private fun isMetaAi(view: View): Boolean = when (view.id) {
        View.NO_ID -> false
        in entryIds -> true
        in buttonIds -> isMetaAiLabel(view.contentDescription) ||
                isMetaAiLabel((view as? TextView)?.text)
        else -> false
    }

    private fun idsOf(names: List<String>): Set<Int> =
        names.map { Utils.getID(it, "id") }.filter { it > 0 }.toSet()

    override fun getPluginName(): String = "Meta AI"

    companion object {
        private const val VISIBILITY_MASK = 0x0000000C

        /** Only lead to Meta AI. */
        private val ENTRY_VIEWS = listOf(
            "meta_ai_search_bar_image",
            "bookmark_meta_ai",
            "meta_ai_app_bookmark_item",
            "group_info_meta_ai_row",
            "item_meta_ai_recommendation_layout"
        )

        /** Also used for other actions, so their label decides. */
        private val SHARED_BUTTONS = listOf(
            "fab_second",
            "extended_fab_second",
            "side_rail_fab_second"
        )

        /** WhatsApp keeps the brand name in its translations. */
        internal fun isMetaAiLabel(label: CharSequence?): Boolean =
            label != null && label.contains("meta ai", ignoreCase = true)
    }
}
