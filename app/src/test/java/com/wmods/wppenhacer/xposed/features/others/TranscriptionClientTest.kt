package com.wmods.wppenhacer.xposed.features.others

import org.junit.Assert.*
import org.junit.Test

class TranscriptionClientTest {
    @Test fun acceptsOnlyLanguageCodes() {
        assertEquals("hi", TranscriptionClient.normalizeLanguage(" HI "))
        assertNull(TranscriptionClient.normalizeLanguage(""))
        assertNull(TranscriptionClient.normalizeLanguage("Hindi"))
    }

    @Test fun sendsVoiceMessagesAsOgg() {
        assertEquals("PTT-1.ogg" to "audio/ogg", TranscriptionClient.uploadFormat("PTT-1.opus"))
        assertEquals("a.m4a" to "audio/mp4", TranscriptionClient.uploadFormat("a.m4a"))
        assertEquals("a.MP3" to "audio/mpeg", TranscriptionClient.uploadFormat("a.MP3"))
    }

    @Test fun customServerMustUseHttps() {
        assertNotNull(TranscriptionClient.parseServerUrl(" https://example.com/v1/audio/transcriptions "))
        assertNull(TranscriptionClient.parseServerUrl("http://example.com/v1/audio/transcriptions"))
        assertNull(TranscriptionClient.parseServerUrl("example.com"))
    }
}
