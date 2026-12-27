package com.wmods.wppenhacer.xposed.core

import org.junit.Assert.*
import org.junit.Test

class SupportedVersionsTest {
    private val supported = listOf("2.26.49.xx", "2.27.1.xx")

    @Test fun acceptsEveryBuildOfAListedVersion() {
        assertTrue(SupportedVersions.contains(supported, "2.27.1.71"))
        assertTrue(SupportedVersions.contains(supported, "2.27.1"))
    }

    @Test fun doesNotConfuseVersionsThatStartTheSame() {
        assertFalse(SupportedVersions.contains(supported, "2.27.10.5"))
        assertFalse(SupportedVersions.contains(supported, "2.26.4.93"))
    }
}
