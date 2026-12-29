package com.wmods.wppenhacer.xposed.features.general

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Decides who may use the automation intents. Android does not tell a receiver which app sent a
 * broadcast, so sending a message needs a secret key, and events only go to the chosen apps.
 */
object TaskerAccess {
    const val PREF_KEY = "tasker_key"
    const val PREF_APPS = "tasker_apps"
    const val EXTRA_KEY = "key"

    /** Tasker, MacroDroid and Automate. */
    val DEFAULT_APPS = setOf(
        "net.dinglisch.android.taskerm",
        "com.arlosoft.macrodroid",
        "com.llamalab.automate"
    )

    private const val KEY_BYTES = 16

    /** Starts with letters, because Tasker sends extras that look like a number as a number. */
    fun createKey(): String {
        val bytes = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        return bytes.joinToString(separator = "", prefix = "neo") { "%02x".format(it) }
    }

    fun isValidKey(expected: String?, given: String?): Boolean {
        if (expected.isNullOrEmpty() || given == null) return false
        return MessageDigest.isEqual(expected.toByteArray(), given.trim().toByteArray())
    }
}
