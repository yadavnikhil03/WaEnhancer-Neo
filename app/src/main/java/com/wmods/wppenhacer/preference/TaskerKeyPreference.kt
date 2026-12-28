package com.wmods.wppenhacer.preference

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.AttributeSet
import android.widget.Toast
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.features.general.TaskerAccess

/** Shows the key that automation apps must send along. It is created when it is first opened. */
class TaskerKeyPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    override fun onClick() {
        val key = getPersistedString(null) ?: TaskerAccess.createKey().also(::persistString)
        showKey(key)
    }

    private fun showKey(key: String) {
        val extra = "${TaskerAccess.EXTRA_KEY}:$key"
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(context.getString(R.string.tasker_key_message, extra))
            .setPositiveButton(R.string.copy_to_clipboard) { _, _ -> copy(extra) }
            .setNegativeButton(R.string.diag_close, null)
            .setNeutralButton(R.string.tasker_key_new) { _, _ ->
                TaskerAccess.createKey().also(::persistString).let(::showKey)
            }
            .show()
    }

    private fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("text", text))
        Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }
}
