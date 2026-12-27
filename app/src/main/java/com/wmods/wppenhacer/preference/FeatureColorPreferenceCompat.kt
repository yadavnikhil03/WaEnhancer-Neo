package com.wmods.wppenhacer.preference

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.preference.PreferenceViewHolder
import com.jaredrummler.android.colorpicker.ColorPanelView
import com.jaredrummler.android.colorpicker.ColorPreferenceCompat
import com.wmods.wppenhacer.R

class FeatureColorPreferenceCompat(context: Context, attrs: AttributeSet?) :
    ColorPreferenceCompat(context, attrs) {

    init {
        setLayoutResource(R.layout.preference_feature_color)
    }

    private val savedColor: Int
        get() = super.getPersistedInt(DEFAULT_COLOR)

    override fun getPersistedInt(defaultReturnValue: Int): Int =
        savedColor.takeIf { it != DEFAULT_COLOR } ?: defaultReturnValue

    /** Shows the stored color after it was changed somewhere else. */
    fun refresh() {
        if (savedColor == DEFAULT_COLOR) notifyChanged() else saveValue(savedColor)
    }

    private fun resetColor() {
        persistInt(DEFAULT_COLOR)
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        val color = savedColor
        (holder.findViewById(R.id.cpv_preference_preview_color_panel) as? ColorPanelView)?.color =
            color
        holder.findViewById(R.id.reset_color)?.apply {
            visibility = if (color == DEFAULT_COLOR) View.GONE else View.VISIBLE
            setOnClickListener { resetColor() }
        }

        val widgetFrame = holder.findViewById(android.R.id.widget_frame) as? FrameLayout

        if (widgetFrame != null) {
            for (index in 0 until widgetFrame.childCount) {
                val child = widgetFrame.getChildAt(index)
                val layoutParams = child.layoutParams
                if (layoutParams is FrameLayout.LayoutParams) {
                    layoutParams.gravity = Gravity.CENTER
                    child.layoutParams = layoutParams
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_COLOR = 0
    }
}
