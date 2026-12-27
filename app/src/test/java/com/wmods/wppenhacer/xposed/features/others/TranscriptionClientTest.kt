package com.wmods.wppenhacer.xposed.features.others

import org.junit.Assert.*
import org.junit.Test

class TranscriptionClientTest {
    @Test fun acceptsOnlyLanguageCodes() {
        assertEquals("hi", TranscriptionClient.normalizeLanguage(" HI "))
        assertNull(TranscriptionClient.normalizeLanguage(""))
        assertNull(TranscriptionClient.normalizeLanguage("Hindi"))
    }

    @Test fun customServerMustUseHttps() {
        assertNotNull(TranscriptionClient.parseServerUrl(" https://example.com/v1/audio/transcriptions "))
        assertNull(TranscriptionClient.parseServerUrl("http://example.com/v1/audio/transcriptions"))
        assertNull(TranscriptionClient.parseServerUrl("example.com"))
    }
}
