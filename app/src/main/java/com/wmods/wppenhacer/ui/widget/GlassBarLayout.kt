package com.wmods.wppenhacer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import java.lang.reflect.Method
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns the navigation bar of another app into a floating glass capsule. The bar inside keeps its
 * items, badges and clicks. The indicator flows to the selected item and can be dragged as a lens.
 * Scrolling down shrinks the capsule to its icons, scrolling up brings the labels back.
 *
 * It has to lie above its siblings in [root], which show through the glass.
 */
@SuppressLint("ViewConstructor")
@RequiresApi(Build.VERSION_CODES.S)
class GlassBarLayout(
    context: Context,
    private val root: ViewGroup,
    private val bar: ViewGroup,
    barColor: Int,
    private val radius: Float
) : FrameLayout(context), ViewTreeObserver.OnPreDrawListener,
    ViewTreeObserver.OnScrollChangedListener {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val inset = 4 * density
    private val light = ColorUtils.calculateLuminance(barColor) > 0.5
    private val solidColor = ColorUtils.setAlphaComponent(barColor, 255)

    // A little lighter than the page, or dark glass could not be told apart from it.
    private val glassColor = if (light) solidColor else ColorUtils.blendARGB(solidColor, Color.WHITE, 0.13f)
    private val glass = LiquidGlass(
        density,
        LiquidGlass.Colors(
            background = solidColor,
            tint = ColorUtils.setAlphaComponent(glassColor, if (light) 140 else 145),
            rim = if (light) 0.12f else 0.5f,
            shade = if (light) 0.16f else 0f
        ),
        blur = 7f
    )
    private val pillColor = if (light) 0x1C000000 else 0x30FFFFFF
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backdrop = RenderNode("barBackdrop")
    private val capsule = RectF()
    private val lens = RectF()
    private val pill = RectF()
    private val place = IntArray(2)
    private val rootPlace = IntArray(2)
    private var offsetX = 0f
    private var offsetY = 0f
    private var failed = false
    private var shown = true

    private var target: View? = null
    private var targetCenter = 0f
    private var held = false
    private var dragging = false
    private var hovered: View? = null
    private var downX = 0f
    private var downY = 0f
    private var tapped: View? = null
    private var scroller: View? = null
    private var scrollOffset = 0
    private var travelled = 0
    private var lastSearch = 0L
    private var speed = 0f

    private val position = FloatValueHolder()
    private val lift = FloatValueHolder()
    private val slide = SpringAnimation(position).apply {
        spring = SpringForce().setStiffness(SLIDE_STIFFNESS).setDampingRatio(0.82f)
        minimumVisibleChange = 0.5f
        addUpdateListener { _, _, velocity ->
            speed = velocity
            updateLift()
            updateLens()
        }
        addEndListener { _, _, _, _ ->
            speed = 0f
            updateLift()
            updateLens()
        }
    }
    private val rise = SpringAnimation(lift).apply {
        spring = SpringForce(0f).setStiffness(900f).setDampingRatio(0.78f)
        minimumVisibleChange = 0.004f
        addUpdateListener { _, _, _ -> updateLens() }
    }
    /** 0 is the whole bar, 1 the small one. */
    private val shrink = FloatValueHolder()
    private val resize = SpringAnimation(shrink).apply {
        spring = SpringForce(0f).setStiffness(700f).setDampingRatio(0.85f)
        minimumVisibleChange = 0.002f
        addUpdateListener { _, _, _ -> updateCapsule() }
        addEndListener { _, _, _, _ -> updateCapsule() }
    }
    private val hold = Runnable {
        held = true
        updateLift()
    }

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
        setPadding(inset.toInt(), 0, inset.toInt(), 0)
        elevation = 8 * density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (!shown) return
                outline.setRoundRect(
                    capsule.left.toInt(), capsule.top.toInt(),
                    capsule.right.toInt(), capsule.bottom.toInt(), corner()
                )
            }
        }
        // Material draws its own indicator and ripple behind the icon only.
        callBar("setItemActiveIndicatorColor")
        callBar("setItemRippleColor")
    }

    private fun callBar(setter: String) {
        runCatching {
            bar.javaClass.getMethod(setter, ColorStateList::class.java)
                .invoke(bar, ColorStateList.valueOf(Color.TRANSPARENT))
        }
    }

    private fun corner() = min(radius, capsule.height() / 2f)

    /** How close the items are to each other. They keep room for a finger. */
    private fun squeeze(): Float {
        val cell = target?.width ?: return 1f
        val smallest = (MIN_CELL_DP * density / cell).coerceIn(SMALL_WIDTH, 1f)
        return 1 + (smallest - 1) * shrink.value
    }

    /** From a place in the whole bar to where it is on screen now, and back. */
    private fun squeezed(x: Float) = width / 2f + (x - width / 2f) * squeeze()

    private fun unsqueezed(x: Float) = width / 2f + (x - width / 2f) / squeeze()

    private fun updateCapsule() {
        val halfWidth = (width / 2f - inset) * squeeze() + inset
        val tall = height * (1 + (SMALL_HEIGHT - 1) * shrink.value)
        capsule.set(width / 2f - halfWidth, height - tall, width / 2f + halfWidth, height.toFloat())
        invalidateOutline()
        updateLens()
        invalidate()
    }

    private fun setSmall(small: Boolean) {
        travelled = 0
        val goal = if (small) 1f else 0f
        if (resize.spring.finalPosition == goal) return
        resize.animateToFinalPosition(goal)
    }

    override fun onScrollChanged() {
        if (!shown || dragging) return
        val view = scroller?.takeIf(::isOnScreen) ?: findScroller() ?: return
        val offset = offsetOf(view)
        if (view !== scroller) {
            scroller = view
            scrollOffset = offset
            travelled = 0
            return
        }
        val delta = offset - scrollOffset
        scrollOffset = offset
        if (delta == 0) return
        // Changing the direction starts over, so a trembling finger does nothing.
        travelled = if (travelled > 0 == delta > 0) travelled + delta else delta
        when {
            !view.canScrollVertically(-1) -> setSmall(false)
            travelled > SCROLL_DP * density -> setSmall(true)
            travelled < -SCROLL_DP * density -> setSmall(false)
        }
    }

    private fun offsetOf(view: View) =
        runCatching { scrollOffsetOf?.invoke(view) as? Int }.getOrNull() ?: view.scrollY

    private fun isOnScreen(view: View): Boolean {
        if (!view.isShown || !view.isAttachedToWindow) return false
        view.getLocationInWindow(place)
        return abs(place[0]) < view.width / 2
    }

    /** The list of the open page. The other pages wait beside the screen. */
    private fun findScroller(): View? {
        val now = SystemClock.uptimeMillis()
        if (now - lastSearch < SEARCH_INTERVAL) return null
        lastSearch = now
        fun search(view: View): View? {
            if (!view.isVisible || view === this) return null
            val scrolls = view.canScrollVertically(1) || view.canScrollVertically(-1)
            if (scrolls && view.height > root.height * 0.4f && isOnScreen(view)) return view
            return (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::search)
        }
        return search(root)
    }

    /** The items are the children of the menu, which is the only group in the bar with several. */
    private fun items(): List<View> =
        bar.children.filterIsInstance<ViewGroup>().firstOrNull { it.childCount > 1 }
            ?.children?.filter { it.isVisible && it.width > 0 }?.toList().orEmpty()

    private fun center(item: View): Float {
        var x = item.width / 2f
        var current: View = item
        while (current !== this) {
            x += current.left
            current = current.parent as? View ?: break
        }
        return x
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(this)
        viewTreeObserver.addOnScrollChangedListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(this)
        viewTreeObserver.removeOnScrollChangedListener(this)
        scroller = null
        resize.cancel()
        removeCallbacks(hold)
        removeCallbacks(startSlide)
        slide.cancel()
        rise.cancel()
        super.onDetachedFromWindow()
    }

    override fun onPreDraw(): Boolean {
        val visible = bar.isShown && bar.height > 0
        if (visible != shown) {
            shown = visible
            setSmall(false)
            invalidateOutline()
            invalidate()
        }
        if (!visible) return true
        getLocationInWindow(place)
        root.getLocationInWindow(rootPlace)
        val x = (rootPlace[0] - place[0]).toFloat()
        val y = (rootPlace[1] - place[1]).toFloat()
        if (x != offsetX || y != offsetY) {
            offsetX = x
            offsetY = y
            invalidate()
        }
        val items = items()
        items.forEach(::arrange)
        followSelection(items)
        return true
    }

    /** Brings icon and label together, as the bar is lower than the app made it. */
    private fun arrange(item: View) {
        val group = item as? ViewGroup ?: return
        val small = shrink.value
        val middleX = center(item)
        val shift = squeezed(middleX) - middleX
        if (abs(item.translationX - shift) > 0.1f) item.translationX = shift
        val icon = findParent(group) { it is ImageView && it.isVisible } ?: return
        val labels = findParent(group) { it is TextView }
        val label = labels?.takeIf { it.isVisible }?.children
            ?.firstOrNull { it is TextView && it.isVisible && it.height > 0 && !it.text.isNullOrEmpty() }
        val whole = height * if (label == null) 0.5f else 0.37f
        val iconCenter = whole + (height * (1 - SMALL_HEIGHT / 2) - whole) * small
        moveTo(icon, iconCenter - (topOf(icon) + icon.height / 2f))
        if (labels == null || label == null) return
        val middle = label.top + label.height / 2f
        if (labels.scaleX != LABEL_SCALE || labels.pivotY != middle) {
            labels.pivotX = labels.width / 2f
            labels.pivotY = middle
            labels.scaleX = LABEL_SCALE
            labels.scaleY = LABEL_SCALE
        }
        moveTo(labels, height * 0.75f - (topOf(labels) + middle))
        val alpha = (1 - small * 1.7f).coerceIn(0f, 1f)
        if (labels.alpha != alpha) labels.alpha = alpha
    }

    private fun findParent(group: ViewGroup, matches: (View) -> Boolean): ViewGroup? {
        if (group.children.any(matches)) return group
        return group.children.filterIsInstance<ViewGroup>().firstNotNullOfOrNull { findParent(it, matches) }
    }

    private fun topOf(view: View): Int {
        var y = 0
        var current = view
        while (current !== this) {
            y += current.top
            current = current.parent as? View ?: break
        }
        return y
    }

    private fun moveTo(view: View, y: Float) {
        if (abs(view.translationY - y) > 0.1f) view.translationY = y
    }

    private fun followSelection(items: List<View>) {
        val item = items.firstOrNull { it.isSelected }
        if (item == null) {
            if (target != null) invalidate()
            target = null
            return
        }
        val center = center(item)
        if (item === target && center == targetCenter) return
        val moved = target != null && item !== target
        target = item
        targetCenter = center
        if (dragging) return
        if (moved) {
            setSmall(false)
            slideToTarget()
        } else {
            slide.cancel()
            speed = 0f
            position.value = center
            updateLens()
        }
    }

    private val startSlide = Runnable {
        slide.spring.stiffness = SLIDE_STIFFNESS
        slide.animateToFinalPosition(targetCenter)
        updateLift()
    }

    /** Waits for the frame in which the app builds its page, or the way would be skipped over. */
    private fun slideToTarget() {
        removeCallbacks(startSlide)
        if (slide.isRunning) startSlide.run() else postOnAnimation(startSlide)
    }

    /** The indicator is a lens while it is held or on its way, and lies flat when it arrives. */
    private fun updateLift() {
        val item = target ?: return
        val away = abs(targetCenter - position.value)
        val goal = if (held || dragging || away > item.width * 0.3f) 1f else 0f
        if (rise.spring.finalPosition != goal || (!rise.isRunning && lift.value != goal)) {
            rise.animateToFinalPosition(goal)
        }
    }

    private fun updateLens() {
        val cell = (target?.width ?: return) * squeeze()
        val raised = lift.value.coerceIn(0f, 1.2f)
        // Speed pulls the indicator long and thin.
        val stretch = (abs(speed) / (cell * 26)).coerceAtMost(0.32f)
        val halfWidth = cell / 2 * (1 + stretch) + 5 * density * raised
        val halfHeight = (capsule.height() / 2f - inset) * (1 - stretch * 0.22f) + 9 * density * raised
        val x = squeezed(position.value)
        val y = capsule.centerY()
        lens.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
        invalidate()
    }

    /** The bar gets all the height it wants, or it leaves out its labels, and is centered. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val inner = MeasureSpec.makeMeasureSpec(width - paddingLeft - paddingRight, MeasureSpec.EXACTLY)
        // Some versions of the bar collapse when there is no limit.
        val any = MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels, MeasureSpec.AT_MOST)
        children.filter { it.visibility != GONE }.forEach { it.measure(inner, any) }
        setMeasuredDimension(width, if (bar.isShownIn(this)) (HEIGHT_DP * density).toInt() else 0)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (child in children) {
            if (child.visibility == GONE) continue
            val y = (bottom - top - child.measuredHeight) / 2
            child.layout(paddingLeft, y, paddingLeft + child.measuredWidth, y + child.measuredHeight)
        }
    }

    private fun View.isShownIn(ancestor: View): Boolean {
        var current: View? = this
        while (current != null && current !== ancestor) {
            if (current.visibility == GONE) return false
            current = current.parent as? View
        }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateCapsule()
    }

    // Taps belong to the bar. Once the finger moves sideways, the indicator follows it instead.

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Beside the small bar the finger belongs to the list.
                if (!capsule.contains(event.x, event.y)) return false
                tapped = if (shrink.value > 0.01f) itemAt(event.x) else null
                downX = event.x
                downY = event.y
                postDelayed(hold, HOLD_DELAY)
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!dragging && dx > touchSlop && dx > abs(event.y - downY)) beginDrag(event)
                if (dragging) {
                    dragTo(event.x)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                held = false
                if (dragging) {
                    endDrag(event.x.takeIf { event.actionMasked == MotionEvent.ACTION_UP })
                    return true
                }
                updateLift()
            }
        }
        return toBar(event) || dragging
    }

    /** The items overlap while the bar is small, so a tap is moved to the middle of its item. */
    private fun toBar(event: MotionEvent): Boolean {
        val item = tapped ?: return super.dispatchTouchEvent(event)
        val moved = MotionEvent.obtain(event)
        moved.setLocation(squeezed(center(item)), height / 2f)
        return super.dispatchTouchEvent(moved).also { moved.recycle() }
    }

    private fun beginDrag(event: MotionEvent) {
        if (target == null) return
        dragging = true
        hovered = target
        removeCallbacks(hold)
        parent.requestDisallowInterceptTouchEvent(true)
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        toBar(cancel)
        cancel.recycle()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        animate().scaleX(1.025f).scaleY(1.025f).setDuration(170).start()
        slide.spring.stiffness = DRAG_STIFFNESS
        updateLift()
    }

    private fun itemAt(x: Float) = items().minByOrNull { abs(squeezed(center(it)) - x) }

    private fun dragTo(x: Float) {
        val centers = items().map(::center)
        if (centers.isEmpty()) return
        slide.animateToFinalPosition(unsqueezed(x).coerceIn(centers.min(), centers.max()))
        val item = itemAt(x)
        if (item !== hovered) {
            hovered = item
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun endDrag(x: Float?) {
        dragging = false
        hovered = null
        animate().scaleX(1f).scaleY(1f).setDuration(210).start()
        val item = x?.let(::itemAt)
        if (item != null && !item.isSelected) item.performClick()
        slideToTarget()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!shown || width == 0 || height == 0) {
            super.dispatchDraw(canvas)
            return
        }
        if (!failed && canvas.isHardwareAccelerated) {
            // A view of the other app that cannot be drawn twice must not take the app down.
            failed = runCatching { recordBackdrop() }.isFailure
        }
        if (failed || !canvas.isHardwareAccelerated) {
            paint.color = ColorUtils.setAlphaComponent(glassColor, 236)
            canvas.drawRoundRect(capsule, corner(), corner(), paint)
            drawPill(canvas)
            super.dispatchDraw(canvas)
            return
        }
        val x = capsule.left
        val y = capsule.top
        glass.resize(capsule.width().roundToInt(), capsule.height().roundToInt(), corner())
        val saved = canvas.save()
        canvas.translate(x, y)
        lens.offset(-x, -y)
        glass.draw(canvas, backdrop, offsetX - x, offsetY - y, lens, lift.value) {
            lens.offset(x, y)
            it.translate(-x, -y)
            drawPill(it)
            super.dispatchDraw(it)
            lens.offset(-x, -y)
        }
        lens.offset(x, y)
        canvas.restoreToCount(saved)
    }

    private fun recordBackdrop() {
        backdrop.setPosition(0, 0, root.width, root.height)
        val canvas = backdrop.beginRecording()
        try {
            for (child in root.children) {
                if (child === this) break
                if (!child.isVisible || child.width == 0 || child.height == 0) continue
                val saved = canvas.save()
                canvas.translate(child.x, child.y)
                child.draw(canvas)
                canvas.restoreToCount(saved)
            }
        } finally {
            backdrop.endRecording()
        }
    }

    /** The flat indicator. It fades as the lens takes over, and never leaves the bar. */
    private fun drawPill(canvas: Canvas) {
        if (target == null) return
        pill.set(lens)
        val inside = pill.intersect(
            capsule.left + inset, capsule.top + inset, capsule.right - inset, capsule.bottom - inset
        )
        if (!inside) return
        paint.color = pillColor
        paint.alpha = (paint.alpha * (1 - 0.55f * lift.value.coerceIn(0f, 1f))).toInt()
        val round = min((corner() - inset).coerceAtLeast(6 * density), pill.height() / 2)
        canvas.drawRoundRect(pill, round, round, paint)
    }

    private companion object {
        const val HEIGHT_DP = 62

        /** Size of the small bar compared to the whole one. */
        const val SMALL_HEIGHT = 0.79f
        const val SMALL_WIDTH = 0.74f
        const val MIN_CELL_DP = 48

        const val SCROLL_DP = 20
        const val SEARCH_INTERVAL = 250L

        /** Lists report their own position, which is not the scroll position of the view. */
        val scrollOffsetOf: Method? = runCatching {
            View::class.java.getDeclaredMethod("computeVerticalScrollOffset")
                .apply { isAccessible = true }
        }.getOrNull()

        const val HOLD_DELAY = 130L
        const val SLIDE_STIFFNESS = 700f
        const val DRAG_STIFFNESS = 1800f
        const val LABEL_SCALE = 0.88f
    }
}
