package com.wmods.wppenhacer.xposed.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class MentionTextTest {
    private val names = mapOf("123456789012345" to "Ana \$1", "919800000000" to "~Bo")

    private fun check(expected: String, text: String) =
        assertEquals(expected, MentionText.replaceNumbers(text) { names[it] })

    @Test fun showsNamesInsteadOfNumbers() {
        check("@Ana \$1 hi", "@123456789012345 hi")
        check("hi @~Bo, @Ana \$1", "hi @919800000000, @123456789012345")
        check("@~Bo\nok", "@919800000000\nok")
    }

    @Test fun leavesOtherTextAlone() {
        check("", "")
        check("call 919800000000 at 5", "call 919800000000 at 5")
        check("@999999999 who", "@999999999 who")
        check("@9198000000001", "@9198000000001")
        check("me@12 @all", "me@12 @all")
    }
}
