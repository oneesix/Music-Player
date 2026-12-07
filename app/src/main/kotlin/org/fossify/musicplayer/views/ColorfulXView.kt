package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import org.fossify.musicplayer.helpers.CxSettings
import org.fossify.musicplayer.helpers.cxClose
import org.fossify.musicplayer.helpers.cxFromLab
import org.fossify.musicplayer.helpers.cxLab
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/**
 * ColorfulX background: up to 8 color points glide around and are blended in LAB space
 * (inverse distance weights, power 4). The animation only runs between [start] and [stop].
 * Android 13+ draws it with an AGSL shader. Older versions use a simpler gradient look.
 */
class ColorfulXView(context: Context) : View(context) {

    private class Speck {
        var px = 0f
        var py = 0f
        var tx = 0f
        var ty = 0f
        var from = floatArrayOf(50f, 0f, 0f)
        var to = floatArrayOf(50f, 0f, 0f)
        var k = 1f
        var active = false
    }

    private val random = Random()
    private val specks = Array(8) {
        Speck().apply {
            px = random.nextFloat()
            py = random.nextFloat()
            tx = random.nextFloat()
            ty = random.nextFloat()
        }
    }

    private var settings = CxSettings(1f, 0.01f, 1f, 3.5f, 1f, 60, true, false)
    private var colors: List<Int> = emptyList()
    private var running = false
    private var lastNs = 0L
    private var acc = 0f

    /** When above 0, the current palette change takes exactly 1 / this many seconds (set by [setPalette]). */
    private var rateOverride = 0f

    /** How many seconds the last [setPalette] fades the background for (0 = no fade). */
    var lastChangeSeconds = 0f
        private set
    private var agsl: Any? = null

    /** Called on every redraw request. Used when the view is drawn as a background by [ColorfulXDrawable]. */
    var frameListener: (() -> Unit)? = null

    /** True once the view has colors to show. */
    val hasColors: Boolean get() = colors.isNotEmpty()

    override fun invalidate() {
        super.invalidate()
        frameListener?.invoke()
    }

    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) {
                return
            }
            val dt = if (lastNs == 0L) 0f else ((frameTimeNanos - lastNs) / 1e9f).coerceAtMost(0.1f)
            lastNs = frameTimeNanos

            val limit = settings.frameLimit
            if (limit > 0) {
                acc += dt
                if (acc < 1f / limit - 0.001f) {
                    Choreographer.getInstance().postFrameCallback(this)
                    return
                }
                step(acc)
                acc = 0f
            } else {
                step(dt)
            }

            invalidate()
            if (!settings.freeze) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun configure(newSettings: CxSettings) {
        val repeatChanged = newSettings.repeat != settings.repeat
        settings = newSettings
        if (repeatChanged && colors.isNotEmpty()) {
            setPalette(colors)
        }
        if (running) {
            start()
        } else {
            invalidate()
        }
    }

    /**
     * Fades to [newColors]. With [durationSeconds] above 0 this one change takes exactly that long
     * (Automix uses it to end together with the cover art); otherwise the user's own transition
     * setting decides, as always.
     */
    fun setPalette(newColors: List<Int>, durationSeconds: Float = 0f) {
        rateOverride = if (durationSeconds > 0f && !settings.freeze) 1f / durationSeconds else 0f
        val hadColors = colors.isNotEmpty()
        colors = newColors
        lastChangeSeconds = 0f
        if (newColors.isEmpty()) {
            specks.forEach { it.active = false }
            invalidate()
            return
        }
        val used = if (settings.repeat) List(8) { newColors[it % newColors.size] } else newColors.take(8)
        val animate = hadColors && (settings.transition > 0f || rateOverride > 0f) && !settings.freeze
        lastChangeSeconds = when {
            !animate -> 0f
            rateOverride > 0f -> 1f / rateOverride
            else -> 1f / (settings.transition * 0.35f)
        }
        specks.forEachIndexed { i, sp ->
            if (i < used.size) {
                val target = cxLab(used[i])
                if (sp.active && animate) {
                    sp.from = lerp(sp.from, sp.to, sp.k)
                    sp.k = 0f
                } else {
                    sp.from = target
                    sp.k = 1f
                }
                sp.to = target
                sp.active = true
            } else {
                sp.active = false
            }
        }
        invalidate()
    }

    /** Starts the animation. Call it when the screen is shown. */
    fun start() {
        running = true
        lastNs = 0L
        acc = 0f
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        if (settings.freeze) {
            invalidate()
        } else {
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    /** Stops the animation. Call it when the screen is hidden. */
    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun lerp(a: FloatArray, b: FloatArray, k: Float) =
        floatArrayOf(a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k)

    private fun step(dt: Float) {
        val move = if (settings.freeze) 0f else dt * settings.speed * 0.5f
        for (sp in specks) {
            if (!sp.active) {
                continue
            }
            val rate = if (rateOverride > 0f) rateOverride else settings.transition * 0.35f
            sp.k = if (rate > 0f && !settings.freeze) min(1f, sp.k + dt * rate) else 1f
            if (move > 0f) {
                val f = min(1f, move * 1.2f)
                sp.px += (sp.tx - sp.px) * f
                sp.py += (sp.ty - sp.py) * f
            }
            if (cxClose(sp.px, sp.tx) || cxClose(sp.py, sp.ty)) {
                sp.tx = random.nextFloat()
                sp.ty = random.nextFloat()
            }
        }
        if (rateOverride > 0f && specks.none { it.active && it.k < 1f }) {
            rateOverride = 0f
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) {
            return
        }
        val active = specks.filter { it.active }
        if (active.isEmpty()) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            drawShader(canvas, active)
        } else {
            drawFallback(canvas, active)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawShader(canvas: Canvas, active: List<Speck>) {
        val renderer = (agsl as? AgslRenderer) ?: AgslRenderer().also { agsl = it }
        val scale = settings.scale
        val small = scale < 0.999f && canvas.isHardwareAccelerated
        val w = if (small) max(8f, width * scale) else width.toFloat()
        val h = if (small) max(8f, height * scale) else height.toFloat()
        renderer.update(w, h, active, settings)

        if (small) {
            val node = renderer.node
            node.setPosition(0, 0, w.toInt(), h.toInt())
            val rc = node.beginRecording(w.toInt(), h.toInt())
            rc.drawRect(0f, 0f, w, h, renderer.paint)
            node.endRecording()
            node.setUseCompositingLayer(true, null)
            canvas.save()
            canvas.scale(width / w, height / h)
            canvas.drawRenderNode(node)
            canvas.restore()
        } else {
            canvas.drawRect(0f, 0f, w, h, renderer.paint)
        }
    }

    private fun drawFallback(canvas: Canvas, active: List<Speck>) {
        val w = width.toFloat()
        val h = height.toFloat()
        val now = active.map { cxFromLab(lerp(it.from, it.to, it.k)) }
        var r = 0
        var g = 0
        var b = 0
        now.forEach { r += android.graphics.Color.red(it); g += android.graphics.Color.green(it); b += android.graphics.Color.blue(it) }
        canvas.drawColor(android.graphics.Color.rgb(r / now.size, g / now.size, b / now.size))
        val radius = max(w, h) * 0.75f
        active.forEachIndexed { i, sp ->
            val color = now[i]
            fallbackPaint.shader = RadialGradient(
                sp.px * w, sp.py * h, radius,
                ColorUtils.setAlphaComponent(color, 230), ColorUtils.setAlphaComponent(color, 0),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fallbackPaint)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private class AgslRenderer {
        val shader = RuntimeShader(SOURCE)
        val paint = Paint().also { it.shader = shader }
        val node = RenderNode("colorfulx")
        private val pts = FloatArray(16)
        private val cols = FloatArray(24)

        fun update(w: Float, h: Float, active: List<Speck>, s: CxSettings) {
            active.forEachIndexed { i, sp ->
                pts[i * 2] = sp.px
                pts[i * 2 + 1] = sp.py
                val k = sp.k
                cols[i * 3] = sp.from[0] + (sp.to[0] - sp.from[0]) * k
                cols[i * 3 + 1] = sp.from[1] + (sp.to[1] - sp.from[1]) * k
                cols[i * 3 + 2] = sp.from[2] + (sp.to[2] - sp.from[2]) * k
            }
            shader.setFloatUniform("res", w, h)
            shader.setIntUniform("n", active.size)
            shader.setFloatUniform("bias", s.bias)
            shader.setFloatUniform("noise", s.noise)
            shader.setFloatUniform("pts", pts)
            shader.setFloatUniform("cols", cols)
        }

        companion object {
            const val SOURCE = """
uniform float2 res;
uniform int n;
uniform float bias;
uniform float noise;
uniform float2 pts[8];
uniform float3 cols[8];

float2 h23(float3 p) {
    p = fract(p * float3(443.897, 441.423, 0.0973));
    p += dot(p, p.yzx + 19.19);
    return fract((p.xx + p.yz) * p.zy);
}
float labInv(float t) {
    float c = t * t * t;
    return c > 0.008856 ? c : (t - 0.137931034) / 7.787;
}
float gam(float v) {
    return v > 0.0031308 ? 1.055 * pow(v, 0.41666667) - 0.055 : 12.92 * v;
}
float3 labToRgb(float3 l) {
    float y = (l.x + 16.0) / 116.0;
    float x = l.y / 500.0 + y;
    float z = y - l.z / 200.0;
    float3 q = float3(95.047 * labInv(x), 100.0 * labInv(y), 108.883 * labInv(z)) / 100.0;
    return float3(
        gam(q.x * 3.2406 + q.y * -1.5372 + q.z * -0.4986),
        gam(q.x * -0.9689 + q.y * 1.8758 + q.z * 0.0415),
        gam(q.x * 0.0557 + q.y * -0.2040 + q.z * 1.0570));
}
half4 main(float2 fc) {
    float2 nz = h23(float3(fc / float2(res.x, res.x), 0.0));
    float2 uv = (fc + float2(sin(nz.x * 6.2831853), sin(nz.y * 6.2831853)) * noise) / float2(res.x, res.x);
    float tot = 0.0;
    for (int i = 0; i < 8; i++) {
        if (i < n) {
            float2 q = uv - pts[i] * float2(1.0, res.y / res.x);
            tot += 1.0 / (bias + pow(length(q), 4.0));
        }
    }
    float3 col = float3(0.0);
    for (int i = 0; i < 8; i++) {
        if (i < n) {
            float2 q = uv - pts[i] * float2(1.0, res.y / res.x);
            col += cols[i] * ((1.0 / (bias + pow(length(q), 4.0))) / tot);
        }
    }
    return half4(half3(clamp(labToRgb(col), 0.0, 1.0)), 1.0);
}
"""
        }
    }
}

/**
 * Draws a [ColorfulXView] as the background of another view. The background then moves, scales and
 * is clipped together with that view, so it follows the player during the open and close animation.
 */
class ColorfulXDrawable(private val view: ColorfulXView, private val emptyColor: Int) : Drawable() {

    init {
        view.frameListener = { invalidateSelf() }
    }

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.width() > 0 && bounds.height() > 0) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(bounds.width(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(bounds.height(), View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, bounds.width(), bounds.height())
        }
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) {
            return
        }
        if (view.hasColors) {
            view.draw(canvas)
        } else {
            canvas.drawColor(emptyColor)
        }
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
