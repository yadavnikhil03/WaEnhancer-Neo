package com.wmods.wppenhacer.utils

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject

/** Complete looks for WhatsApp. Each one is a set of values for the normal settings. */
object Looks {
    private const val OWN = "own"
    private const val KEY_OWN_SETUP = "looks_own_setup"

    private val switches = listOf(
        "changecolor", "bubble_color", "floating_bottom_bar", "native_floating_navigation",
        "floatingmenu", "ios_style"
    )
    private val colors = listOf(
        "primary_color", "background_color", "text_color", "bubble_left", "bubble_right"
    )
    private const val COLOR_MODE = "changecolor_mode"
    private const val BAR_RADIUS = "floating_bottom_bar_radius"

    /** Every setting that a look may change. */
    val keys = switches + colors + COLOR_MODE + BAR_RADIUS

    class Look(val id: String, val name: String?, val values: Map<String, Any>) {
        val isDynamic get() = values[COLOR_MODE] == "monet" && isOn("changecolor")
        val isIos get() = isOn("ios_style")
        val hasGlassBar get() = isOn("floating_bottom_bar") || isOn("native_floating_navigation")

        private fun isOn(key: String) = values[key] == true

        fun color(key: String): Int? {
            val switch = if (key.startsWith("bubble")) "bubble_color" else "changecolor"
            return (values[key] as? Int)?.takeIf { it != 0 && isOn(switch) }
        }
    }

    val original = Look("original", "WhatsApp", switches.associateWith { false })

    val all = listOf(
        original,
        colored(
            "ios", "iOS 27", primary = 0xFF21C063, background = 0xFF000000,
            left = 0xFF262729, right = 0xFF144D37, glassBar = true, iosStyle = true
        ),
        Look(
            "dynamic", "Material You",
            original.values + mapOf("changecolor" to true, COLOR_MODE to "monet")
        ),
        colored(
            "midnight", "Midnight", primary = 0xFF4C8DFF, background = 0xFF0B1220,
            left = 0xFF1A2436, right = 0xFF1F3F78, glassBar = true
        ),
        colored(
            "amoled", "AMOLED", primary = 0xFF21C063, background = 0xFF000000,
            left = 0xFF171717, right = 0xFF0D3B2E
        ),
        colored(
            "violet", "Violet", primary = 0xFF9B7BFF, background = 0xFF120E1C,
            left = 0xFF231C33, right = 0xFF43307E, glassBar = true
        )
    )

    private fun colored(
        id: String, name: String, primary: Long, background: Long, left: Long, right: Long,
        glassBar: Boolean = false, iosStyle: Boolean = false
    ) = Look(
        id, name, original.values + mapOf(
            "changecolor" to true,
            COLOR_MODE to "manual",
            "primary_color" to primary.toInt(),
            "background_color" to background.toInt(),
            // WhatsApp's own text colors stay readable in the light theme, too.
            "text_color" to 0,
            "bubble_color" to true,
            "bubble_left" to left.toInt(),
            "bubble_right" to right.toInt(),
            "floatingmenu" to iosStyle,
            "ios_style" to iosStyle,
            "floating_bottom_bar" to glassBar
        ) + if (glassBar) mapOf(BAR_RADIUS to 64) else emptyMap()
    )

    /** Whether [settings] show this look. Settings that were never changed count as off. */
    fun matches(look: Look, settings: Map<String, *>) = look.values.all { (key, value) ->
        (settings[key] ?: default(key)) == value
    }

    private fun default(key: String): Any = when (key) {
        COLOR_MODE -> "manual"
        BAR_RADIUS -> 64
        in colors -> 0
        else -> false
    }

    /**
     * The bubbles of the looks are made for dark chats and would hide the dark text of light ones.
     * Colors that the user picked are used in both.
     */
    fun areDarkBubbles(left: Int, right: Int) =
        all.any { it.color("bubble_left") == left && it.color("bubble_right") == right }

    /** The last settings that were not one of the looks, or null if there are none. */
    fun ownSetup(preferences: SharedPreferences): Look? {
        val saved = preferences.getString(KEY_OWN_SETUP, null) ?: return null
        val json = runCatching { JSONObject(saved) }.getOrNull() ?: return null
        return Look(OWN, null, keys.associateWith { json.opt(it) ?: default(it) })
    }

    /** What to offer: the user's own setup, if there is one, and all looks. */
    fun choices(preferences: SharedPreferences): List<Look> {
        val settings = preferences.all
        val own = if (current(preferences) == null) {
            Look(OWN, null, keys.associateWith { settings[it] ?: default(it) })
        } else ownSetup(preferences)
        return listOfNotNull(own) + all
    }

    fun current(preferences: SharedPreferences): Look? {
        val settings = preferences.all
        return (all + listOfNotNull(ownSetup(preferences))).firstOrNull { matches(it, settings) }
    }

    /** Sets everything at once. A setup that is not one of the looks is saved first. */
    fun apply(preferences: SharedPreferences, look: Look) {
        val settings = preferences.all
        val own = if (current(preferences) == null) {
            JSONObject(keys.associateWith { settings[it] ?: default(it) }).toString()
        } else null
        preferences.edit(commit = true) {
            own?.let { putString(KEY_OWN_SETUP, it) }
            look.values.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is String -> putString(key, value)
                }
            }
        }
    }
}
