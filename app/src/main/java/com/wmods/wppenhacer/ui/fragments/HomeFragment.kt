package com.wmods.wppenhacer.ui.fragments

import com.wmods.wppenhacer.databinding.ItemHomeStatusBinding
import com.wmods.wppenhacer.databinding.ItemQuickTileBinding
import com.wmods.wppenhacer.ui.widget.StatusDotView
import com.wmods.wppenhacer.ui.widget.padForTabBar
import com.wmods.wppenhacer.ui.widget.riseInChildren
import com.google.android.material.color.MaterialColors
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.widget.LinearLayout
import androidx.core.view.updateLayoutParams
import com.wmods.wppenhacer.activities.FeatureHealthActivity
import com.wmods.wppenhacer.activities.SearchActivity
import com.wmods.wppenhacer.UpdateChecker
import androidx.annotation.ColorRes
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.highcapable.yukihookapi.YukiHook
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.adapter.LogLineAdapter
import com.wmods.wppenhacer.databinding.DialogDiagnosticsLogBinding
import com.wmods.wppenhacer.databinding.FragmentHomeBinding
import com.wmods.wppenhacer.ui.fragments.base.BaseFragment
import com.wmods.wppenhacer.utils.FilePicker
import com.wmods.wppenhacer.utils.RootDiagnostics
import com.wmods.wppenhacer.xposed.core.FeatureHealth
import com.wmods.wppenhacer.xposed.core.FeatureLoader
import com.wmods.wppenhacer.xposed.core.SupportedVersions
import com.wmods.wppenhacer.xposed.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import rikka.core.util.IOUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class HomeFragment : BaseFragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    /** Version reported by each hooked app that answered since this screen was opened. */
    private val connectedVersions = HashMap<String, String?>()

    private val featureHealth = HashMap<String, FeatureHealth>()

    private var answerDeadline = 0L

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val packageName = when (intent.getStringExtra("PKG")) {
                FeatureLoader.PACKAGE_WPP -> FeatureLoader.PACKAGE_WPP
                else -> FeatureLoader.PACKAGE_BUSINESS
            }
            connectedVersions[packageName] = intent.getStringExtra("VERSION")
            FeatureHealth.fromBundle(intent.getBundleExtra("HEALTH"))
                ?.let { featureHealth[packageName] = it }
            if (_binding != null) renderStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            requireContext(),
            statusReceiver,
            IntentFilter("${BuildConfig.APPLICATION_ID}.RECEIVER_WPP"),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onDestroy() {
        requireContext().unregisterReceiver(statusReceiver)
        super.onDestroy()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)

        renderStatus()
        // libxposed binds the framework service asynchronously, refresh once it connects.
        YukiHook.Status.observeFrameworkService(viewLifecycleOwner.lifecycle) {
            if (_binding != null) renderStatus()
        }

        binding.searchCard.setOnClickListener {
            val options = ActivityOptionsCompat.makeCustomAnimation(
                requireContext(),
                R.anim.slide_in_right,
                R.anim.slide_out_left
            )
            startActivity(Intent(requireContext(), SearchActivity::class.java), options.toBundle())
        }
        binding.exportBtn.setOnClickListener { saveConfigs(requireContext()) }
        binding.importBtn.setOnClickListener { importConfigs(requireContext()) }
        binding.resetBtn.setOnClickListener { confirmReset(requireContext()) }
        binding.diagBtn.setOnClickListener { showDiagnosticsDialog() }

        binding.nestedScrollView.padForTabBar()
        createQuickSettings(inflater)
        showDeviceInfo()
        checkForUpdates()
        if (savedInstanceState == null) binding.content.riseInChildren()

        return binding.root
    }

    override fun onResume() {
        super.onResume()
        refreshQuickSettings()
        askApps()
        awaitAnswer(ANSWER_TIMEOUT)
    }

    /**
     * Asks the hooked apps to report themselves. Android holds back normal broadcasts to apps that
     * sleep in the background, for half a minute or more, so this one has foreground priority.
     */
    private fun askApps() {
        requireContext().sendBroadcast(
            Intent("${BuildConfig.APPLICATION_ID}.CHECK_WPP")
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        )
    }

    /** Until the time is up, an app that did not answer is being checked, not disconnected. */
    private fun awaitAnswer(timeout: Long) {
        answerDeadline = SystemClock.elapsedRealtime() + timeout
        renderStatus()
        binding.root.postDelayed({ if (_binding != null) renderStatus() }, timeout + 50)
    }

    /** Called by the search screen for the actions that live on this tab. */
    fun scrollToAction(key: String) {
        val target = when (key) {
            "export_config", "import_config", "reset_config" -> _binding?.backupCard
            else -> _binding?.statusCard
        } ?: return
        binding.nestedScrollView.post {
            _binding?.nestedScrollView?.smoothScrollTo(0, target.top)
        }
    }

    // region Status

    private enum class Health(@param:ColorRes val color: Int) {
        OK(R.color.log_success),
        WARNING(R.color.log_warning),
        ERROR(R.color.log_error),
        CHECKING(R.color.neo_on_surface_variant)
    }

    private fun ItemHomeStatusBinding.show(health: Health, titleText: String, summaryText: String) {
        dot.show(health)
        title.text = titleText
        summary.text = summaryText
    }

    private fun StatusDotView.show(health: Health, pulse: Boolean = false) =
        show(ContextCompat.getColor(context, health.color), pulse)

    private fun renderStatus() {
        val active = YukiHook.Status.isModuleActive
        with(binding.rowModule) {
            dot.show(if (active) Health.OK else Health.ERROR, pulse = active)
            label.text = BuildConfig.VERSION_NAME
            title.setText(if (active) R.string.module_enabled else R.string.module_disabled)
            summary.setText(R.string.module_disabled_help)
            summary.visibility = if (active) View.GONE else View.VISIBLE
        }
        renderApp(
            binding.rowWpp,
            FeatureLoader.PACKAGE_WPP,
            R.string.whatsapp_app_label,
            R.array.supported_versions_wpp,
            showWhenMissing = App.isOriginalPackage
        )
        renderApp(
            binding.rowBusiness,
            FeatureLoader.PACKAGE_BUSINESS,
            R.string.whatsapp_business_package,
            R.array.supported_versions_business,
            showWhenMissing = !App.isOriginalPackage
        )
        // The Business build of the module only works with WhatsApp Business.
        if (!App.isOriginalPackage) binding.rowWpp.root.visibility = View.GONE
    }

    private fun renderApp(
        row: ItemHomeStatusBinding,
        packageName: String,
        labelRes: Int,
        supportedRes: Int,
        showWhenMissing: Boolean
    ) {
        val connected = packageName in connectedVersions
        val packageInfo = runCatching {
            requireContext().packageManager.getPackageInfo(packageName, 0)
        }.getOrNull()
        val installed = connected || packageInfo != null
        row.root.visibility = if (installed || showWhenMissing) View.VISIBLE else View.GONE

        val label = getString(labelRes)
        row.root.setOnClickListener(null)
        row.root.isClickable = false
        if (!installed) {
            row.show(Health.ERROR, label, getString(R.string.app_not_installed))
            row.action.visibility = View.GONE
            return
        }

        val version = connectedVersions[packageName] ?: packageInfo?.versionName
        val supported = isSupportedVersion(version, resources.getStringArray(supportedRes).toList())
        val versionText = when {
            version.isNullOrBlank() -> getString(R.string.app_installed_version_unknown)
            supported -> getString(R.string.app_version_s_supported, version)
            else -> getString(R.string.app_version_s_unsupported, version)
        }
        val health = featureHealth[packageName].takeIf { connected }
        val checking = !connected && SystemClock.elapsedRealtime() < answerDeadline
        row.show(
            when {
                checking -> Health.CHECKING
                connected && supported && health?.failed.isNullOrEmpty() -> Health.OK
                else -> Health.WARNING
            },
            label,
            when {
                health != null -> "$versionText\n${describeHealth(health)}"
                connected -> versionText
                checking -> "$versionText\n${getString(R.string.app_state_checking)}"
                else -> "$versionText\n${getString(R.string.app_state_inactive)}"
            }
        )

        if (health != null) {
            row.root.setOnClickListener {
                FeatureHealthActivity.open(requireContext(), label, version.orEmpty(), health)
            }
        }

        row.action.visibility = View.VISIBLE
        if (connected) {
            row.action.setText(R.string.restart)
            row.action.setOnClickListener {
                App.instance.restartApp(packageName)
                connectedVersions.remove(packageName)
                featureHealth.remove(packageName)
                awaitAnswer(RESTART_TIMEOUT)
            }
        } else {
            row.action.setText(R.string.open)
            row.action.setOnClickListener {
                requireContext().packageManager.getLaunchIntentForPackage(packageName)
                    ?.let(::startActivity)
            }
        }
    }

    private fun describeHealth(health: FeatureHealth): String {
        val failed = health.failed.size
        return when {
            health.stoppedBy != null -> getString(R.string.health_row_stopped)
            failed > 0 -> resources.getQuantityString(R.plurals.health_row_failed, failed, failed)
            else -> getString(R.string.health_row_loaded)
        }
    }

    private fun isSupportedVersion(version: String?, supportedVersions: List<String>): Boolean =
        version != null && SupportedVersions.contains(supportedVersions, version)

    private fun showDeviceInfo() {
        binding.deviceModel.text =
            getString(R.string.device_model_value, Build.MANUFACTURER, Build.MODEL)
        binding.androidVersion.text =
            getString(R.string.android_version_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)
        binding.infoWpp.visibility = if (App.isOriginalPackage) View.VISIBLE else View.GONE
        binding.supportedWpp.text = supportedVersions(R.array.supported_versions_wpp)
        binding.supportedBusiness.text = supportedVersions(R.array.supported_versions_business)
    }

    private fun supportedVersions(versions: Int): String =
        getString(R.string.supported_versions, resources.getStringArray(versions).joinToString())

    // endregion

    // region Quick settings

    private inner class QuickTile(val key: String, val binding: ItemQuickTileBinding) {
        private var shade = 0f
        private var animator: ValueAnimator? = null

        fun show(checked: Boolean, animate: Boolean) {
            binding.root.isChecked = checked
            binding.state.setText(
                if (checked) androidx.preference.R.string.v7_preference_on
                else androidx.preference.R.string.v7_preference_off
            )
            animator?.cancel()
            val target = if (checked) 1f else 0f
            if (!animate) {
                paint(target)
                return
            }
            animator = ValueAnimator.ofFloat(shade, target).apply {
                duration = 180
                addUpdateListener { paint(it.animatedValue as Float) }
                start()
            }
        }

        private fun paint(value: Float) {
            shade = value
            fun blend(off: Int, on: Int) = ArgbEvaluator().evaluate(
                value,
                MaterialColors.getColor(binding.root, off),
                MaterialColors.getColor(binding.root, on)
            ) as Int
            binding.root.setCardBackgroundColor(blend(R.attr.colorSurfaceContainer, R.attr.colorPrimary))
            binding.title.setTextColor(blend(R.attr.colorOnSurface, R.attr.colorOnPrimary))
            binding.state.setTextColor(blend(R.attr.colorOnSurfaceVariant, R.attr.colorOnPrimary))
        }
    }

    private val quickTiles = mutableListOf<QuickTile>()

    private fun createQuickSettings(inflater: LayoutInflater) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val gap = (10 * resources.displayMetrics.density).toInt()
        quickTiles.clear()
        QUICK_SETTINGS.chunked(2).forEach { pair ->
            val row = LinearLayout(requireContext()).apply { clipChildren = false }
            pair.forEachIndexed { index, (key, title) ->
                val tile = QuickTile(key, ItemQuickTileBinding.inflate(inflater, row, false))
                if (index > 0) {
                    tile.binding.root.updateLayoutParams<LinearLayout.LayoutParams> { marginStart = gap }
                }
                tile.binding.title.setText(title)
                // The state comes from the preferences, not from the saved view state.
                tile.binding.root.isSaveEnabled = false
                tile.show(prefs.getBoolean(key, false), animate = false)
                tile.binding.root.setOnClickListener {
                    val checked = !prefs.getBoolean(key, false)
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    prefs.edit { putBoolean(key, checked) }
                    tile.show(checked, animate = true)
                }
                quickTiles += tile
                row.addView(tile.binding.root)
            }
            binding.quickTiles.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = gap }
            )
        }
    }

    private fun refreshQuickSettings() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        quickTiles.forEach { it.show(prefs.getBoolean(it.key, false), animate = false) }
    }

    // endregion

    private fun confirmReset(context: Context) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.reset_confirm_title)
            .setMessage(R.string.reset_confirm_message)
            .setPositiveButton(R.string.reset_settings) { _, _ -> resetConfigs(context) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun resetConfigs(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit {
            prefs.all.keys.forEach { key -> remove(key) }
        }
        App.instance.restartApp(FeatureLoader.PACKAGE_WPP)
        App.instance.restartApp(FeatureLoader.PACKAGE_BUSINESS)
        Utils.showToast(context.getString(R.string.configs_reset), Toast.LENGTH_SHORT)
        // Settings screens keep the old values until they are created again.
        activity?.recreate()
    }

    @Throws(JSONException::class)
    private fun getJsonObject(prefs: SharedPreferences): JSONObject {
        val entries = prefs.all
        val jsonObject = JSONObject()
        for ((key, value) in entries) {
            val type = JSONObject()
            var keyValue: Any? = value
            if (keyValue is Set<*>) {
                keyValue = JSONArray(ArrayList(keyValue))
            }
            if (keyValue != null) {
                type.put("type", keyValue.javaClass.simpleName)
                type.put("value", keyValue)
                jsonObject.put(key, type)
            }
        }
        return jsonObject
    }

    private fun saveConfigs(context: Context) {
        FilePicker.setOnUriPickedListener { uri ->
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                        val jsonObject = getJsonObject(prefs)
                        output.write(jsonObject.toString(4).toByteArray())
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.configs_saved),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        val formattedDate = dateFormat.format(Date())
        try {
            FilePicker.fileSalve.launch("wpp_enhacer_configs_$formattedDate.json")
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_file_picker, Toast.LENGTH_LONG).show()
        }
    }

    private fun parseConfigEntries(json: JSONObject): Map<String, Any> {
        val result = LinkedHashMap<String, Any>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            var raw: Any? = json.opt(key)
            var type: String? = null
            if (raw is JSONObject) {
                type = raw.optString("type").ifEmpty { null }
                raw = raw.opt("value")
            }
            if (raw == null || raw == JSONObject.NULL) continue
            val parsed = runCatching { convertConfigValue(type, raw) }.getOrNull() ?: continue
            result[key] = parsed
        }
        return result
    }

    private fun convertConfigValue(type: String?, raw: Any): Any? {
        if (raw is JSONArray) {
            val set = LinkedHashSet<String>()
            for (i in 0 until raw.length()) set.add(raw.getString(i))
            return set
        }
        val text = raw.toString()
        return when (type?.lowercase()) {
            "boolean" -> raw as? Boolean ?: text.toBooleanStrictOrNull()
            "integer", "int" -> (raw as? Number)?.toInt() ?: text.toIntOrNull()
            "long" -> (raw as? Number)?.toLong() ?: text.toLongOrNull()
            "float", "double" -> (raw as? Number)?.toFloat() ?: text.toFloatOrNull()
            "string" -> text
            else -> when (raw) {
                is Boolean -> raw
                is Int -> raw
                is Long -> raw
                is Number -> raw.toFloat()
                else -> text
            }
        }
    }

    private fun importConfigs(context: Context) {
        FilePicker.setOnUriPickedListener { uri ->
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val data = IOUtils.toString(input)
                        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                        val jsonObject = JSONObject(data)

                        val entries = parseConfigEntries(jsonObject)
                        // Importing replaces everything, so an unrelated file would wipe it all.
                        require(entries.isNotEmpty()) { context.getString(R.string.import_empty) }
                        prefs.edit(commit = true) {
                            prefs.all.keys.forEach { key -> remove(key) }
                            entries.forEach { (key, value) ->
                                when (value) {
                                    is Boolean -> putBoolean(key, value)
                                    is Int -> putInt(key, value)
                                    is Long -> putLong(key, value)
                                    is Float -> putFloat(key, value)
                                    is String -> putString(key, value)
                                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                                }
                            }
                        }
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.configs_imported),
                            Toast.LENGTH_SHORT
                        ).show()
                        App.instance.restartApp(FeatureLoader.PACKAGE_WPP)
                        App.instance.restartApp(FeatureLoader.PACKAGE_BUSINESS)
                        activity?.recreate()
                    }
                } catch (e: Exception) {
                    Log.e("importConfigs", e.message ?: "", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        try {
            FilePicker.fileCapture.launch(arrayOf("application/json"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_file_picker, Toast.LENGTH_LONG).show()
        }
    }

    private sealed interface UpdateState {
        data object Checking : UpdateState
        data object UpToDate : UpdateState
        data object Failed : UpdateState
        data class Available(val version: String) : UpdateState
    }

    private fun checkForUpdates() {
        showUpdateState(UpdateState.Checking)
        viewLifecycleOwner.lifecycleScope.launch {
            val state = withContext(Dispatchers.IO) {
                runCatching(::fetchUpdateState).getOrDefault(UpdateState.Failed)
            }
            showUpdateState(state)
        }
    }

    private fun fetchUpdateState(): UpdateState {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url(UpdateChecker.LATEST_RELEASE_API).build()

        return client.newCall(request).execute().use { response ->
            // GitHub answers 404 while the repository has no release yet.
            if (response.code == 404) return@use UpdateState.UpToDate
            if (!response.isSuccessful) return@use UpdateState.Failed

            val tag = JSONObject(response.body.string()).optString("tag_name")
            if (UpdateChecker.isNewer(tag)) UpdateState.Available(tag) else UpdateState.UpToDate
        }
    }

    private fun showUpdateState(state: UpdateState) {
        val current = getString(R.string.current_version_s, BuildConfig.VERSION_NAME)
        val row = binding.rowUpdate
        when (state) {
            UpdateState.Checking ->
                row.show(Health.OK, getString(R.string.checking_for_updates), current)

            UpdateState.UpToDate -> row.show(Health.OK, getString(R.string.up_to_date), current)

            UpdateState.Failed -> row.show(
                Health.WARNING,
                getString(R.string.update_check_failed),
                getString(R.string.update_check_failed_summary)
            )

            is UpdateState.Available -> row.show(
                Health.WARNING,
                getString(R.string.update_available),
                getString(R.string.update_available_summary, state.version)
            )
        }
        row.action.visibility = if (state is UpdateState.Available) View.VISIBLE else View.GONE
        row.action.setText(R.string.open)
        row.action.setOnClickListener {
            Utils.openLink(requireActivity(), UpdateChecker.RELEASES_URL)
        }
    }

    private fun showDiagnosticsDialog() {
        val context = requireContext()
        val dialogBinding = DialogDiagnosticsLogBinding.inflate(LayoutInflater.from(context))
        val logAdapter = LogLineAdapter()

        dialogBinding.logRecycler.layoutManager = LinearLayoutManager(context)
        dialogBinding.logRecycler.adapter = logAdapter

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.diag_dialog_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.diag_close, null)
            .setCancelable(true)
            .show()

        val handler = Handler(Looper.getMainLooper())
        val queue = ConcurrentLinkedQueue<RootDiagnostics.LogEntry>()
        val finished = AtomicBoolean(false)

        val hmaBlockMessage = getString(R.string.diag_hma_disable)
        val denylistBlockMessage = getString(R.string.diag_denylist_disable)
        RootDiagnostics.runDiagnostics(context, { entry ->
            if (!isAdded) return@runDiagnostics
            queue.add(entry)
            if (entry.message == hmaBlockMessage) {
                handler.post { dialogBinding.fixHmaButton.visibility = View.VISIBLE }
            } else if (entry.message == denylistBlockMessage) {
                handler.post { dialogBinding.fixDenylistButton.visibility = View.VISIBLE }
            }
        }) { finished.set(true) }

        dialogBinding.fixDenylistButton.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.diag_denylist_fix_confirm_title)
                .setMessage(R.string.diag_denylist_fix_confirm_message)
                .setPositiveButton(R.string.diag_hma_fix_confirm) { _, _ ->
                    dialogBinding.fixDenylistButton.isEnabled = false
                    fixMagiskDenylist(context, dialogBinding.fixDenylistButton)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        dialogBinding.fixHmaButton.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.diag_hma_fix_confirm_title)
                .setMessage(R.string.diag_hma_fix_confirm_message)
                .setPositiveButton(R.string.diag_hma_fix_confirm) { _, _ ->
                    dialogBinding.fixHmaButton.isEnabled = false
                    fixHideMyAppList(context, dialog, dialogBinding.fixHmaButton)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        val poller = object : Runnable {
            private var emptyCycles = 0

            override fun run() {
                if (!isAdded || _binding == null || !dialog.isShowing) return

                val entry = queue.poll()
                if (entry != null) {
                    emptyCycles = 0
                    logAdapter.add(entry)
                    dialogBinding.logRecycler.smoothScrollToPosition(logAdapter.itemCount - 1)
                    handler.postDelayed(this, 120)
                } else if (!finished.get()) {
                    handler.postDelayed(this, 120)
                } else if (emptyCycles < 50) {
                    emptyCycles++
                    handler.postDelayed(this, 120)
                }
            }
        }
        handler.postDelayed(poller, 120)
    }

    private fun fixHideMyAppList(
        context: Context,
        diagnosticsDialog: androidx.appcompat.app.AlertDialog,
        button: View
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = RootDiagnostics.fixHideMyAppList(context) { }
            withContext(Dispatchers.Main) {
                if (_binding == null || !isAdded) return@withContext
                button.isEnabled = true
                when (result) {
                    RootDiagnostics.FixResult.FIXED -> {
                        diagnosticsDialog.dismiss()
                        MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.diag_hma_fix_reboot_title)
                            .setMessage(R.string.diag_hma_fix_reboot_message)
                            .setCancelable(false)
                            .setPositiveButton(R.string.diag_hma_fix_reboot_now) { _, _ ->
                                RootDiagnostics.rebootDevice()
                            }
                            .setNegativeButton(R.string.diag_hma_fix_later, null)
                            .show()
                    }

                    RootDiagnostics.FixResult.NOTHING_TO_FIX ->
                        Toast.makeText(context, R.string.diag_hma_fix_nothing, Toast.LENGTH_LONG).show()

                    RootDiagnostics.FixResult.FAILED ->
                        Toast.makeText(context, R.string.diag_hma_fix_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun fixMagiskDenylist(context: Context, button: View) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = RootDiagnostics.fixMagiskDenylist(context) { }
            withContext(Dispatchers.Main) {
                if (_binding == null || !isAdded) return@withContext
                val message = when (result) {
                    RootDiagnostics.FixResult.FIXED -> R.string.diag_denylist_fix_done
                    RootDiagnostics.FixResult.NOTHING_TO_FIX -> R.string.diag_denylist_fix_nothing
                    RootDiagnostics.FixResult.FAILED -> R.string.diag_denylist_fix_failed
                }
                if (result == RootDiagnostics.FixResult.FAILED) {
                    button.isEnabled = true
                } else {
                    button.visibility = View.GONE
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        quickTiles.clear()
        _binding = null
    }

    private companion object {
        const val ANSWER_TIMEOUT = 2500L
        const val RESTART_TIMEOUT = 10_000L

        val QUICK_SETTINGS = listOf(
            "hideread" to R.string.hideread,
            "hideread_group" to R.string.hideread_group,
            "ghostmode_t" to R.string.ghostmode,
            "ghostmode_r" to R.string.ghostmode_r,
            "hidestatusview" to R.string.hidestatusview,
            "viewonce" to R.string.viewonce,
            "always_online" to R.string.always_online
        )
    }
}
