package com.wmods.wppenhacer.preference

import android.util.Log
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.TextUtils
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.TextEditorActivity
import com.wmods.wppenhacer.ui.widget.DialogField
import com.wmods.wppenhacer.utils.FilePicker
import com.wmods.wppenhacer.xposed.utils.Utils
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.zip.ZipInputStream

class ThemePreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs),
    FilePicker.OnUriPickedListener {

    private var mainDialog: AlertDialog? = null

    init {
        isPersistent = false
    }

    override fun onClick() {
        super.onClick()
        val needsPermission =
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) ||
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) != PackageManager.PERMISSION_GRANTED)
        if (needsPermission) {
            App.showRequestStoragePermission(context as Activity)
        } else {
            showThemeDialog()
        }
    }

    @SuppressLint("ApplySharedPref")
    private fun showThemeDialog() {
        val currentContext = context
        val folders = getFolders().toMutableList().apply { add(0, "Default Theme") }
        val selectedFolder = sharedPreferences!!.getString(key, null)

        val dialogView =
            LayoutInflater.from(currentContext).inflate(R.layout.preference_theme, null)
        val builder = MaterialAlertDialogBuilder(currentContext).setView(dialogView)
        val folderListContainer = dialogView.findViewById<LinearLayout>(R.id.folder_list_container)
        val newThemeButton = dialogView.findViewById<Button>(R.id.create_theme_button)
        newThemeButton.setOnClickListener { showCreateNewThemeDialog() }

        val importThemeButton = dialogView.findViewById<Button>(R.id.import_theme_button)
        importThemeButton.setOnClickListener {
            FilePicker.setOnUriPickedListener(this)
            FilePicker.fileCapture.launch(arrayOf("application/zip"))
        }

        folders.forEach { folder ->
            val cssFile = File(rootDirectory, "$folder/style.css")
            if (!cssFile.exists() && folder != "Default Theme") return@forEach

            val itemView =
                LayoutInflater.from(currentContext).inflate(R.layout.item_folder, null, false)
            val folderNameView = itemView.findViewById<TextView>(R.id.folder_name)
            folderNameView.text = folder
            if (folder == selectedFolder) {
                folderNameView.setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        currentContext,
                        R.attr.colorPrimary,
                        0
                    )
                )
            }
            if (cssFile.exists()) {
                val author = Utils.getAuthorFromCss(cssFile.readText(Charset.defaultCharset()))
                if (!TextUtils.isEmpty(author)) {
                    itemView.findViewById<TextView>(R.id.author).text = author
                }
            }

            itemView.setOnClickListener {
                val preferences = PreferenceManager.getDefaultSharedPreferences(currentContext)
                preferences.edit(commit = true) { putString(key, folder) }
                preferences.edit(commit = true) {
                    putString(
                        "custom_css",
                        if (cssFile.exists()) cssFile.readText(Charset.defaultCharset()) else ""
                    )
                }
                mainDialog?.dismiss()
            }

            val editButton = itemView.findViewById<View>(R.id.edit_button)
            if (folder == "Default Theme") {
                editButton.visibility = View.INVISIBLE
            } else {
                editButton.setOnClickListener {
                    val intent = Intent(currentContext, TextEditorActivity::class.java)
                        .putExtra("folder_name", folder)
                        .putExtra("key", key)
                    ContextCompat.startActivity(currentContext, intent, null)
                }
            }
            folderListContainer.addView(itemView)
        }
        mainDialog = builder.show()
    }

    private fun getFolders(): List<String> = rootDirectory.listFiles { file -> file.isDirectory }
        ?.map { it.name }
        ?: emptyList()

    private fun showCreateNewThemeDialog() {
        val field = DialogField(context)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.new_theme_name)
            .setView(field)
            .setPositiveButton(R.string.create) { _, _ ->
                val folderName = field.input.text.toString()
                if (!TextUtils.isEmpty(folderName)) createNewFolder(folderName)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun createNewFolder(folderName: String) {
        val name = folderName.trim()
        val newFolder = File(rootDirectory, name)
        val valid = name.isNotEmpty() && name != "." && name != ".." && !name.contains('/')
        if (!valid || newFolder.exists() || !newFolder.mkdirs()) {
            Toast.makeText(context, R.string.theme_name_invalid, Toast.LENGTH_LONG).show()
            return
        }
        // The theme list only shows folders that have a style.css.
        File(newFolder, "style.css").createNewFile()
        mainDialog?.dismiss()
        showThemeDialog()
    }

    override fun onUriPicked(uri: Uri) {
        CompletableFuture.runAsync {
            Utils.showToast("Importing theme...", Toast.LENGTH_SHORT)
            try {
                val root = rootDirectory.canonicalFile
                val zipFileName = getZipFileName(uri)
                ZipInputStream(context.contentResolver.openInputStream(uri)!!).use { zip ->
                    generateSequence { zip.nextEntry }.forEach { entry ->
                        val path =
                            if (entry.name.lastIndexOf('/') > 0) entry.name else "$zipFileName/${entry.name}"
                        val target = File(root, path).canonicalFile
                        // A crafted zip could use "../" to write outside the themes folder.
                        require(target.startsWith(root)) { "Invalid path: ${entry.name}" }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            Files.copy(zip, target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    }
                }

                (context as Activity).runOnUiThread {
                    Utils.showToast(
                        context.getString(R.string.theme_imported_successfully),
                        Toast.LENGTH_SHORT
                    )
                    mainDialog?.dismiss()
                    showThemeDialog()
                }
            } catch (exception: Exception) {
                Log.e("ThemePreference", "Theme import failed", exception)
                Utils.showToast(context.getString(R.string.theme_import_failed), Toast.LENGTH_LONG)
            }
        }
    }

    private fun getZipFileName(uri: Uri): String {
        var fileName: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex =
                            cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) fileName = cursor.getString(nameIndex)
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (fileName == null) fileName = uri.lastPathSegment
        if (fileName?.lowercase()?.endsWith(".zip") == true) {
            fileName = fileName.substring(0, fileName.length - 4)
        }
        return fileName?.takeIf { it.isNotEmpty() }
            ?: "imported_theme_${System.currentTimeMillis()}"
    }

    companion object {
        @JvmField
        val rootDirectory = File(App.waEnhancerFolder, "themes")
    }
}
