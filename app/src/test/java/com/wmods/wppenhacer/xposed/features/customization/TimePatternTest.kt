package com.wmods.wppenhacer.xposed.features.customization

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

class TimePatternTest {
    private fun format(pattern: String?) = TimePattern.parse(pattern, Locale.US, ZoneOffset.UTC)
        ?.format(Instant.parse("2026-12-27T15:04:05Z"))

    @Test fun usesValidPatterns() {
        assertEquals("27/12 15:04", format("dd/MM HH:mm"))
        assertEquals("3:04 PM", format(" h:mm a "))
    }

    @Test fun ignoresEmptyAndInvalidPatterns() {
        assertNull(format(null))
        assertNull(format("  "))
        assertNull(format("hello"))
        assertNull(format("HH:mm '"))
    }
}
