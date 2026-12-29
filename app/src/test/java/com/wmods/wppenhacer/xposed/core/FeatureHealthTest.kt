package com.wmods.wppenhacer.xposed.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureHealthTest {

    @Test
    fun everyFeatureNameExists() {
        val registry = File("src/main/java/com/wmods/wppenhacer/xposed/core/FeatureRegistry.kt").readText()
        val missing = FeatureSettings.byFeature.keys.filterNot { "        $it::class.java" in registry }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun everySettingExists() {
        val screens = checkNotNull(File("src/main/res/xml").listFiles()).joinToString("") { it.readText() }
        val missing = FeatureSettings.byFeature.values.flatten().filterNot { ":key=\"$it\"" in screens }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun keepsFailuresSmallEnoughForABroadcast() {
        val error = LoadError("HideSeen", "2.27.1", "x".repeat(5000), "y".repeat(5000))
        val health = FeatureHealth.from(listOf("Tasker"), List(78) { error }, 79)
        assertEquals(78, health.failed.size)
        assertTrue(health.failed.sumOf { it.reason.length + it.details.length } < 100_000)
        assertNull(health.stoppedBy)
    }

    @Test
    fun knowsWhenLoadingStoppedEarly() {
        val error = LoadError(FeatureHealth.STARTUP, "2.99", null, "")
        val health = FeatureHealth.from(emptyList(), listOf(error), 78)
        assertEquals("Unknown error", health.stoppedBy?.reason)
    }
}
