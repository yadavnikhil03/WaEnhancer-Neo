package com.wmods.wppenhacer.activities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.base.BaseActivity
import com.wmods.wppenhacer.adapter.FeatureHealthAdapter
import com.wmods.wppenhacer.databinding.ActivityFeatureHealthBinding
import com.wmods.wppenhacer.utils.FeatureCatalog
import com.wmods.wppenhacer.utils.ProjectLinks
import com.wmods.wppenhacer.xposed.core.FeatureHealth
import com.wmods.wppenhacer.xposed.core.FeatureSettings

/** Lists which features started in WhatsApp and which did not, and helps to report the latter. */
class FeatureHealthActivity : BaseActivity() {

    private lateinit var health: FeatureHealth
    private lateinit var appName: String
    private lateinit var appVersion: String

    private val settingTitles by lazy {
        FeatureCatalog.getAllFeatures(this).associate { it.key to it.title }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityFeatureHealthBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }

        health = FeatureHealth.fromBundle(intent.getBundleExtra(EXTRA_HEALTH)) ?: return finish()
        appName = intent.getStringExtra(EXTRA_APP).orEmpty()
        appVersion = intent.getStringExtra(EXTRA_VERSION).orEmpty()

        binding.toolbar.subtitle = "$appName $appVersion"
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = FeatureHealthAdapter(buildRows(), ::showDetails)
        binding.btnCopy.setOnClickListener { copyReport() }
        // The report is too long for a link, so it goes to the clipboard to be pasted in the form.
        binding.btnReport.setOnClickListener {
            copyReport()
            ProjectLinks.reportProblem(this)
        }
    }

    private fun buildRows(): List<FeatureHealthAdapter.Row> = buildList {
        add(FeatureHealthAdapter.Row.Heading(summary(), getString(R.string.health_note)))
        health.failed.forEach { failure ->
            add(
                FeatureHealthAdapter.Row.Feature(
                    titleOf(failure.name), failure.reason, failure
                )
            )
        }
        // Helpers without a setting mean nothing to the user while they work.
        health.loaded.filter { it in FeatureSettings.byFeature }
            .map { FeatureHealthAdapter.Row.Feature(titleOf(it), getString(R.string.health_loaded), null) }
            .sortedBy { it.title.lowercase() }
            .let(::addAll)
    }

    private fun summary(): String = when {
        health.stoppedBy != null -> getString(R.string.health_stopped)
        health.failed.isNotEmpty() -> resources.getQuantityString(
            R.plurals.health_failed, health.failed.size, health.failed.size
        )
        else -> getString(R.string.health_all_loaded)
    }

    private fun settingsOf(feature: String): List<String> =
        FeatureSettings.byFeature[feature].orEmpty().mapNotNull(settingTitles::get)

    /** The names of its settings, because the class name says nothing to the user. */
    private fun titleOf(feature: String): String {
        if (feature == FeatureHealth.STARTUP) return getString(R.string.health_startup)
        val settings = settingsOf(feature)
        if (settings.isEmpty()) return feature
        val shown = settings.take(MAX_SETTINGS_IN_TITLE).joinToString()
        val hidden = settings.size - MAX_SETTINGS_IN_TITLE
        return if (hidden > 0) getString(R.string.health_and_more, shown, hidden) else shown
    }

    private fun showDetails(failure: FeatureHealth.Failure) {
        val settings = settingsOf(failure.name)
        val message = buildString {
            if (settings.isNotEmpty()) {
                append(getString(R.string.health_affected)).append('\n')
                settings.forEach { append("• ").append(it).append('\n') }
                append('\n')
            }
            append(failure.name).append('\n').append(failure.reason)
            if (failure.details.isNotEmpty()) append("\n\n").append(failure.details)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.health_not_loaded)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** In English and with the class names, because it is meant for the bug report. */
    private fun buildReport() = buildString {
        appendLine("$appName $appVersion")
        appendLine("WaEnhancer Neo ${BuildConfig.VERSION_NAME}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        appendLine("Loaded: ${health.loaded.size} of ${health.total}")
        appendLine("Failed: ${health.failed.size}")
        for (failure in health.failed) {
            appendLine()
            appendLine("${failure.name}: ${failure.reason}")
            if (failure.details.isNotEmpty()) appendLine(failure.details)
        }
    }.trim()

    private fun copyReport() {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.health_title), buildReport()))
        Toast.makeText(this, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_HEALTH = "health"
        private const val EXTRA_APP = "app"
        private const val EXTRA_VERSION = "version"
        private const val MAX_SETTINGS_IN_TITLE = 3

        fun open(context: Context, app: String, version: String, health: FeatureHealth) {
            context.startActivity(
                Intent(context, FeatureHealthActivity::class.java)
                    .putExtra(EXTRA_HEALTH, health.toBundle())
                    .putExtra(EXTRA_APP, app)
                    .putExtra(EXTRA_VERSION, version)
            )
        }
    }
}
