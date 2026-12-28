package com.wmods.wppenhacer.xposed.features.general

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskerAccessTest {

    @Test
    fun acceptsOnlyTheRightKey() {
        val key = TaskerAccess.createKey()
        assertTrue(TaskerAccess.isValidKey(key, key))
        assertTrue(TaskerAccess.isValidKey(key, " $key\n"))
        assertFalse(TaskerAccess.isValidKey(key, key.dropLast(1)))
        assertFalse(TaskerAccess.isValidKey(key, null))
    }

    @Test
    fun rejectsEverythingBeforeAKeyExists() {
        assertFalse(TaskerAccess.isValidKey(null, null))
        assertFalse(TaskerAccess.isValidKey(null, "neo"))
        assertFalse(TaskerAccess.isValidKey("", ""))
    }

    @Test
    fun createsLongKeysThatDifferAndAreNotNumbers() {
        val key = TaskerAccess.createKey()
        assertTrue(key.matches(Regex("neo[0-9a-f]{32}")))
        assertNotEquals(key, TaskerAccess.createKey())
    }
}
