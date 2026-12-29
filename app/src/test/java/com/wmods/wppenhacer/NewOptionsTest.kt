package com.wmods.wppenhacer

import com.wmods.wppenhacer.utils.NewOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NewOptionsTest {

    private val settings = File("src/main/res/xml").listFiles().orEmpty()
        .joinToString("\n") { it.readText() }

    @Test
    fun `the lists belong to the newest version`() {
        val newest = File("../changelog.txt").readLines().first { it.startsWith("[") }
        assertEquals(newest, "[${NewOptions.VERSION}]")
    }

    @Test
    fun `every option and page is in the settings`() {
        NewOptions.keys.forEach { assertTrue(it, "app:key=\"$it\"" in settings) }
        NewOptions.pages.forEach { assertTrue(it, "app:fragment=\"$it\"" in settings) }
    }
}
