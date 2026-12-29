package com.wmods.wppenhacer.ui.fragments.base

import com.google.android.material.color.MaterialColors
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.preference.TwoStatePreference
import androidx.preference.ListPreference
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.animation.doOnEnd
import android.text.style.ForegroundColorSpan
import android.text.Spanned
import android.text.SpannableStringBuilder
import android.graphics.drawable.ColorDrawable
import android.animation.ValueAnimator
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.preference.SeekBarPreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jaredrummler.android.colorpicker.ColorPreferenceCompat
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.MainActivity
import com.wmods.wppenhacer.preference.ContactPickerPreference
import com.wmods.wppenhacer.preference.FeatureColorPreferenceCompat
import com.wmods.wppenhacer.preference.FloatSeekBarPreference
import com.wmods.wppenhacer.preference.LooksPreference
import com.wmods.wppenhacer.utils.NewOptions
import com.wmods.wppenhacer.xposed.utils.Utils
import com.google.android.material.transition.MaterialSharedAxis
import com.wmods.wppenhacer.ui.widget.padForTabBar
import rikka.material.preference.MaterialSwitchPreference
import java.util.Objects

abstract class BasePreferenceFragment : PreferenceFragmentCompat(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    @JvmField
    protected var mPrefs: SharedPreferences? = null
    private val prefs: SharedPreferences
        get() = checkNotNull(mPrefs)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NewOptions.markSeen(requireContext(), javaClass.name)
        // Opening a sub-screen slides it in, going back slides it out again.
        enterTransition = pageTransition(forward = true)
        exitTransition = pageTransition(forward = true)
        returnTransition = pageTransition(forward = false)
        reenterTransition = pageTransition(forward = false)
    }

    private fun pageTransition(forward: Boolean) =
        MaterialSharedAxis(MaterialSharedAxis.X, forward).setDuration(250)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        mPrefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        prefs.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        applyRowStyle(preferenceScreen)
        updatePreferenceStates(null)
        monitorPreference()
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (view as? ViewGroup)?.isTransitionGroup = true
        setDivider(null)
        listView.addItemDecoration(GroupedRowDecoration(requireContext()) {
            visiblePreferences(preferenceScreen)
        })
        listView.clipToPadding = false
        listView.updatePadding(top = resources.getDimensionPixelSize(R.dimen.spacing_small))
        listView.isVerticalScrollBarEnabled = false
        listView.padForTabBar()
    }

    @SuppressLint("RestrictedApi")
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val label = holder.findViewById(R.id.new_label) ?: return
                val preference = getItem(position)
                label.isVisible = NewOptions.isNew(label.context, preference?.key ?: preference?.fragment)
            }
        }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        if (NewOptions.markSeen(requireContext(), preference.key)) {
            val position = visiblePreferences(preferenceScreen).indexOf(preference)
            // With a payload the row does not flash.
            if (position >= 0) listView.adapter?.notifyItemChanged(position, preference)
        }
        return super.onPreferenceTreeClick(preference)
    }

    private fun applyRowStyle(group: PreferenceGroup?) {
        if (group == null) return

        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            preference.isIconSpaceReserved = false
            if (preference is PreferenceCategory) {
                preference.layoutResource = R.layout.preference_card_category
                preference.isSelectable = false
                applyRowStyle(preference)
                continue
            }

            when (preference) {
                is MaterialSwitchPreference -> {
                    preference.layoutResource = R.layout.preference_feature_switch
                    preference.widgetLayoutResource = R.layout.preference_widget_material3_switch
                }

                is FloatSeekBarPreference -> preference.layoutResource =
                    R.layout.preference_feature_seekbar

                is SeekBarPreference -> preference.layoutResource =
                    R.layout.preference_feature_standard_seekbar

                is LooksPreference -> Unit

                is ColorPreferenceCompat -> preference.layoutResource =
                    R.layout.preference_feature_color

                else -> preference.layoutResource = R.layout.preference_feature_list
            }
            if (preference is ListPreference) showCurrentValue(preference)
        }
    }

    /** Shows the selected option under the description, so the row does not need to be opened. */
    private fun showCurrentValue(preference: ListPreference) {
        if (preference.summaryProvider != null) return
        // A "%s" summary is the selected option itself, not a description.
        val description = preference.summary?.toString().orEmpty()
            .takeIf { it != preference.entry?.toString() }.orEmpty()
        val color = MaterialColors.getColor(requireContext(), R.attr.colorPrimary, 0)
        preference.summaryProvider = Preference.SummaryProvider<ListPreference> { list ->
            val entry = list.entry?.toString().orEmpty()
            SpannableStringBuilder(description).apply {
                if (entry.isEmpty()) return@apply
                if (isNotEmpty()) append('\n')
                val start = length
                append(entry)
                setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        App.instance.sendBroadcast(Intent("${BuildConfig.APPLICATION_ID}.MANUAL_RESTART"))
        if (!isAdded) return
        // The same setting can be changed from the home tab or by choosing a look.
        if (key != null && sharedPreferences.contains(key)) {
            when (val preference = findPreference<Preference>(key)) {
                is TwoStatePreference -> {
                    val checked = sharedPreferences.getBoolean(key, preference.isChecked)
                    if (preference.isChecked != checked) preference.isChecked = checked
                }

                is ListPreference -> {
                    val value = sharedPreferences.getString(key, preference.value)
                    if (preference.value != value) preference.value = value
                }

                is SeekBarPreference -> {
                    val value = sharedPreferences.getInt(key, preference.value)
                    if (preference.value != value) preference.value = value
                }

                is FeatureColorPreferenceCompat -> preference.refresh()
            }
        }
        updatePreferenceStates(key)
    }

    override fun onDestroy() {
        super.onDestroy()
        mPrefs?.unregisterOnSharedPreferenceChangeListener(this)
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ContactPickerPreference.REQUEST_CONTACT_PICKER) return
        if (resultCode != Activity.RESULT_OK || data == null) return
        val key = data.getStringExtra("key") ?: return
        findPreference<ContactPickerPreference>(key)?.handleActivityResult(requestCode, resultCode, data)
    }

    private fun setPreferenceState(key: String, enabled: Boolean) {
        val preference = findPreference<Preference>(key) ?: return
        preference.isEnabled = enabled
        if (preference is MaterialSwitchPreference && !enabled) {
            preference.isChecked = false
        }
    }

    private fun monitorPreference() {
        findPreference<MaterialSwitchPreference>("downloadstatus")?.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue -> checkStoragePermission(newValue) }

        findPreference<MaterialSwitchPreference>("downloadviewonce")?.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue -> checkStoragePermission(newValue) }

        findPreference<MaterialSwitchPreference>("force_disable_emojis")?.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue ->
                if (newValue is Boolean && newValue) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.force_disable_emojis_alert_title)
                        .setMessage(R.string.force_disable_emojis_alert_msg)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
                true
            }

        findPreference<MaterialSwitchPreference>("hide_launcher_icon")?.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue ->
                if (newValue is Boolean && newValue) {
                    prefs.edit().putBoolean("open_wae", true).apply()
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.hide_launcher_icon_dialog_title)
                        .setMessage(R.string.hide_launcher_icon_dialog_msg)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
                true
            }
    }

    private fun setLauncherIconHidden(hidden: Boolean) {
        val context = context ?: return
        val state = if (hidden) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context.packageName, "${MainActivity::class.java.name.substringBeforeLast('.')}.LauncherActivity"),
            state,
            PackageManager.DONT_KILL_APP
        )
    }

    private fun checkStoragePermission(newValue: Any?): Boolean {
        if (newValue is Boolean && newValue) {
            val needsPermission =
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) ||
                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
                                ContextCompat.checkSelfPermission(
                                    requireContext(),
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                ) != PackageManager.PERMISSION_GRANTED)
            if (needsPermission) {
                App.showRequestStoragePermission(requireActivity())
                return false
            }
        }
        return true
    }

    @SuppressLint("ApplySharedPref")
    private fun updatePreferenceStates(key: String?) {
        val changeColorEnabled = prefs.getBoolean("changecolor", false)
        val changeColorMode = prefs.getString("changecolor_mode", "manual")
        val monetAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val useMonetColors =
            changeColorEnabled && monetAvailable && Objects.equals(changeColorMode, "monet")

        setPreferenceState("changecolor_mode", changeColorEnabled && monetAvailable)
        setPreferenceState("primary_color", changeColorEnabled && !useMonetColors)
        setPreferenceState("background_color", changeColorEnabled && !useMonetColors)
        setPreferenceState("text_color", changeColorEnabled && !useMonetColors)

        if (key == "thememode") {
            App.setThemeMode(prefs.getString("thememode", "0")!!.toInt())
        }

        val colorMode = prefs.getString("wae_color_mode", "preset")
        val useMonet =
            Objects.equals(colorMode, "monet") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        setPreferenceState("wae_color_preset", !useMonet)

        if (key == "wae_color_mode" || key == "wae_color_preset") {
            activity?.recreate()
        }

        if (key == "hide_launcher_icon") {
            setLauncherIconHidden(prefs.getBoolean("hide_launcher_icon", false))
        }

        if (key == "force_english") {
            prefs.edit().commit()
            context?.let(Utils::doRestart)
        }

        val igstatus = prefs.getBoolean("igstatus", false)
        setPreferenceState("oldstatus", !igstatus)

        val oldstatus = prefs.getBoolean("oldstatus", false)
        setPreferenceState("verticalstatus", !oldstatus)
        setPreferenceState("channels", !oldstatus)
        setPreferenceState("removechannel_rec", !oldstatus)
        setPreferenceState("status_style", !oldstatus)
        setPreferenceState("igstatus", !oldstatus)

        val channels = prefs.getBoolean("channels", false)
        setPreferenceState("removechannel_rec", !channels && !oldstatus)

        val freezelastseen = prefs.getBoolean("freezelastseen", false)
        setPreferenceState("show_freezeLastSeen", !freezelastseen)
        setPreferenceState("showonlinetext", !freezelastseen)
        setPreferenceState("dotonline", !freezelastseen)

        val separategroups = prefs.getBoolean("separategroups", false)
        val separatebusiness = prefs.getBoolean("separatebusiness", false)
        setPreferenceState("filtergroups", !separategroups && !separatebusiness)

        val filtergroups = prefs.getBoolean("filtergroups", false)
        setPreferenceState("separategroups", !filtergroups)
        setPreferenceState("separatebusiness", !filtergroups)

        val floatingBottomBar = prefs.getBoolean("floating_bottom_bar", false)
        setPreferenceState("native_floating_navigation", !floatingBottomBar)

        val nativeFloatingNavigation = prefs.getBoolean("native_floating_navigation", false)
        setPreferenceState("floating_bottom_bar", !nativeFloatingNavigation)

        val callBlockContacts = findPreference<Preference>("call_block_contacts")
        val callWhiteContacts = findPreference<Preference>("call_white_contacts")
        if (callBlockContacts != null && callWhiteContacts != null) {
            when (prefs.getString("call_privacy", "0")!!.toInt()) {
                3 -> {
                    callBlockContacts.isEnabled = true
                    callWhiteContacts.isEnabled = false
                }

                4 -> {
                    callWhiteContacts.isEnabled = true
                    callBlockContacts.isEnabled = false
                }

                else -> {
                    callWhiteContacts.isEnabled = false
                    callBlockContacts.isEnabled = false
                }
            }
        }
    }

    /** Scroll to a preference by its key and briefly highlight it. */
    override fun scrollToPreference(preferenceKey: String) {
        view?.post {
            if (view == null) return@post
            val position = visiblePreferences(preferenceScreen).indexOfFirst { it.key == preferenceKey }
            if (position < 0) return@post
            (listView.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(position, listView.height / 3)
            listView.postDelayed({
                if (view != null) {
                    listView.findViewHolderForAdapterPosition(position)?.itemView?.let(::highlight)
                }
            }, 250)
        }
    }

    /** Preferences in the order the list adapter shows them. */
    private fun visiblePreferences(group: PreferenceGroup): List<Preference> = buildList {
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            if (!preference.isVisible) continue
            add(preference)
            if (preference is PreferenceGroup) addAll(visiblePreferences(preference))
        }
    }

    private fun highlight(row: View) {
        val color = MaterialColors.getColor(row, R.attr.colorPrimary)
        val radii = (row.background as? GroupedRowDecoration.RowRipple)?.radii
        val overlay = if (radii != null) GroupedRowDecoration.rowShape(radii, color) else ColorDrawable(color)
        row.foreground = overlay
        ValueAnimator.ofInt(70, 0).apply {
            startDelay = 400
            duration = 1100
            addUpdateListener { overlay.alpha = it.animatedValue as Int }
            doOnEnd { row.foreground = null }
            overlay.alpha = 70
            start()
        }
    }
}
