package com.wmods.wppenhacer.xposed.core

import com.wmods.wppenhacer.xposed.core.devkit.SearchTexts
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SearchTextsTest {

    @Test
    fun `every text is still searched for`() {
        val path = "src/main/java/com/wmods/wppenhacer/xposed/core/devkit/Unobfuscator.kt"
        val source = File(path).readText()
        val unused = SearchTexts.all.filterNot { text ->
            val literal = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
            "\"$literal\"" in source
        }
        assertEquals(emptyList<String>(), unused)
    }
}
