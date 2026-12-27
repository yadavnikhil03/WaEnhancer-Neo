package com.wmods.wppenhacer

import com.wmods.wppenhacer.utils.Looks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksTest {

    @Test
    fun everyLookIsRecognizedAsItselfOnly() {
        for (look in Looks.all) {
            assertEquals(listOf(look), Looks.all.filter { Looks.matches(it, look.values) })
        }
    }

    @Test
    fun everyLookResetsWhatAnotherOneSwitchedOn() {
        for (before in Looks.all) for (after in Looks.all) {
            assertTrue(Looks.matches(after, before.values + after.values))
            assertEquals(listOf(after), Looks.all.filter { Looks.matches(it, before.values + after.values) })
        }
    }

    @Test
    fun untouchedSettingsAreTheOriginalLook() {
        assertTrue(Looks.matches(Looks.original, emptyMap<String, Any>()))
        assertFalse(Looks.matches(Looks.original, mapOf("floatingmenu" to true)))
    }

    @Test
    fun looksOnlyUseKnownKeysAndOneBottomBar() {
        for (look in Looks.all) {
            assertTrue(Looks.keys.containsAll(look.values.keys))
            assertFalse(look.values["floating_bottom_bar"] == true && look.values["native_floating_navigation"] == true)
        }
    }

    @Test
    fun onlyBubblesOfLooksAreForDarkChats() {
        val ios = Looks.all.first { it.id == "ios" }
        val left = ios.values["bubble_left"] as Int
        assertTrue(Looks.areDarkBubbles(left, ios.values["bubble_right"] as Int))
        assertFalse(Looks.areDarkBubbles(left, 0xFFFFFFFF.toInt()))
        assertFalse(Looks.areDarkBubbles(0, 0))
    }
}
