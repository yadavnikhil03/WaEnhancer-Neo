package com.wmods.wppenhacer.activities

import android.os.Bundle
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.base.BaseActivity
import com.wmods.wppenhacer.databinding.ActivityAboutBinding
import com.wmods.wppenhacer.ui.widget.DotGridDrawable
import com.wmods.wppenhacer.ui.widget.riseIn
import com.wmods.wppenhacer.ui.widget.riseInChildren
import com.wmods.wppenhacer.utils.ProjectLinks

class AboutActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
        binding.appbar.background = DotGridDrawable(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.appbar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            binding.scroll.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
            insets
        }
        if (savedInstanceState == null) {
            binding.hero.riseIn()
            binding.content.riseInChildren()
        }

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
