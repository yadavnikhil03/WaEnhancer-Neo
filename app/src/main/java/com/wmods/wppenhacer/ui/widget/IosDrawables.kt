package com.wmods.wppenhacer.ui.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.min

abstract class PaintedDrawable : Drawable() {
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getColorFilter(): ColorFilter? = paint.colorFilter

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A capsule with a bright upper edge, centered in the view and no taller than [maxHeight]. */
class GlassShape(
    private val density: Float,
    private val fill: Int,
    private val rim: Int,
    private val maxHeight: Float = Float.MAX_VALUE,
    private val maxWidth: Float = Float.MAX_VALUE,
    private val maxRadius: Float = Float.MAX_VALUE
) : PaintedDrawable() {

    private val shape = RectF()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }

    override fun onBoundsChange(bounds: Rect) {
        val width = min(bounds.width().toFloat(), maxWidth)
        val height = min(bounds.height().toFloat(), maxHeight)
        shape.set(0f, 0f, width, height)
        shape.offset(bounds.exactCenterX() - width / 2, bounds.exactCenterY() - height / 2)
        rimPaint.shader = LinearGradient(
            0f, shape.top, 0f, shape.bottom,
            intArrayOf(rim, ColorUtils.setAlphaComponent(rim, Color.alpha(rim) / 4), ColorUtils.setAlphaComponent(rim, Color.alpha(rim) / 2)),
            null, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (shape.width() < 4 * density) return
        val radius = min(min(shape.width(), shape.height()) / 2, maxRadius)
        paint.color = fill
        canvas.drawRoundRect(shape, radius, radius, paint)
        val inset = rimPaint.strokeWidth / 2
        canvas.drawRoundRect(
            shape.left + inset, shape.top + inset, shape.right - inset, shape.bottom - inset,
            radius - inset, radius - inset, rimPaint
        )
    }
}

/** The thin line under a list row, which starts where the text does. */
class RowLine(private val view: View, private val start: Float, color: Int) : PaintedDrawable() {
    init {
        paint.color = color
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        canvas.drawRect(
            if (rtl) bounds.left.toFloat() else bounds.left + start, bounds.bottom - 1f,
            if (rtl) bounds.right - start else bounds.right.toFloat(), bounds.bottom.toFloat(), paint
        )
    }
}

/** A title that takes the place of a logo image. */
class TitleDrawable(private val text: String, typeface: Typeface?, size: Float, color: Int) : PaintedDrawable() {
    init {
        paint.typeface = typeface
        paint.textSize = size
        paint.color = color
        paint.letterSpacing = -0.02f
    }

    private val metrics = paint.fontMetrics

    override fun getIntrinsicWidth() = paint.measureText(text).toInt() + 1
    override fun getIntrinsicHeight() = (metrics.descent - metrics.ascent).toInt() + 1

    override fun draw(canvas: Canvas) {
        val baseline = bounds.exactCenterY() - (metrics.ascent + metrics.descent) / 2
        canvas.drawText(text, bounds.left.toFloat(), baseline, paint)
    }
}

/** A chevron that points back. */
class BackChevron(private val density: Float, color: Int) : PaintedDrawable() {
    private val path = Path()

    init {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * density
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        isAutoMirrored = true
    }

    override fun getIntrinsicWidth() = (24 * density).toInt()
    override fun getIntrinsicHeight() = (24 * density).toInt()
    override fun isAutoMirrored() = true

    override fun onLayoutDirectionChanged(layoutDirection: Int) = true

    override fun draw(canvas: Canvas) {
        val direction = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        path.rewind()
        path.moveTo(x + 3.5f * density * direction, y - 8 * density)
        path.lineTo(x - 4.5f * density * direction, y)
        path.lineTo(x + 3.5f * density * direction, y + 8 * density)
        canvas.drawPath(path, paint)
    }
}

/**
 * A message bubble with round corners. It takes the place, the padding and the color of the
 * [original] image, which also has a tail and a shadow.
 */
class RoundBubble(private val original: Drawable, private val body: Body, private val radius: Float) : PaintedDrawable() {

    /** Distances from the edges of the image to the bubble in it, and its color. */
    class Body(val left: Int, val top: Int, val right: Int, val bottom: Int, val color: Int)

    init {
        paint.color = body.color
        paint.colorFilter = original.colorFilter
    }

    override fun getPadding(padding: Rect) = original.getPadding(padding)
    override fun getIntrinsicWidth() = original.intrinsicWidth
    override fun getIntrinsicHeight() = original.intrinsicHeight
    override fun getMinimumWidth() = original.minimumWidth
    override fun getMinimumHeight() = original.minimumHeight

    override fun draw(canvas: Canvas) {
        val left = bounds.left + body.left.toFloat()
        val top = bounds.top + body.top.toFloat()
        val right = bounds.right - body.right.toFloat()
        val bottom = bounds.bottom - body.bottom.toFloat()
        if (right <= left || bottom <= top) return
        val corner = min(radius, min(right - left, bottom - top) / 2)
        canvas.drawRoundRect(left, top, right, bottom, corner, corner, paint)
    }

    companion object {
        /** Draws the image once to see where its bubble is, or returns null if there is none. */
        fun measure(drawable: Drawable, size: Int): Body? {
            val old = Rect(drawable.bounds)
            val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(bitmap))
            drawable.bounds = old

            val middle = size / 2
            val color = bitmap.getPixel(middle, middle)
            val solid = Color.alpha(color) * 3 / 4
            if (solid < 20) return null
            fun isBubble(x: Int, y: Int) = Color.alpha(bitmap.getPixel(x, y)) >= solid
            val rows = 0 until size
            return Body(
                rows.first { isBubble(it, middle) }, rows.first { isBubble(middle, it) },
                size - 1 - rows.last { isBubble(it, middle) }, size - 1 - rows.last { isBubble(middle, it) },
                color
            )
        }
    }
}

/** Draws a switch of 51 x 31 dp at the end of its view. */
class IosSwitchPainter(private val density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, view: View, position: Float, onColor: Int, night: Boolean) {
        val height = min(31 * density, view.height.toFloat())
        val scale = height / 31
        val width = min(51 * scale, view.width.toFloat())
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val left = if (rtl) view.paddingLeft.toFloat().coerceAtMost(view.width - width)
        else (view.width - view.paddingRight - width).coerceAtLeast(0f)
        val top = (view.height - height) / 2
        val fraction = position.coerceIn(0f, 1f)
        val alpha = if (view.isEnabled) 255 else 110

        paint.clearShadowLayer()
        paint.color = ColorUtils.blendARGB(if (night) 0xFF39393D.toInt() else 0xFFE9E9EB.toInt(), onColor, fraction)
        paint.alpha = alpha
        canvas.drawRoundRect(left, top, left + width, top + height, height / 2, height / 2, paint)

        val radius = height / 2 - 2 * scale
        val travel = width - height
        val moved = if (rtl) 1 - fraction else fraction
        paint.color = Color.WHITE
        paint.alpha = if (view.isEnabled) 255 else 170
        paint.setShadowLayer(3 * scale, 0f, 1.5f * scale, 0x33000000)
        canvas.drawCircle(left + height / 2 + travel * moved, top + height / 2, radius, paint)
    }
}
