package com.wmods.wppenhacer.xposed.utils

import com.wmods.wppenhacer.xposed.utils.TextDiff.Type
import org.junit.Assert.*
import org.junit.Test

class TextDiffTest {
    private fun check(old: String, new: String) {
        val chunks = TextDiff.compute(old, new)
        assertEquals(old, chunks.filter { it.type != Type.ADDED }.joinToString("") { it.text })
        assertEquals(new, chunks.filter { it.type != Type.REMOVED }.joinToString("") { it.text })
    }

    @Test fun keepsBothTextsComplete() {
        check("", "")
        check("", "new")
        check("old", "")
        check("same", "same")
        check("see you at 5", "see you at 6 pm")
        check("ok 😀 fine", "ok 😁 fine")
        check("a b c ".repeat(400), "a x c ".repeat(400))
        check("start " + "a".repeat(9000), "start " + "b".repeat(9000))
    }

    @Test fun marksOnlyTheChange() {
        assertEquals(
            listOf(
                TextDiff.Chunk(Type.UNCHANGED, "at "),
                TextDiff.Chunk(Type.REMOVED, "5"),
                TextDiff.Chunk(Type.ADDED, "6")
            ),
            TextDiff.compute("at 5", "at 6")
        )
    }
}
