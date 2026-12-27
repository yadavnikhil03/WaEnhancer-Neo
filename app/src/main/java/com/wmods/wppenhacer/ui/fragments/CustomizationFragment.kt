package com.wmods.wppenhacer.ui.fragments

import android.content.SharedPreferences
import android.os.Bundle
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.preference.LooksPreference
import com.wmods.wppenhacer.ui.fragments.base.BasePreferenceFragment
import com.wmods.wppenhacer.utils.Looks

class CustomizationFragment : BasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        setPreferencesFromResource(R.xml.fragment_customization, rootKey)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (key in Looks.keys) findPreference<LooksPreference>("looks")?.refresh()
    }

}
