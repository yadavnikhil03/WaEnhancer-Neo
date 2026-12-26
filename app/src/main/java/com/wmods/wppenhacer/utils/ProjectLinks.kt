package com.wmods.wppenhacer.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.net.toUri
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.BuildConfig
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.FeatureLoader

/** Pages of the WaEnhancer Neo project that the app links to. */
object ProjectLinks {
    const val MAINTAINER = "https://github.com/yadavnikhil03"
    const val WEBSITE = "https://yadavnikhil03.github.io/WaEnhancer-Neo/"
    const val REPOSITORY = "https://github.com/${BuildConfig.UPDATE_REPO}"
    const val RELEASES = "$REPOSITORY/releases"
    const val CONTRIBUTORS = "$REPOSITORY/graphs/contributors"
    const val LICENSE = "$REPOSITORY/blob/master/LICENSE"

    fun open(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Opens the bug report form with the versions and device already filled in.
     * The query names are the field ids of .github/ISSUE_TEMPLATE/bug_report.yml.
     */
    fun reportProblem(context: Context) {
        val url = "$REPOSITORY/issues/new".toUri().buildUpon()
            .appendQueryParameter("template", "bug_report.yml")
            .appendQueryParameter("wae_version", BuildConfig.VERSION_NAME)
            .appendQueryParameter("whatsapp_version", installedWhatsAppVersions(context))
            .appendQueryParameter(
                "device",
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}"
            )
            .build()
        open(context, url.toString())
    }

    private fun installedWhatsAppVersions(context: Context): String {
        val apps = buildList {
            if (App.isOriginalPackage) add("WhatsApp" to FeatureLoader.PACKAGE_WPP)
            add("WhatsApp Business" to FeatureLoader.PACKAGE_BUSINESS)
        }
        return apps.mapNotNull { (name, packageName) ->
            runCatching { context.packageManager.getPackageInfo(packageName, 0).versionName }
                .getOrNull()
                ?.let { "$name $it" }
        }.joinToString()
    }
}
