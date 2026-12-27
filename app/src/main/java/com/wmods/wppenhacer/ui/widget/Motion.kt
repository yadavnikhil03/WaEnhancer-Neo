package com.wmods.wppenhacer.ui.widget

import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.wmods.wppenhacer.R

/** Fast start and a long, soft landing. */
val softInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

/** Fades the view in while it rises into place. */
fun View.riseIn(delay: Long = 0, distanceDp: Int = 20) {
    animate().cancel()
    alpha = 0f
    translationY = distanceDp * resources.displayMetrics.density
    animate()
        .alpha(1f)
        .translationY(0f)
        .setStartDelay(delay)
        .setDuration(280)
        .setInterpolator(softInterpolator)
        .start()
}

/** Brings the children in one after the other. */
fun ViewGroup.riseInChildren() {
    children.filter { it.isVisible }.forEachIndexed { index, child ->
        child.riseIn(delay = (index * 25L).coerceAtMost(150), distanceDp = 20)
    }
}

/** Leaves room at the end of a list for the floating tab bar and the system bar. */
fun View.padForTabBar() {
    val room = resources.getDimensionPixelSize(R.dimen.tab_bar_clearance)
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        view.updatePadding(
            bottom = room + insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
        )
        insets
    }
    updatePadding(bottom = room)
    doOnAttach { ViewCompat.requestApplyInsets(it) }
}
