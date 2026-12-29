package com.wmods.wppenhacer.xposed.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsupportedVersionTest {

    @Test
    fun onlyCrashesSoonAfterTheStartTurnTheFeaturesOff() {
        assertTrue(UnsupportedVersion.isStartupCrash(startedAt = 5_000, now = 6_000))
        assertFalse(UnsupportedVersion.isStartupCrash(startedAt = 5_000, now = 70_000))
    }
}
