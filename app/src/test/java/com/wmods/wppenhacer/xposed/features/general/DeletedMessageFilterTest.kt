package com.wmods.wppenhacer.xposed.features.general

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DeletedMessageFilterTest {

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val now = at(2026, 12, 29, 14, 30)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun DeletedMessageFilter.finds(
        text: String,
        kind: DeletedMessageKind = DeletedMessageKind.TEXT,
        sentAt: Long = now,
        chat: String = "anna 5511999990000",
        sender: String = ""
    ) = matches(kind, sentAt, DeletedMessageFilter.searchable(text), chat) { sender }

    @Test
    fun emptyFilterFindsEverything() {
        val filter = DeletedMessageFilter("   ", now = now, zone = zone)
        assertFalse(filter.isActive)
        assertTrue(filter.finds("", sentAt = 0))
    }

    @Test
    fun wordsCanBeInAnyOrderAndPlace() {
        assertTrue(DeletedMessageFilter("PIZZA anna").finds("Want a pizza?"))
        assertTrue(DeletedMessageFilter("bob pizza").finds("Pizza!", chat = "family", sender = "bob"))
        assertTrue(DeletedMessageFilter("99999").finds("hi"))
        assertTrue(DeletedMessageFilter("ÇÖZÜM").finds("bir çözüm var"))
        assertFalse(DeletedMessageFilter("anna sushi").finds("Want a pizza?"))
    }

    @Test
    fun senderIsOnlyReadWhenNeeded() {
        val filter = DeletedMessageFilter("pizza")
        assertTrue(filter.matches(DeletedMessageKind.TEXT, now, "pizza", "") { error("read") })
    }

    @Test
    fun kindComesFromTheFileType() {
        assertEquals(DeletedMessageKind.TEXT, DeletedMessageKind.of(null))
        assertEquals(DeletedMessageKind.PHOTO, DeletedMessageKind.of("image/jpeg"))
        assertEquals(DeletedMessageKind.AUDIO, DeletedMessageKind.of("audio/ogg; codecs=opus"))
        assertEquals(DeletedMessageKind.DOCUMENT, DeletedMessageKind.of("application/pdf"))
        val photos = DeletedMessageFilter(kind = DeletedMessageKind.PHOTO)
        assertTrue(photos.isActive)
        assertTrue(photos.finds("", DeletedMessageKind.PHOTO))
        assertFalse(photos.finds("", DeletedMessageKind.TEXT))
    }

    @Test
    fun periodsStartAtMidnight() {
        fun filter(period: DeletedMessagePeriod) = DeletedMessageFilter("", null, period, now, zone)
        val today = filter(DeletedMessagePeriod.TODAY)
        assertTrue(today.finds("", sentAt = at(2026, 12, 29, 0, 0)))
        assertFalse(today.finds("", sentAt = at(2026, 12, 28, 23, 59)))
        val week = filter(DeletedMessagePeriod.WEEK)
        assertTrue(week.finds("", sentAt = at(2026, 12, 23, 0, 0)))
        assertFalse(week.finds("", sentAt = at(2026, 12, 22, 23, 59)))
        assertFalse(filter(DeletedMessagePeriod.MONTH).finds("", sentAt = at(2026, 11, 29, 12, 0)))
    }

    @Test
    fun exportListsChatsAndKeepsMessagesApart() {
        val text = DeletedMessageExport.build(
            "Title",
            listOf(
                DeletedMessageExport.Chat(
                    "Anna\nB", listOf(
                        DeletedMessageExport.Message(
                            at(2026, 12, 28, 9, 5), at(2026, 12, 28, 9, 6), "Anna", null,
                            "Hello\n2026-12-28 09:07 You: fake"
                        ),
                        DeletedMessageExport.Message(
                            at(2026, 12, 28, 10, 0), at(2026, 12, 28, 10, 1), "You", "Photo", ""
                        )
                    )
                )
            ), zone
        ) { "deleted $it" }
        assertEquals(
            """
            Title

            == Anna B ==
            2026-12-28 09:05 Anna: Hello
                2026-12-28 09:07 You: fake
                (deleted 2026-12-28 09:06)
            2026-12-28 10:00 You: [Photo]
                (deleted 2026-12-28 10:01)

            """.trimIndent(), text
        )
        assertEquals("Deleted messages 2026-12-29 14-30-00.txt", DeletedMessageExport.fileName(now, zone))
    }
}
