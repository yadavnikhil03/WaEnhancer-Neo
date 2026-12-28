package com.wmods.wppenhacer.preference

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.AttributeSet
import androidx.core.content.edit
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.features.general.TaskerAccess

/** Chooses the apps that receive messages and events from WhatsApp. */
class TaskerAppsPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    private class App(val packageName: String, val label: String)

    init {
        summaryProvider = SummaryProvider<TaskerAppsPreference> { it.describeSelection() }
    }

    private fun selectedApps(): Set<String> =
        sharedPreferences?.getStringSet(key, null) ?: TaskerAccess.DEFAULT_APPS

    private fun describeSelection(): String {
        val names = selectedApps().mapNotNull(::labelOf).sortedBy(String::lowercase)
        return if (names.isEmpty()) context.getString(R.string.tasker_apps_none)
        else context.getString(R.string.tasker_apps_sum, names.joinToString())
    }

    private fun labelOf(packageName: String): String? = try {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun launchableApps(): List<App> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { App(it.packageName, context.packageManager.getApplicationLabel(it).toString()) }
    }

    override fun onClick() {
        val selected = selectedApps().toMutableSet()
        val apps = launchableApps().sortedWith(
            compareBy({ it.packageName !in selected }, { it.label.lowercase() })
        )
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMultiChoiceItems(
                apps.map { it.label }.toTypedArray<CharSequence>(),
                BooleanArray(apps.size) { apps[it].packageName in selected }
            ) { _, index, checked ->
                val name = apps[index].packageName
                if (checked) selected.add(name) else selected.remove(name)
            }
            .setPositiveButton(R.string.save) { _, _ ->
                // Apps that are not installed are dropped, so nothing can take their name later.
                val installed = apps.mapTo(HashSet()) { it.packageName }
                sharedPreferences?.edit { putStringSet(key, selected.intersect(installed)) }
                notifyChanged()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
