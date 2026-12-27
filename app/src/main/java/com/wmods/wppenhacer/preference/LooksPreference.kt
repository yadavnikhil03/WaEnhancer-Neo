package com.wmods.wppenhacer.preference

import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.ui.widget.LookPreviewView
import com.wmods.wppenhacer.utils.Looks
import com.wmods.wppenhacer.xposed.core.FeatureLoader

/** A strip of complete looks for WhatsApp. A tap sets all settings of a look at once. */
class LooksPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    private var restartNeeded = false

    init {
        layoutResource = R.layout.preference_looks
        isPersistent = false
        isSelectable = false
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val preferences = sharedPreferences ?: return
        val strip = holder.findViewById(R.id.looks) as LinearLayout
        val footer = holder.findViewById(R.id.footer)

        val looks = Looks.choices(preferences).filter {
            !it.isDynamic || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        }
        // Views are kept, so the strip stays where the user scrolled it.
        if (strip.children.map { it.tag }.toList() != looks.map { it.id }) {
            strip.removeAllViews()
            looks.forEach { strip.addView(createItem(strip, it)) }
        }
        val current = Looks.current(preferences)?.id ?: looks.first().id
        looks.forEachIndexed { index, look -> show(strip.getChildAt(index), look, look.id == current) }

        footer.isVisible = restartNeeded
        holder.findViewById(R.id.restart).setOnClickListener {
            App.instance.restartApp(FeatureLoader.PACKAGE_WPP)
            App.instance.restartApp(FeatureLoader.PACKAGE_BUSINESS)
            restartNeeded = false
            notifyChanged()
        }
    }

    private fun createItem(strip: LinearLayout, look: Looks.Look): View =
        LayoutInflater.from(context).inflate(R.layout.item_look, strip, false).apply {
            tag = look.id
            findViewById<FrameLayout>(R.id.preview).addView(LookPreviewView(context))
        }

    private fun show(item: View, look: Looks.Look, selected: Boolean) {
        val preview = item.findViewById<FrameLayout>(R.id.preview).getChildAt(0) as LookPreviewView
        preview.show(look, selected)
        item.findViewById<TextView>(R.id.name).text =
            look.name ?: context.getString(R.string.looks_own)
        item.isSelected = selected
        item.setOnClickListener {
            if (item.isSelected) return@setOnClickListener
            restartNeeded = true
            sharedPreferences?.let { preferences -> Looks.apply(preferences, look) }
            notifyChanged()
        }
    }
}
