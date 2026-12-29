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
 * A glass capsule with two or more titles. The highlight lies at [position], so it can follow the
 * finger while pages are swiped. Unread chats are counted next to the titles.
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
            contentDescription = title
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelect(index)
            }
        }
    }

    /** 0 is the first title, 1 the second one and so on. */
    var position = -1f
        set(value) {
            val place = value.coerceIn(0f, titles.lastIndex.toFloat())
            if (abs(place - field) < 0.001f) return
            field = place
            cells.forEachIndexed { index, cell ->
                val share = max(0f, 1 - abs(place - index))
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
        cells[index].contentDescription = label(index)
        fit()
    }

    /**
     * All parts are as wide as the longest title. When there is less room each part is as wide as
     * its own title, then the space around the titles and the text get smaller. The titles are cut
     * off last and the numbers never.
     */
    fun setRoom(width: Int) {
        if (width == room) return
        room = width
        fit()
    }

    private fun label(index: Int, title: CharSequence = titles[index]): CharSequence {
        val count = counts[index]
        if (count <= 0) return title
        val text = SpannableStringBuilder(title)
        // Spaces that do not break, or the number could end up on a second line that is not shown.
        text.append("\u00A0\u00A0").append(if (count > 99) "99+" else count.toString())
        text.setSpan(ForegroundColorSpan(accent), title.length, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(RelativeSizeSpan(0.86f), title.length, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return text
    }

    private fun fit() {
        if (room <= 0) return
        var labels = titles.indices.map(::label)
        var widths = emptyList<Int>()
        val (size, side) = SIZES.firstOrNull { (size, side) ->
            widths = labels.map { cellWidth(it, size, side) }
            widths.sum() <= room
        } ?: SIZES.last()
        if (widths.sum() > room) {
            val names = titles.map { textWidth(it, size) }
            val limit = longestThatFits(names, room - (widths.sum() - names.sum()))
            labels = titles.indices.map {
                if (names[it] <= limit) labels[it]
                else label(it, TextUtils.ellipsize(titles[it], paint(size), limit.toFloat(), TextUtils.TruncateAt.END))
            }
            widths = labels.map { cellWidth(it, size, side) }
        }
        val even = widths.max() * cells.size
        val isEven = even <= room
        val width = if (isEven) min(room, max(even, (MIN_CELL_DP * density).toInt() * cells.size))
        else min(room, widths.sum())
        val padding = (side * density).toInt()
        cells.forEachIndexed { index, cell ->
            if (!TextUtils.equals(cell.text, labels[index])) cell.text = labels[index]
            if (cell.textSize != size * density) cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * density)
            if (cell.paddingLeft != padding) cell.setPadding(padding, 0, padding, 0)
            // Not by weight, as that can round a width down and then the text no longer fits.
            val cellWidth = if (isEven) 0 else widths[index]
            val weight = if (isEven) 1f else 0f
            val params = cell.layoutParams as LayoutParams
            if (params.width != cellWidth || params.weight != weight) {
                params.width = cellWidth
                params.weight = weight
                cell.layoutParams = params
            }
        }
        val params = layoutParams ?: return
        if (params.width == width) return
        params.width = width
        layoutParams = params
    }

    /** The cells are not measured for this, or their text would lose its place until the next layout. */
    private fun cellWidth(text: CharSequence, size: Float, side: Float) =
        textWidth(text, size) + 2 * (side * density).toInt()

    private fun textWidth(text: CharSequence, size: Float) =
        ceil(Layout.getDesiredWidth(text, paint(size))).toInt()

    private fun paint(size: Float): TextPaint {
        // Not inside apply, where density is the one of the paint.
        val pixels = size * density
        return TextPaint(cells[0].paint).apply { textSize = pixels }
    }

    override fun onDraw(canvas: Canvas) {
        val index = min(position.toInt(), cells.size - 2)
        val from = cells[index]
        val to = cells[index + 1]
        val left = from.left + (to.left - from.left) * (position - index)
        val right = from.right + (to.right - from.right) * (position - index)
        val radius = height / 2f - inset
        canvas.drawRoundRect(
            left + inset, inset, right - inset, height - inset, radius, radius, pillPaint
        )
    }

    internal companion object {
        private const val MIN_CELL_DP = 74f

        /** The size of the text and the space on each side of it, the preferred one first. */
        private val SIZES = listOf(15f to 12f, 15f to 10f, 15f to 8f) +
                (1..6).map { 15f - it * 0.5f to 8f }

        /** The width to which the longest names have to be cut, so that all of them fit into [room]. */
        fun longestThatFits(names: List<Int>, room: Int): Int {
            var left = room
            names.sorted().forEachIndexed { index, width ->
                val share = left / (names.size - index)
                if (width > share) return max(0, share)
                left -= width
            }
            return names.max()
        }
    }
}
