package com.wmods.wppenhacer.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.RequiresApi

/** Keeps its drawing in a render node, so that a glass view above it can show the same content. */
class BackdropLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val recorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Recorder() else null

    /** What is on screen now. The system keeps it up to date while the content scrolls. */
    val content: Any? get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) recorder?.node else null

    override fun dispatchDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && recorder != null && canvas.isHardwareAccelerated) {
            recorder.record(width, height) { super.dispatchDraw(it) }
            canvas.drawRenderNode(recorder.node)
        } else {
            super.dispatchDraw(canvas)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Recorder {
        val node = RenderNode("backdrop")

        inline fun record(width: Int, height: Int, draw: (Canvas) -> Unit) {
            node.setPosition(0, 0, width, height)
            val canvas = node.beginRecording(width, height)
            try {
                draw(canvas)
            } finally {
                node.endRecording()
            }
        }
    }
}
