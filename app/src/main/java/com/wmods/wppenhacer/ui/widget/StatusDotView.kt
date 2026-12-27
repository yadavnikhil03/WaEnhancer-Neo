package com.wmods.wppenhacer.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.annotation.ColorInt

/** Colored dot that sends out a soft ring while the thing it describes is running. */
class StatusDotView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var pulsing = false
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2000
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    fun show(@ColorInt color: Int, pulse: Boolean) {
        paint.color = color
        pulsing = pulse
        updateAnimator()
        invalidate()
    }

    private fun updateAnimator() {
        val run = pulsing && isAttachedToWindow && isShown && ValueAnimator.areAnimatorsEnabled()
        if (run && !animator.isStarted) animator.start()
        if (!run && animator.isStarted) {
            animator.cancel()
            progress = 0f
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updateAnimator()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimator()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val core = 4.5f * density
        if (animator.isStarted) {
            paint.alpha = (110 * (1 - progress)).toInt()
            canvas.drawCircle(x, y, core + (minOf(x, y) - core) * progress, paint)
        }
        paint.alpha = 255
        canvas.drawCircle(x, y, core, paint)
    }
}
