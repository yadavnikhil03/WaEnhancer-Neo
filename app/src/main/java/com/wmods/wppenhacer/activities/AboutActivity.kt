package com.wmods.wppenhacer.activities

import android.os.Bundle
import android.view.View
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.base.BaseActivity
import com.wmods.wppenhacer.databinding.ActivityAboutBinding
import com.wmods.wppenhacer.utils.ProjectLinks

class AboutActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvVersion.text = getString(R.string.about_version, BuildConfig.VERSION_NAME)

        binding.btnReport.setOnClickListener { ProjectLinks.reportProblem(this) }
        binding.btnWebsite.opens(ProjectLinks.WEBSITE)
        binding.btnReleases.opens(ProjectLinks.RELEASES)
        binding.btnGithub.opens(ProjectLinks.REPOSITORY)
        binding.btnMaintainer.opens(ProjectLinks.MAINTAINER)
        binding.btnContributors.opens(ProjectLinks.CONTRIBUTORS)
        binding.btnLicense.opens(ProjectLinks.LICENSE)
    }

    private fun View.opens(url: String) = setOnClickListener { ProjectLinks.open(context, url) }
}
