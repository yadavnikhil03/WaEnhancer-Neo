package com.wmods.wppenhacer.ui.widget

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.min

/**
 * Draws a bar made of glass: the content behind it is blurred, bends at the edges and gets a lit
 * rim. A lens can move over the bar. Android 12 has the blur only, the rest needs Android 13.
 */
@RequiresApi(Build.VERSION_CODES.S)
class LiquidGlass(
    private val density: Float,
    private val colors: Colors,
    private val blur: Float = 9f
) {

    class Colors(val background: Int, val tint: Int, val rim: Float, val shade: Float)

    private val glass = RenderNode("glass")
    private val layer = RenderNode("glassLayer")
    private val bends = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private val shape = Path()
    private val spread = (28 * density).toInt()
    private val overflow = (18 * density).toInt()
    private var width = 0
    private var height = 0
    private var radius = 0f
    private var edge: RuntimeShader? = null
    private var lens: RuntimeShader? = null

    fun resize(width: Int, height: Int, radius: Float = height / 2f) {
        if (width == this.width && height == this.height && radius == this.radius) return
        this.width = width
        this.height = height
        this.radius = radius
        shape.rewind()
        shape.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW)
        glass.setPosition(-spread, -spread, width + spread, height + spread)
        layer.setPosition(-overflow, -overflow, width + overflow, height + overflow)
        glass.setRenderEffect(glassEffect(radius))
    }

    private fun glassEffect(radius: Float): RenderEffect {
        val vivid = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) })
        val blurRadius = blur * density
        val blur = RenderEffect.createColorFilterEffect(
            vivid,
            RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP)
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return blur
        // Compiled once, as the size changes with every frame while the bar shrinks.
        val shader = edge ?: RuntimeShader(SHAPE + GLASS).also { edge = it }
        shader.apply {
            setFloatUniform("origin", spread.toFloat(), spread.toFloat())
            setFloatUniform("size", width.toFloat(), height.toFloat())
            setFloatUniform("radius", radius)
            setFloatUniform("bezel", 18 * density)
            setFloatUniform("bend", 26 * density)
            setFloatUniform("density", density)
            setFloatUniform(
                "tint",
                Color.red(colors.tint) / 255f,
                Color.green(colors.tint) / 255f,
                Color.blue(colors.tint) / 255f,
                Color.alpha(colors.tint) / 255f
            )
            setFloatUniform("rim", colors.rim)
            setFloatUniform("shade", colors.shade)
        }
        return RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(shader, "content"),
            blur
        )
    }

    /**
     * Draws the glass over [backdrop], which is at ([dx], [dy]) from the bar, then [content] and
     * the lens. With [lift] 0 there is no lens, with 1 it is fully raised.
     */
    fun draw(
        canvas: Canvas,
        backdrop: RenderNode,
        dx: Float,
        dy: Float,
        lensBounds: RectF,
        lift: Float,
        content: (Canvas) -> Unit
    ) {
        val behind = glass.beginRecording()
        behind.drawColor(colors.background)
        behind.translate(spread + dx, spread + dy)
        if (backdrop.hasDisplayList()) behind.drawRenderNode(backdrop)
        glass.endRecording()

        val top = layer.beginRecording()
        top.translate(overflow.toFloat(), overflow.toFloat())
        if (bends) {
            top.drawRenderNode(glass)
        } else {
            top.save()
            top.clipPath(shape)
            top.drawRenderNode(glass)
            top.drawColor(colors.tint)
            top.restore()
        }
        content(top)
        layer.endRecording()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            layer.setRenderEffect(if (lift > 0.01f) lensEffect(lensBounds, lift) else null)
        }
        canvas.drawRenderNode(layer)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun lensEffect(bounds: RectF, lift: Float): RenderEffect {
        val shader = lens ?: RuntimeShader(SHAPE + LENS).also { lens = it }
        shader.setFloatUniform("center", bounds.centerX() + overflow, bounds.centerY() + overflow)
        shader.setFloatUniform("extent", bounds.width() / 2, bounds.height() / 2)
        shader.setFloatUniform("radius", min(bounds.width(), bounds.height()) / 2)
        shader.setFloatUniform("bezel", 14 * density)
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("lift", lift.coerceIn(0f, 1f))
        shader.setFloatUniform("rim", colors.rim)
        shader.setFloatUniform("shade", colors.shade)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        /** Distance to a rounded box, the direction to its edge and how far a bevel bends light. */
        const val SHAPE = """
            uniform shader content;

            float edgeDistance(float2 p, float2 extent, float radius) {
                float2 q = abs(p) - extent + radius;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
            }

            float2 edgeNormal(float2 p, float2 extent, float radius) {
                float2 g = float2(
                    edgeDistance(p + float2(1.0, 0.0), extent, radius)
                        - edgeDistance(p - float2(1.0, 0.0), extent, radius),
                    edgeDistance(p + float2(0.0, 1.0), extent, radius)
                        - edgeDistance(p - float2(0.0, 1.0), extent, radius));
                return g / max(length(g), 0.0001);
            }

            float bevel(float d, float bezel) {
                float t = clamp(1.0 + d / bezel, 0.0, 1.0);
                return 1.0 - sqrt(max(0.0, 1.0 - t * t));
            }

            // The light comes from the top left and leaves through the opposite side.
            float glint(float2 normal) {
                float facing = abs(dot(normal, float2(-0.5, -0.866)));
                return 0.22 + 0.78 * facing * facing * facing;
            }
        """

        const val GLASS = """
            uniform float2 origin;
            uniform float2 size;
            uniform float radius;
            uniform float bezel;
            uniform float bend;
            uniform float density;
            uniform float4 tint;
            uniform float rim;
            uniform float shade;

            half4 main(float2 xy) {
                float2 extent = size * 0.5;
                float2 p = xy - origin - extent;
                float d = edgeDistance(p, extent, radius);
                if (d > 1.0) return half4(0.0);
                float2 n = edgeNormal(p, extent, radius);
                float k = bevel(d, bezel);
                float2 offset = -n * k * bend;
                float3 c = float3(
                    content.eval(xy + offset * 1.05).r,
                    content.eval(xy + offset).g,
                    content.eval(xy + offset * 0.95).b);
                c = mix(c, tint.rgb, tint.a);
                float line = smoothstep(-1.5 * density, -0.3 * density, d);
                c -= shade * line;
                c += rim * (line * glint(n) + 0.10 * k * glint(n));
                float a = clamp(0.5 - d, 0.0, 1.0);
                return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
            }
        """

        const val LENS = """
            uniform float2 center;
            uniform float2 extent;
            uniform float radius;
            uniform float bezel;
            uniform float density;
            uniform float lift;
            uniform float rim;
            uniform float shade;

            half4 main(float2 xy) {
                half4 plain = content.eval(xy);
                float2 p = xy - center;
                float d = edgeDistance(p, extent, radius);
                if (d > 1.0) return plain;
                float2 n = edgeNormal(p, extent, radius);
                float k = bevel(d, bezel);
                // Magnifies the middle and meets the bar at the edge, so nothing is cut or doubled.
                float inside = smoothstep(0.0, 1.0, clamp(-d / radius, 0.0, 1.0));
                float4 c = float4(content.eval(center + p * (1.0 - 0.15 * lift * inside)));
                float line = smoothstep(-1.7 * density, -0.3 * density, d);
                float dark = clamp(shade * line * lift, 0.0, 1.0);
                c = float4(c.rgb * (1.0 - dark), c.a * (1.0 - dark) + dark);
                float light = clamp(rim * lift * (1.5 * line + 0.35 * k) * glint(n), 0.0, 1.0);
                c = c * (1.0 - light) + light;
                c.rgb = min(c.rgb, float3(c.a));
                return mix(plain, half4(c), half(clamp(0.5 - d, 0.0, 1.0)));
            }
        """
    }
}
