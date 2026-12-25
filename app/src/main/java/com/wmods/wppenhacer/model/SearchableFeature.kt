package com.wmods.wppenhacer.model

import androidx.annotation.StringRes
import com.wmods.wppenhacer.R

/** Data model representing a searchable feature in the WaEnhancer app. */
class SearchableFeature @JvmOverloads constructor(
    val key: String,
    val title: String,
    val summary: String?,
    val category: Category,
    val fragmentType: FragmentType,
    val parentKey: String? = null,
    searchTags: List<String>? = null
) {
    val searchTags: List<String> = searchTags ?: mutableListOf()

    enum class Category(val displayName: String, @param:StringRes val titleRes: Int) {
        GENERAL("General", R.string.general),
        GENERAL_HOME("General", R.string.general),
        GENERAL_HOMESCREEN("Home screen", R.string.home_screen),
        GENERAL_CONVERSATION("Conversation", R.string.conversation),
        PRIVACY("Privacy", R.string.privacy),
        MEDIA("Media", R.string.media),
        CUSTOMIZATION("Customization", R.string.perso),
        RECORDINGS("Recordings", R.string.recordings_manager),
        HOME_ACTIONS("Home", R.string.title_home)
    }

    enum class FragmentType(val position: Int) {
        HOME(0),
        GENERAL(1),
        PRIVACY(2),
        MEDIA(3),
        CUSTOMIZATION(4),
        RECORDINGS(5),
        ACTIVITY(99)
    }

    fun matches(query: String?): Boolean {
        if (query.isNullOrBlank()) return false

        // Every word has to match somewhere, in any order: "blue hide" finds "Hide Blue Ticks".
        val haystack = buildString {
            append(title).append(' ').append(summary.orEmpty()).append(' ')
            append(category.displayName)
            searchTags.forEach { append(' ').append(it) }
        }
        return query.trim().split(WHITESPACE).all { haystack.contains(it, ignoreCase = true) }
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }

    override fun toString(): String =
        "SearchableFeature{key='$key', title='$title', category=$category}"
}
