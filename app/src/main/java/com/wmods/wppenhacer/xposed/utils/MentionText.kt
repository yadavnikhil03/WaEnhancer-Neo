package com.wmods.wppenhacer.xposed.utils

/** WhatsApp stores a mention as "@" and the digits of the jid, and only shows the name when drawing it. */
internal object MentionText {
    private val MENTION = Regex("@(\\d{6,20})")

    fun numbersIn(text: String): Sequence<String> = MENTION.findAll(text).map { it.groupValues[1] }

    /** Puts names in place of the numbers. Numbers [nameOf] does not know stay as they are. */
    fun replaceNumbers(text: String, nameOf: (String) -> String?): String =
        MENTION.replace(text) { match -> nameOf(match.groupValues[1])?.let { "@$it" } ?: match.value }
}
