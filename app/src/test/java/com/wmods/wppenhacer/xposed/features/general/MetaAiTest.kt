package com.wmods.wppenhacer.xposed.features.general

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaAiTest {

    @Test
    fun `knows the labels of the Meta AI button`() {
        listOf("Meta AI", "Ask Meta AI", "Meta AI, ask me anything", "META AI").forEach {
            assertTrue(it, MetaAi.isMetaAiLabel(it))
        }
    }

    @Test
    fun `leaves the other uses of the button alone`() {
        listOf(null, "", "New text status", "Camera", "Metadata").forEach {
            assertFalse("$it", MetaAi.isMetaAiLabel(it))
        }
    }
}
