package com.wmods.wppenhacer.xposed.core

import android.os.SystemClock

/**
 * Lets the user try the features on a version of WhatsApp that is not supported yet. The choice
 * only counts for that version, and ends when WhatsApp crashes shortly after it started.
 */
internal object UnsupportedVersion {
    private const val PREF_ALLOWED = "allowed_unsupported_version"
    private const val STARTUP_MS = 60_000L

    private var startedAt = 0L
    private var allowedVersion: String? = null

    /** Whether the features are off because the user did not decide to try them yet. */
    @Volatile
    var isBlocked = false
        private set

    /** Returns whether the features may be loaded. */
    fun check(version: String, bypass: Boolean): Boolean {
        val allowed = !bypass && WppCore.getPrivString(PREF_ALLOWED, null) == version
        if (allowed) {
            allowedVersion = version
            startedAt = SystemClock.elapsedRealtime()
        }
        isBlocked = !bypass && !allowed
        return !isBlocked
    }

    fun allow(version: String) = WppCore.setPrivString(PREF_ALLOWED, version)

    /** Called when WhatsApp is about to crash, so that it can be opened again. */
    fun onCrash() {
        if (allowedVersion == null) return
        if (isStartupCrash(startedAt, SystemClock.elapsedRealtime())) {
            WppCore.setPrivString(PREF_ALLOWED, null)
        }
    }

    fun isStartupCrash(startedAt: Long, now: Long) = now - startedAt < STARTUP_MS
}
