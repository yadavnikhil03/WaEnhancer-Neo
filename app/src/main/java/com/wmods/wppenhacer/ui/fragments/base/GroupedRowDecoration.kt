package com.wmods.wppenhacer.ui.fragments.base

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.wmods.wppenhacer.R

/** Draws the rows between two section titles as one rounded card with thin gaps. */
class GroupedRowDecoration(
    context: Context,
    private val preferences: () -> List<Preference>
) : RecyclerView.ItemDecoration() {

    private val density = context.resources.displayMetrics.density
    private val gap = (2 * density).toInt()
    private val outerRadius = 20 * density
    private val innerRadius = 4 * density
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(context, R.attr.colorSurfaceContainer, 0)
    }

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        outRect.bottom = gap
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val items = preferences()
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val position = parent.getChildAdapterPosition(child)
            val item = items.getOrNull(position) ?: continue
            if (item is PreferenceCategory) continue

            val previous = items.getOrNull(position - 1)
            val next = items.getOrNull(position + 1)
            val top = if (previous == null || previous is PreferenceCategory) outerRadius else innerRadius
            val bottom = if (next == null || next is PreferenceCategory) outerRadius else innerRadius

            path.rewind()
            path.addRoundRect(
                child.left + child.translationX,
                child.top + child.translationY,
                child.right + child.translationX,
                child.bottom + child.translationY,
                floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom),
                Path.Direction.CW
            )
            canvas.drawPath(path, paint)
        }
    }
}
