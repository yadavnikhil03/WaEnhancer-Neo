package com.wmods.wppenhacer.xposed.core

import android.os.Bundle

/** What happened to each feature when it was loaded in WhatsApp. The module app shows it. */
class FeatureHealth(
    /** Class names, see [FeatureSettings]. */
    val loaded: List<String>,
    val failed: List<Failure>,
    val total: Int
) {
    class Failure(val name: String, val reason: String, val details: String)

    /** Set when loading stopped early, for example on an unsupported version of WhatsApp. */
    val stoppedBy: Failure? get() = failed.firstOrNull { it.name == STARTUP }

    fun toBundle() = Bundle().apply {
        putStringArrayList(KEY_LOADED, ArrayList(loaded))
        putStringArrayList(KEY_NAMES, failed.mapTo(ArrayList()) { it.name })
        putStringArrayList(KEY_REASONS, failed.mapTo(ArrayList()) { it.reason })
        putStringArrayList(KEY_DETAILS, failed.mapTo(ArrayList()) { it.details })
        putInt(KEY_TOTAL, total)
    }

    companion object {
        /** Stands for the start of the module itself instead of a feature. */
        const val STARTUP = "MainFeatures[Critical]"

        // A broadcast can only carry a limited amount of data.
        private const val MAX_REASON = 300
        private const val MAX_DETAILS = 1500
        private const val MAX_WITH_DETAILS = 30

        private const val KEY_LOADED = "loaded"
        private const val KEY_NAMES = "names"
        private const val KEY_REASONS = "reasons"
        private const val KEY_DETAILS = "details"
        private const val KEY_TOTAL = "total"

        internal fun from(loaded: List<String>, errors: List<LoadError>, total: Int) = FeatureHealth(
            loaded = loaded,
            failed = errors.mapIndexed { index, error ->
                Failure(
                    name = error.pluginName,
                    reason = error.reason.trim().take(MAX_REASON),
                    details = if (index < MAX_WITH_DETAILS) error.errorDetail.take(MAX_DETAILS) else ""
                )
            },
            total = total
        )

        fun fromBundle(bundle: Bundle?): FeatureHealth? {
            val loaded = bundle?.getStringArrayList(KEY_LOADED) ?: return null
            val names = bundle.getStringArrayList(KEY_NAMES).orEmpty()
            val reasons = bundle.getStringArrayList(KEY_REASONS).orEmpty()
            val details = bundle.getStringArrayList(KEY_DETAILS).orEmpty()
            return FeatureHealth(
                loaded,
                names.mapIndexed { index, name ->
                    Failure(name, reasons.getOrElse(index) { "" }, details.getOrElse(index) { "" })
                },
                bundle.getInt(KEY_TOTAL)
            )
        }
    }
}
