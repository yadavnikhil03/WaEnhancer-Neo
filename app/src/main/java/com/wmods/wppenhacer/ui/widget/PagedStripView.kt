package com.wmods.wppenhacer.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import kotlin.math.abs

/**
 * A horizontal strip inside of pages that are swiped, too. The page only gets a swipe
 * when the strip has nothing left to show in that direction.
 */
class PagedStripView(context: Context, attrs: AttributeSet?) : HorizontalScrollView(context, attrs) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var undecided = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                undecided = true
                parent.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> if (undecided) {
                val dx = event.x - startX
                val dy = event.y - startY
                if (abs(dx) > slop || abs(dy) > slop) {
                    undecided = false
                    val ownSwipe = abs(dx) > abs(dy) && canScrollHorizontally(if (dx < 0) 1 else -1)
                    if (!ownSwipe) parent.requestDisallowInterceptTouchEvent(false)
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }
}
