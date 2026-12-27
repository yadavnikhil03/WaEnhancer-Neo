package com.wmods.wppenhacer.ui.widget

import android.content.Context
import android.widget.EditText
import android.widget.FrameLayout
import com.wmods.wppenhacer.R

/** Single line text field for a dialog, lined up with the dialog title. */
class DialogField(context: Context) : FrameLayout(context) {

    val input = EditText(context).apply {
        setBackgroundResource(R.drawable.bg_input)
        isSingleLine = true
    }

    init {
        val margin = (24 * resources.displayMetrics.density).toInt()
        setPadding(margin, margin / 2, margin, 0)
        addView(input)
    }
}
