package com.wmods.wppenhacer.xposed.features.general

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DeletedMessageKind {
    TEXT, PHOTO, VIDEO, AUDIO, DOCUMENT;

    companion object {
        /** [mimeType] is null for messages without a file. */
        fun of(mimeType: String?) = when {
            mimeType.isNullOrEmpty() -> TEXT
            mimeType.startsWith("image/") -> PHOTO
            mimeType.startsWith("video/") -> VIDEO
            mimeType.startsWith("audio/") -> AUDIO
            else -> DOCUMENT
        }
    }
}

enum class DeletedMessagePeriod(private val days: Long) {
    ANY(0), TODAY(1), WEEK(7), MONTH(30);

    /** The first moment that belongs to the period. Today counts as a whole day. */
    fun start(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long {
        if (days == 0L) return Long.MIN_VALUE
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .minusDays(days - 1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

/** What the viewer shows. A [kind] of null means every kind of message. */
class DeletedMessageFilter(
    query: String = "",
    private val kind: DeletedMessageKind? = null,
    period: DeletedMessagePeriod = DeletedMessagePeriod.ANY,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
) {
    private val words = searchable(query).split(WHITESPACE).filter { it.isNotEmpty() }
    private val from = period.start(now, zone)

    val isActive = words.isNotEmpty() || kind != null || period != DeletedMessagePeriod.ANY

    /**
     * Every word has to be in the chat, the sender or the text, so "anna pizza" finds what Anna
     * wrote about pizza. The names must come from [searchable]; [sender] is only read if needed.
     */
    fun matches(
        messageKind: DeletedMessageKind,
        sentAt: Long,
        text: String,
        chat: String,
        sender: () -> String
    ): Boolean {
        if (kind != null && kind != messageKind) return false
        if (sentAt < from) return false
        return words.all { it in text || it in chat || it in sender() }
    }

    companion object {
        private val WHITESPACE = "\\s+".toRegex()

        fun searchable(text: String) = text.lowercase(Locale.ROOT)
    }
}

/** Writes deleted messages as a text file that can be read without the app. */
object DeletedMessageExport {

    class Message(
        val sentAt: Long,
        val deletedAt: Long,
        val sender: String,
        /** The kind of file, or null for a text message. */
        val label: String?,
        val text: String
    )

    class Chat(val name: String, val messages: List<Message>)

    private const val INDENT = "    "

    fun build(
        title: String,
        chats: List<Chat>,
        zone: ZoneId = ZoneId.systemDefault(),
        deleted: (String) -> String
    ): String = buildString {
        appendLine(title)
        for (chat in chats) {
            appendLine()
            appendLine("== ${oneLine(chat.name)} ==")
            for (message in chat.messages) {
                val content = listOfNotNull(message.label?.let { "[$it]" }, message.text)
                    .filter { it.isNotEmpty() }.joinToString(" ")
                // Further lines are indented, so a message can't look like another one.
                val lines = content.lines().joinToString("\n$INDENT")
                appendLine("${time(message.sentAt, zone)} ${oneLine(message.sender)}: $lines")
                appendLine("$INDENT(${deleted(time(message.deletedAt, zone))})")
            }
        }
    }

    fun fileName(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        "Deleted messages ${FILE_TIME.format(Instant.ofEpochMilli(now).atZone(zone))}.txt"

    fun time(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        TIME.format(Instant.ofEpochMilli(millis).atZone(zone))

    private fun oneLine(text: String) = text.replace('\n', ' ').replace('\r', ' ')

    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
    private val FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss", Locale.ROOT)
}
