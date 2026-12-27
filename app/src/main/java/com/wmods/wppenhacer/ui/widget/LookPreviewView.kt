package com.wmods.wppenhacer.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import com.google.android.material.color.MaterialColors
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.utils.Looks

/** A small phone that shows how WhatsApp will look. */
class LookPreviewView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val screen = RectF()
    private val shape = Path()
    private val ringColor = MaterialColors.getColor(context, R.attr.colorPrimary, 0)
    private val outlineColor = MaterialColors.getColor(context, R.attr.colorOutlineVariant, 0)

    private var background = STOCK_BACKGROUND
    private var accent = STOCK_ACCENT
    private var left = STOCK_LEFT
    private var right = STOCK_RIGHT
    private var glassBar = false
    private var ios = false

    fun show(look: Looks.Look, selected: Boolean) {
        val dynamic = look.isDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        background = if (dynamic) system(android.R.color.system_neutral1_900)
        else look.color("background_color") ?: STOCK_BACKGROUND
        accent = if (dynamic) system(android.R.color.system_accent1_300)
        else look.color("primary_color") ?: STOCK_ACCENT
        left = look.color("bubble_left")
            ?: if (dynamic) system(android.R.color.system_neutral1_800) else STOCK_LEFT
        right = look.color("bubble_right")
            ?: if (dynamic) system(android.R.color.system_accent1_700) else STOCK_RIGHT
        glassBar = look.hasGlassBar
        ios = look.isIos
        isSelected = selected
        invalidate()
    }

    private fun system(color: Int) = ContextCompat.getColor(context, color)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((104 * density).toInt(), (190 * density).toInt())

    override fun onDraw(canvas: Canvas) {
        val edge = 5 * density
        val corner = 20 * density
        screen.set(edge, edge, width - edge, height - edge)
        shape.rewind()
        shape.addRoundRect(screen, corner, corner, Path.Direction.CW)
        canvas.withClip(shape) { drawScreen(this) }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = outlineColor
        canvas.drawRoundRect(screen, corner, corner, paint)
        if (isSelected) {
            paint.strokeWidth = 2.5f * density
            paint.color = ringColor
            screen.inset(-3.5f * density, -3.5f * density)
            canvas.drawRoundRect(screen, corner + 3.5f * density, corner + 3.5f * density, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawScreen(canvas: Canvas) {
        canvas.drawColor(background)
        val x = screen.left
        val y = screen.top
        val end = screen.right
        if (ios) {
            bar(canvas, 11f, 12f, 38f, 10f, faint(240))
            bar(canvas, 58f, 10f, 28f, 14f, faint(38))
            circle(canvas, x + 65 * density, y + 17 * density, 2.6f, faint(220))
            circle(canvas, x + 79 * density, y + 17 * density, 2.6f, faint(220))
        } else {
            bar(canvas, 11f, 13f, 34f, 7f, accent)
            circle(canvas, end - 15 * density, y + 16.5f * density, 4f, faint(150))
        }

        for (row in 0..1) {
            val top = 31f + row * 23
            circle(canvas, x + 19 * density, y + (top + 8) * density, 8f, faint(56))
            bar(canvas, 32f, top + 2, if (row == 0) 34f else 26f, 4f, faint(210))
            if (ios) {
                val line = y + (top + 19) * density
                paint.color = faint(40)
                canvas.drawRect(x + 32 * density, line, end, line + 1, paint)
            }
            bar(canvas, 32f, top + 10, if (row == 0) 46f else 38f, 3.5f, faint(90))
        }
        bubble(canvas, x + 10 * density, y + 83 * density, 46f, left)
        bubble(canvas, end - 58 * density, y + 106 * density, 48f, right)

        val bottom = screen.bottom
        if (glassBar) {
            val glass = ColorUtils.blendARGB(background, 0xFFFFFFFF.toInt(), 0.16f)
            paint.color = glass
            val capsule = RectF(x + 8 * density, bottom - 30 * density, end - 8 * density, bottom - 9 * density)
            canvas.drawRoundRect(capsule, capsule.height() / 2, capsule.height() / 2, paint)
            paint.color = faint(60)
            capsule.inset(2 * density, 2 * density)
            capsule.right = capsule.left + 19 * density
            canvas.drawRoundRect(capsule, capsule.height() / 2, capsule.height() / 2, paint)
            tabs(canvas, x + 19.5f * density, end - 18 * density, bottom - 19.5f * density)
        } else {
            paint.color = faint(28)
            canvas.drawRect(x, bottom - 27 * density, end, bottom - 26 * density, paint)
            tabs(canvas, x + 17 * density, end - 17 * density, bottom - 14 * density)
        }
    }

    private fun tabs(canvas: Canvas, from: Float, to: Float, y: Float) {
        for (index in 0..3) {
            circle(canvas, from + (to - from) * index / 3, y, 3.2f, if (index == 0) accent else faint(150))
        }
    }

    private fun bubble(canvas: Canvas, x: Float, y: Float, widthDp: Float, color: Int) {
        paint.color = color
        val round = (if (ios) 9 else 6) * density
        canvas.drawRoundRect(x, y, x + widthDp * density, y + 18 * density, round, round, paint)
        paint.color = faint(170)
        canvas.drawRoundRect(
            x + 7 * density, y + 7.2f * density, x + (widthDp - 14) * density, y + 10.8f * density,
            round, round, paint
        )
    }

    /** A line of text, placed in dp from the corner of the screen. */
    private fun bar(canvas: Canvas, xDp: Float, yDp: Float, widthDp: Float, heightDp: Float, color: Int) {
        val left = screen.left + xDp * density
        val top = screen.top + yDp * density
        val round = heightDp * density / 2
        paint.color = color
        canvas.drawRoundRect(left, top, left + widthDp * density, top + heightDp * density, round, round, paint)
    }

    private fun circle(canvas: Canvas, x: Float, y: Float, radiusDp: Float, color: Int) {
        paint.color = color
        canvas.drawCircle(x, y, radiusDp * density, paint)
    }

    private fun faint(alpha: Int) = ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), alpha)

    private companion object {
        const val STOCK_BACKGROUND = 0xFF0B1014.toInt()
        const val STOCK_ACCENT = 0xFF21C063.toInt()
        const val STOCK_LEFT = 0xFF1F272A.toInt()
        const val STOCK_RIGHT = 0xFF144D37.toInt()
    }
}
