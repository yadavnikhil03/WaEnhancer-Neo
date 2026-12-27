package com.wmods.wppenhacer.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.google.android.material.color.MaterialColors
import com.wmods.wppenhacer.R

/** Screen background with a grid of small dots that fades out towards the bottom. */
class DotGridDrawable(context: Context) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val spacing = 14 * density
    private val radius = 0.9f * density
    private val background = MaterialColors.getColor(context, android.R.attr.colorBackground, 0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(context, R.attr.colorOnSurface, 0)
    }

    override fun draw(canvas: Canvas) {
        val area = bounds
        canvas.save()
        canvas.clipRect(area)
        canvas.drawColor(background)
        var y = area.top + spacing / 2
        while (y < area.bottom) {
            val remaining = 1 - (y - area.top) / area.height()
            paint.alpha = (MAX_ALPHA * remaining).toInt()
            var x = area.left + spacing / 2
            while (x < area.right) {
                canvas.drawCircle(x, y, radius, paint)
                x += spacing
            }
            y += spacing
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    private companion object {
        const val MAX_ALPHA = 72
    }
}
