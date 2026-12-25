package com.wmods.wppenhacer.model

import com.wmods.wppenhacer.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchableFeatureTest {
    private val feature = SearchableFeature(
        "hideread",
        "Hide Blue Ticks",
        "View messages without users knowing",
        SearchableFeature.Category.PRIVACY,
        SearchableFeature.FragmentType.PRIVACY,
        searchTags = listOf("receipt")
    )

    @Test
    fun matchesWordsInAnyOrderAcrossFields() {
        assertTrue(feature.matches("blue hide"))
        assertTrue(feature.matches(" RECEIPT messages "))
    }

    @Test
    fun rejectsWhenOneWordIsMissing() {
        assertFalse(feature.matches("blue wallpaper"))
        assertFalse(feature.matches("  "))
    }

    @Test
    fun readsTheHashFromReleaseTags() {
        assertEquals("a99e1771", UpdateChecker.hashOf("1.7.2-a99e1771"))
        assertEquals("", UpdateChecker.hashOf("v1.7.2"))
    }
}
