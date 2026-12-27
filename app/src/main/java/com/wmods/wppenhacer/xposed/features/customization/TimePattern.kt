package com.wmods.wppenhacer.xposed.features.customization

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object TimePattern {

    /** The user's own pattern, or null when it is empty or can't be used. */
    fun parse(pattern: String?, locale: Locale, zone: ZoneId): DateTimeFormatter? {
        if (pattern.isNullOrBlank()) return null
        return runCatching {
            DateTimeFormatter.ofPattern(pattern.trim(), locale).withZone(zone)
                // Some patterns are accepted here but fail on the first use.
                .also { it.format(Instant.EPOCH) }
        }.getOrNull()
    }
}
