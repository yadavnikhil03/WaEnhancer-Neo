package com.wmods.wppenhacer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.google.android.material.color.MaterialColors
import com.wmods.wppenhacer.R
import kotlin.math.abs

/**
 * Floating tab bar made of glass. The indicator flows between the tabs, follows page swipes and
 * turns into a lens that can be dragged along the bar.
 */
class PillNavigationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    class Item(
        @param:DrawableRes val outline: Int,
        @param:DrawableRes val filled: Int,
        @param:StringRes val title: Int
    )

    private class Tab(val root: View, val outline: View, val filled: View, val label: TextView) {
        val center get() = (root.left + root.right) / 2f
    }

    var onItemSelected: ((Int) -> Unit)? = null
    var onItemReselected: (() -> Unit)? = null

    /** The content that shows through the glass. */
    var backdrop: BackdropLayout? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val inset = 5 * density

    /** How far the indicator reaches past its tab, which leaves room for long labels. */
    private val bleed = 3 * density
    private val activeColor = MaterialColors.getColor(context, R.attr.colorPrimary, 0)
    private val idleColor =
        ColorUtils.setAlphaComponent(MaterialColors.getColor(context, R.attr.colorOnSurface, 0), 184)
    private val pillColor = ContextCompat.getColor(context, R.color.neo_glass_pill)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val pill = RectF()
    private val lens = RectF()

    private val glass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LiquidGlass(
            density,
            LiquidGlass.Colors(
                background = ContextCompat.getColor(context, R.color.neo_background),
                tint = ContextCompat.getColor(context, R.color.neo_glass_tint),
                rim = ResourcesCompat.getFloat(resources, R.dimen.neo_glass_rim),
                shade = ResourcesCompat.getFloat(resources, R.dimen.neo_glass_shade)
            )
        )
    } else null

    private var tabs = emptyList<Tab>()
    private var selected = 0
    private var following = false
    private var dragging = false
    private var hovered = -1
    private var downX = 0f
    private var speed = 0f

    /** Centre of the indicator, and how far it is raised from the bar. */
    private val position = FloatValueHolder()
    private val lift = FloatValueHolder()
    private val slide = SpringAnimation(position).apply {
        spring = SpringForce().setStiffness(SLIDE_STIFFNESS).setDampingRatio(0.82f)
        minimumVisibleChange = 0.5f
        addUpdateListener { _, _, velocity ->
            speed = velocity
            updateLift()
            update()
        }
        addEndListener { _, _, _, _ ->
            speed = 0f
            updateLift()
            update()
        }
    }
    private val rise = SpringAnimation(lift).apply {
        spring = SpringForce(0f).setStiffness(900f).setDampingRatio(0.78f)
        minimumVisibleChange = 0.004f
        addUpdateListener { _, _, _ -> update() }
    }
    private val startDrag = Runnable { beginDrag() }

    init {
        orientation = HORIZONTAL
        clipChildren = false
        clipToPadding = false
        setPadding((inset + bleed).toInt(), 0, (inset + bleed).toInt(), 0)
        elevation = resources.getDimension(R.dimen.neo_glass_elevation)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
    }

    fun setItems(items: List<Item>) {
        removeAllViews()
        tabs = items.mapIndexed { index, item -> createTab(index, item) }
        tabs.forEach { addView(it.root, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
    }

    private fun createTab(index: Int, item: Item): Tab {
        fun icon(drawable: Int, color: Int) = ImageView(context).apply {
            setImageResource(drawable)
            imageTintList = ColorStateList.valueOf(color)
        }

        val size = (25 * density).toInt()
        val outline = icon(item.outline, idleColor)
        val filled = icon(item.filled, activeColor)
        val icons = FrameLayout(context).apply {
            addView(outline, FrameLayout.LayoutParams(size, size))
            addView(filled, FrameLayout.LayoutParams(size, size))
        }
        val label = TextView(context).apply {
            setText(item.title)
            typeface = ResourcesCompat.getFont(context, R.font.neo_semibold)
            // Has to fit under the icon, so it does not grow with the system font size.
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
            letterSpacing = -0.01f
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(idleColor)
        }
        val root = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            clipChildren = false
            addView(icons, LayoutParams(size, size))
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (2 * density).toInt()
            })
            contentDescription = context.getString(item.title)
            isFocusable = true
            isSelected = index == selected
            accessibilityDelegate = TabDelegate
            setOnClickListener { onTabClick(index) }
        }
        label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        return Tab(root, outline, filled, label)
    }

    fun setItemVisible(index: Int, visible: Boolean) {
        tabs.getOrNull(index)?.root?.isVisible = visible
    }

    /** Marks a tab as selected. The indicator is left alone while it follows a swipe. */
    fun select(index: Int) {
        if (index == selected) return
        selected = index
        tabs.forEachIndexed { position, tab -> tab.root.isSelected = position == index }
        if (!following && !dragging) slideToSelected()
    }

    /** Places the indicator between two tabs while the pages are being swiped. */
    fun follow(index: Int, offset: Float) {
        if (dragging) return
        val from = tabs.getOrNull(index) ?: return
        val to = tabs.getOrNull(index + 1)?.takeIf { it.root.isVisible } ?: from
        following = true
        slide.cancel()
        speed = 0f
        position.value = from.center + (to.center - from.center) * offset
        updateLift()
        update()
    }

    fun stopFollowing() {
        if (!following) return
        following = false
        slideToSelected()
    }

    private fun onTabClick(index: Int) {
        if (index == selected) {
            onItemReselected?.invoke()
            return
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        onItemSelected?.invoke(index)
    }

    // The bar handles touches itself, so a finger can grab the indicator and move it.

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility") // Taps end in performClick of the tab.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                parent.requestDisallowInterceptTouchEvent(true)
                tabAt(event.x)?.let { press(it, true) }
                postDelayed(startDrag, HOLD_DELAY)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.x - downX) > touchSlop) beginDrag()
                downX = if (dragging) event.x else downX
                if (dragging) dragTo(event.x)
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(startDrag)
                tabs.forEach { press(it, false) }
                if (dragging) endDrag(tabAt(event.x)) else tabAt(event.x)?.root?.performClick()
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(startDrag)
                tabs.forEach { press(it, false) }
                if (dragging) endDrag(null)
            }
        }
        return true
    }

    private fun press(tab: Tab, pressed: Boolean) {
        val scale = if (pressed) 0.92f else 1f
        tab.root.animate().scaleX(scale).scaleY(scale).setDuration(130)
            .setInterpolator(softInterpolator).start()
    }

    private fun beginDrag() {
        removeCallbacks(startDrag)
        if (dragging || tabs.isEmpty()) return
        dragging = true
        following = false
        hovered = selected
        tabs.forEach { press(it, false) }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        animate().scaleX(1.025f).scaleY(1.025f).setDuration(170)
            .setInterpolator(softInterpolator).start()
        slide.spring.stiffness = DRAG_STIFFNESS
        updateLift()
        dragTo(downX)
    }

    private fun dragTo(x: Float) {
        val centers = tabs.filter { it.root.isVisible }.map { it.center }
        slide.animateToFinalPosition(x.coerceIn(centers.min(), centers.max()))
        val index = tabs.indexOf(tabAt(x))
        if (index >= 0 && index != hovered) {
            hovered = index
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun endDrag(target: Tab?) {
        dragging = false
        animate().scaleX(1f).scaleY(1f).setDuration(210).setInterpolator(softInterpolator).start()
        val index = tabs.indexOf(target)
        if (index >= 0 && index != selected) onItemSelected?.invoke(index)
        slideToSelected()
    }

    private fun tabAt(x: Float): Tab? =
        tabs.filter { it.root.isVisible }.minByOrNull { abs(it.center - x) }

    private val startSlide = Runnable {
        val tab = tabs.getOrNull(selected) ?: return@Runnable
        if (dragging || following || !isLaidOut || tab.root.width == 0) return@Runnable
        slide.spring.stiffness = SLIDE_STIFFNESS
        slide.animateToFinalPosition(tab.center)
        updateLift()
    }

    /** Waits for the frame in which the new page is built, or the way would be skipped over. */
    private fun slideToSelected() {
        removeCallbacks(startSlide)
        if (slide.isRunning) startSlide.run() else postOnAnimation(startSlide)
    }

    /** The indicator is a lens while it is held or on its way, and lies flat when it arrives. */
    private fun updateLift() {
        val tab = tabs.getOrNull(selected) ?: return
        val away = abs(tab.center - position.value)
        val target = if (dragging || away > tab.root.width * 0.3f) 1f else 0f
        if (rise.spring.finalPosition != target || (!rise.isRunning && lift.value != target)) {
            rise.animateToFinalPosition(target)
        }
    }

    private fun update() {
        val cell = tabs.getOrNull(selected)?.root?.width?.toFloat() ?: return
        if (cell == 0f || height == 0) return
        val raised = lift.value.coerceIn(0f, 1.2f)
        // Speed pulls the indicator long and thin.
        val stretch = (abs(speed) / (cell * 26)).coerceAtMost(0.32f)
        val halfWidth = cell / 2 * (1 + stretch) + bleed + 5 * density * raised
        val halfHeight = (height / 2f - inset) * (1 - stretch * 0.22f) + 9 * density * raised
        val x = position.value
        lens.set(x - halfWidth, height / 2f - halfHeight, x + halfWidth, height / 2f + halfHeight)

        tabs.forEach { tab ->
            val near = (1 - abs(tab.center - x) / cell).coerceIn(0f, 1f)
            tab.filled.alpha = near
            tab.outline.alpha = 1 - near
            tab.label.setTextColor(ColorUtils.blendARGB(idleColor, activeColor, near))
        }
        invalidate()
    }

    /** Stays compact on wide screens instead of spreading the icons across them. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = (MAX_WIDTH_DP * density).toInt()
        val spec = if (MeasureSpec.getSize(widthMeasureSpec) > maxWidth) {
            MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY)
        } else widthMeasureSpec
        super.onMeasure(spec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        if (slide.isRunning || following || dragging) return
        position.value = tabs.getOrNull(selected)?.center ?: return
        update()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val source = backdrop
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glass != null && source != null && canvas.isHardwareAccelerated) {
            glass.resize(width, height)
            glass.draw(
                canvas,
                source.content as RenderNode,
                source.x - left,
                source.y - top,
                lens,
                lift.value
            ) {
                drawPill(it)
                super.dispatchDraw(it)
            }
        } else {
            paint.color = MaterialColors.getColor(this, R.attr.colorSurfaceContainerHigh)
            canvas.drawRoundRect(bounds, height / 2f, height / 2f, paint)
            drawPill(canvas)
            super.dispatchDraw(canvas)
        }
    }

    /** The flat indicator. It fades out as the lens takes over, and never leaves the bar. */
    private fun drawPill(canvas: Canvas) {
        pill.set(lens)
        if (!pill.intersect(inset / 2, inset / 2, width - inset / 2, height - inset / 2)) return
        val fade = 1 - 0.55f * lift.value.coerceIn(0f, 1f)
        paint.color = pillColor
        paint.alpha = (paint.alpha * fade).toInt()
        val radius = pill.height() / 2
        canvas.drawRoundRect(pill, radius, radius, paint)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(startDrag)
        slide.cancel()
        rise.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val MAX_WIDTH_DP = 440
        const val HOLD_DELAY = 160L
        const val SLIDE_STIFFNESS = 700f
        const val DRAG_STIFFNESS = 1800f
    }

    private object TabDelegate : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.TabWidget"
            info.isSelected = host.isSelected
        }
    }
}
