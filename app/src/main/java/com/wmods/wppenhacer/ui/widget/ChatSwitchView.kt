package com.wmods.wppenhacer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A glass capsule with two titles. The highlight lies at [position], so it can follow the finger
 * while pages are swiped. Unread chats are counted next to the titles.
 */
@SuppressLint("ViewConstructor")
class ChatSwitchView(
    context: Context,
    private val titles: List<String>,
    night: Boolean,
    private val accent: Int,
    private val onSelect: (Int) -> Unit
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val inset = 4 * density
    private val activeColor = if (night) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    private val idleColor = if (night) 0xFF9A9AA0.toInt() else 0xFF6E6E73.toInt()
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (night) 0xFF3A3A3D.toInt() else 0xFFE7E7EB.toInt()
    }
    private val counts = IntArray(titles.size)
    private var room = 0
    private val cells = titles.mapIndexed { index, title ->
        TextView(context).apply {
            text = title
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            val side = (12 * density).toInt()
            setPadding(side, 0, side, 0)
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelect(index)
            }
        }
    }

    /** 0 is the first title, 1 the second one. */
    var position = -1f
        set(value) {
            val place = value.coerceIn(0f, 1f)
            if (abs(place - field) < 0.001f) return
            field = place
            cells.forEachIndexed { index, cell ->
                val share = 1 - abs(place - index)
                cell.setTextColor(ColorUtils.blendARGB(idleColor, activeColor, share))
                if (cell.isSelected != share > 0.5f) cell.isSelected = share > 0.5f
            }
            invalidate()
        }

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)
        background = GlassShape(
            density,
            if (night) 0xFF1E1E20.toInt() else 0xFFFFFFFF.toInt(),
            if (night) 0x40FFFFFF else 0x24000000
        )
        cells.forEach { addView(it, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        position = 0f
    }

    fun setCount(index: Int, count: Int) {
        if (counts[index] == count) return
        counts[index] = count
        val text = SpannableStringBuilder(titles[index])
        if (count > 0) {
            val start = text.length
            text.append("  ").append(if (count > 99) "99+" else count.toString())
            text.setSpan(ForegroundColorSpan(accent), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(0.86f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        cells[index].text = text
        fit()
    }

    /** Both halves are as wide as the longer title. The text gets smaller when there is less room. */
    fun setRoom(width: Int) {
        if (width == room) return
        room = width
        fit()
    }

    private fun fit() {
        if (room <= 0) return
        var size = TEXT_DP
        var cell = widestCell(size)
        while (cell * 2 > room && size > MIN_TEXT_DP) {
            size -= 0.5f
            cell = widestCell(size)
        }
        cells.forEach {
            if (it.textSize != size * density) it.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * density)
        }
        val width = min(room, 2 * max(cell, (MIN_CELL_DP * density).toInt()))
        val params = layoutParams ?: return
        if (params.width == width) return
        params.width = width
        layoutParams = params
    }

    /** The cells are not measured for this, or their text would lose its place until the next layout. */
    private fun widestCell(size: Float) = cells.maxOf {
        val paint = TextPaint(it.paint).apply { textSize = size * density }
        ceil(Layout.getDesiredWidth(it.text, paint)).toInt() + it.paddingLeft + it.paddingRight
    }

    override fun onDraw(canvas: Canvas) {
        val cell = cells.first().width.toFloat()
        val from = cells.first().left
        val left = from + (cells.last().left - from) * position
        val radius = height / 2f - inset
        canvas.drawRoundRect(
            left + inset, inset, left + cell - inset, height - inset, radius, radius, pillPaint
        )
    }

    private companion object {
        const val TEXT_DP = 15f
        const val MIN_TEXT_DP = 12f
        const val MIN_CELL_DP = 74f
    }
}
