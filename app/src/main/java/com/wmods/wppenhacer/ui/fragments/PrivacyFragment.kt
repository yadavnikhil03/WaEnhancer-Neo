package com.wmods.wppenhacer.ui.fragments

import android.os.Bundle
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.ui.fragments.base.BasePreferenceFragment

class PrivacyFragment : BasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        setPreferencesFromResource(R.xml.fragment_privacy, rootKey)
    }
}
