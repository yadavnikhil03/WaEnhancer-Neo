package com.wmods.wppenhacer.xposed.core

import com.wmods.wppenhacer.xposed.core.db.ChatListEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatListEntryTest {

    @Test
    fun keepsTheMessagesInOrder() {
        val pending = listOf(3L to 10L, 1L to 11L, 3L to 12L)
        assertEquals(pending, ChatListEntry.decode(ChatListEntry.encode(pending)))
    }

    @Test
    fun ignoresNothingAndDamagedValues() {
        assertEquals(emptyList<Pair<Long, Long>>(), ChatListEntry.decode(null))
        assertEquals(emptyList<Pair<Long, Long>>(), ChatListEntry.decode(""))
        assertEquals(listOf(2L to 5L), ChatListEntry.decode("x:1,7,2:5,3:,:4"))
    }

    @Test
    fun keepsEachMessageOnceAndOnlyTheNewest() {
        val many = (1L..150L).map { 1L to it }
        assertEquals((51L..150L).map { 1L to it }, ChatListEntry.decode(ChatListEntry.encode(many)))
        assertEquals("1:2", ChatListEntry.encode(listOf(1L to 2L, 1L to 2L)))
    }
}
