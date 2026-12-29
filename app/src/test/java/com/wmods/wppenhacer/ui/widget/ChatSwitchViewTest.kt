package com.wmods.wppenhacer.ui.widget

import com.wmods.wppenhacer.ui.widget.ChatSwitchView.Companion.longestThatFits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSwitchViewTest {

    @Test
    fun `names that fit are not cut`() {
        assertEquals(50, longestThatFits(listOf(30, 40, 50), 120))
        assertEquals(50, longestThatFits(listOf(30, 40, 50), 500))
    }

    @Test
    fun `only the longest names are cut`() {
        assertEquals(40, longestThatFits(listOf(30, 40, 50), 110))
        assertEquals(35, longestThatFits(listOf(30, 40, 50), 100))
        assertEquals(20, longestThatFits(listOf(30, 40, 50), 60))
    }

    @Test
    fun `cut names never need more than the room`() {
        for (room in 0..200) {
            val names = listOf(31, 47, 58)
            val limit = longestThatFits(names, room)
            assertTrue("room $room", names.sumOf { minOf(it, limit) } <= room)
        }
        assertEquals(0, longestThatFits(listOf(30, 40), -5))
    }
}
