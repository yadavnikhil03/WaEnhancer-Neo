package com.wmods.wppenhacer.xposed.bridge

import android.content.Context
import android.os.Process
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.xposed.core.FeatureLoader

/**
 * Decides who may use the exported bridge components. They hand out settings, API keys and file
 * access, so only WhatsApp, the Android system and the module itself are accepted.
 */
object CallerGuard {

    private const val PER_USER_RANGE = 100000
    private const val ROOT_UID = 0

    private val allowedPackages = listOf(
        FeatureLoader.PACKAGE_WPP,
        FeatureLoader.PACKAGE_BUSINESS,
        BuildConfig.APPLICATION_ID
    )

    /** Must run with the process's own identity when the lookup would be hidden from the caller. */
    fun isAllowed(context: Context, uid: Int): Boolean {
        // The app id is the same in every user, so work profiles and cloned apps match too.
        val appId = uid % PER_USER_RANGE
        if (appId == ROOT_UID || appId == Process.SYSTEM_UID) return true
        if (appId == Process.myUid() % PER_USER_RANGE) return true

        val packageManager = context.packageManager
        val sameApp = allowedPackages.any { name ->
            runCatching {
                packageManager.getApplicationInfo(name, 0).uid % PER_USER_RANGE == appId
            }.getOrDefault(false)
        }
        return sameApp || runCatching {
            packageManager.getPackagesForUid(uid)?.any { it in allowedPackages }
        }.getOrNull() == true
    }
}
