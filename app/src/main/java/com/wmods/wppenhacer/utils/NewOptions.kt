package com.wmods.wppenhacer.utils

import android.content.Context
import androidx.core.content.edit

/**
 * The options that came with this version. They are marked as new until they are tapped once, and
 * the pages they are on until they are opened.
 */
object NewOptions {

    /** The version the lists belong to. Fill them anew when the next version begins. */
    const val VERSION = "1.0.3"

    val keys = setOf(
        "ghostmode_receipt",
        "separatebusiness",
        "business_shops",
        "business_always",
        "business_never",
        "tasker_apps",
        "tasker_key"
    )

    /** The fragments of the pages, as they are named in the settings. */
    val pages = setOf(
        "com.wmods.wppenhacer.ui.fragments.GeneralFragment\$HomeGeneralPreference",
        "com.wmods.wppenhacer.ui.fragments.GeneralFragment\$HomeScreenGeneralPreference"
    )

    private fun isKnown(name: String) = name in keys || name in pages

    // Not among the settings, so it is not part of a backup and does not ask for a restart.
    private fun seen(context: Context) = context.getSharedPreferences("new_options", Context.MODE_PRIVATE)

    /** [name] is the key of an option or the fragment of a page. */
    fun isNew(context: Context, name: String?): Boolean =
        name != null && isKnown(name) && !seen(context).getBoolean(name, false) && isUpdate(context)

    /** Returns whether it was marked as new until now. */
    fun markSeen(context: Context, name: String?): Boolean {
        if (name == null || !isNew(context, name)) return false
        seen(context).edit { putBoolean(name, true) }
        return true
    }

    /** After the first installation everything is new, so nothing is marked. */
    private fun isUpdate(context: Context): Boolean {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return info.firstInstallTime != info.lastUpdateTime
    }
}
