package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Choreographer
import android.view.View
import androidx.annotation.RequiresApi
import org.fossify.musicplayer.helpers.CxSettings
import org.fossify.musicplayer.helpers.cxLab
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ColorfulX background, ported from the original Swift library.
 *
 * Up to 8 color points glide around the screen. Every pixel is the blend of all points with
 * weights 1 / (bias + distance^power), mixed in LAB space (same as the original Metal shader).
 * Points move with the same springs as the original (angular frequency 1.5, damping 0.2) and
 * colors change with a critically damped spring (0.5, 1.0). Two motion styles exist, as in the
 * original: random targets, and a rounded rectangle path.
 *
 * Android 13+ draws with an AGSL shader. Older versions draw the same math on a small bitmap.
 * The animation only runs between [start] and [stop].
 */
class ColorfulXView(context: Context) : View(context) {

    /** Damped spring (Ryan Juckett's closed form, as used by the original SpringInterpolation). */
    private class Spring(val w: Double, val z: Double, start: Double = 0.0) {
        var pos = start
        var vel = 0.0
        var target = start

        fun jump(value: Double) {
            pos = value
            target = value
            vel = 0.0
        }

        fun update(dt: Double) {
            if (w < 1e-4 || dt <= 0.0) {
                return
            }
            val x0 = pos - target
            val v0 = vel
            val x: Double
            val v: Double
            if (z < 1.0 - 1e-4) {
                val a = z * w
                val wd = w * sqrt(1.0 - z * z)
                val e = exp(-a * dt)
                val c = cos(wd * dt)
                val s = sin(wd * dt)
                val b = (v0 + a * x0) / wd
                x = e * (x0 * c + b * s)
                v = e * (v0 * c - (a * b + wd * x0) * s)
            } else if (z <= 1.0 + 1e-4) {
                val e = exp(-w * dt)
                val k = v0 + w * x0
                x = e * (x0 + k * dt)
                v = e * (v0 - w * k * dt)
            } else {
                val q = w * sqrt(z * z - 1.0)
                val r1 = -z * w - q
                val r2 = -z * w + q
                val e1 = exp(r1 * dt)
                val e2 = exp(r2 * dt)
                val c2 = (v0 - r1 * x0) / (r2 - r1)
                val c1 = x0 - c2
                x = c1 * e1 + c2 * e2
                v = c1 * r1 * e1 + c2 * r2 * e2
            }
            pos = target + x
            vel = v
        }
    }

    private class Speck {
        var on = false
        var from = floatArrayOf(50f, 0f, 0f)
        var to = floatArrayOf(50f, 0f, 0f)
        val prog = Spring(0.5, 1.0, 1.0)
        val x = Spring(1.5, 0.2)
        val y = Spring(1.5, 0.2)

        /** The color on screen now, in LAB. */
        fun lab(): FloatArray {
            val k = prog.pos.toFloat().coerceIn(0f, 1f)
            return floatArrayOf(
                from[0] + (to[0] - from[0]) * k,
                from[1] + (to[1] - from[1]) * k,
                from[2] + (to[2] - from[2]) * k
            )
        }
    }

    /** One piece of the rounded rectangle path: a line or an arc. */
    private class Seg(val len: Double, val line: Boolean, val a: Double, val b: Double, val c: Double, val d: Double, val r: Double = 0.0) {
        fun at(t: Double, out: DoubleArray) {
            if (line) {
                out[0] = a + (c - a) * t
                out[1] = b + (d - b) * t
            } else {
                val angle = c + (d - c) * t
                out[0] = a + cos(angle) * r
                out[1] = b + sin(angle) * r
            }
        }
    }

    private val random = Random()
    private val specks = Array(8) {
        Speck().apply {
            val px = random.nextDouble()
            val py = random.nextDouble()
            x.jump(px)
            y.jump(py)
        }
    }

    private var settings = CxSettings(1f, 0.01f, 1f, 3.5f, 1f, 60, true, false)
    private var colors: List<Int> = emptyList()
    private var running = false
    private var lastNs = 0L
    private var acc = 0f

    /** When above 0, the current palette change takes exactly this many seconds (set by [setPalette]). */
    private var overrideSeconds = 0f

    /** How many seconds the last [setPalette] fades the background for (0 = no fade). */
    var lastChangeSeconds = 0f
        private set

    // Rounded rectangle motion
    private var path: List<Seg> = emptyList()
    private var pathTotal = 1.0
    private var pathDirty = true
    private var distDirty = true
    private var needsSnap = true
    private var dist: List<Int> = emptyList()
    private val progress = DoubleArray(8)
    private val tmp = DoubleArray(2)

    private var agsl: Any? = null
    private val soft = SoftRenderer()
    private val mesh = MeshBackground()

    /** Called on every redraw request. Used when the view is drawn as a background by [ColorfulXDrawable]. */
    var frameListener: (() -> Unit)? = null

    /** True once the view has colors to show. */
    val hasColors: Boolean get() = colors.isNotEmpty()

    override fun invalidate() {
        super.invalidate()
        frameListener?.invoke()
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) {
                return
            }
            val limit = settings.frameLimit
            // Like the original: one step is never longer than one frame at the frame limit (60 if none).
            val cap = if (limit > 0) 1.5f / limit else 1f / 60f
            val dt = if (lastNs == 0L) 0f else ((frameTimeNanos - lastNs) / 1e9f).coerceAtMost(cap)
            lastNs = frameTimeNanos

            var go = true
            var stepTime = dt
            if (limit > 0) {
                acc += dt
                if (acc < 1f / limit - 0.001f) {
                    go = false
                } else {
                    stepTime = acc
                    acc = 0f
                }
            }
            if (go && !settings.freeze) {
                if (settings.meshOn && mesh.ready) {
                    // Mesh mode: only the texture turns, so only the mesh clock moves.
                    if (settings.meshFlow > 0f || mesh.fading) {
                        mesh.advance(min(stepTime, cap), settings.meshFlow)
                        invalidate()
                    }
                } else {
                    // Nothing to draw when the speed is 0 and all color changes are finished.
                    val busy = settings.speed > 0f || specks.any { it.on && it.prog.pos < 1.0 }
                    if (busy) {
                        step(min(stepTime, cap))
                        invalidate()
                    }
                }
            }
            if (!settings.freeze) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun configure(newSettings: CxSettings) {
        val old = settings
        settings = newSettings
        if (old.repeat != newSettings.repeat && colors.isNotEmpty()) {
            setPalette(colors)
        }
        if (old.motion != newSettings.motion || old.inset != newSettings.inset || old.radius != newSettings.radius) {
            pathDirty = true
            distDirty = true
            needsSnap = true
        }
        syncRect()
        if (newSettings.meshOn) {
            if (old.meshPreset != newSettings.meshPreset) {
                mesh.rebuild(newSettings.meshPreset)
            } else {
                mesh.ensure(newSettings.meshPreset)
            }
        } else if (old.meshOn) {
            mesh.clear()
        }
        if (running) {
            start()
        } else {
            invalidate()
        }
    }

    /** Gives the Mesh background the cover of the current song. Null falls back to the color points. */
    fun setMeshCover(cover: Bitmap?) {
        mesh.setCover(cover, settings.meshPreset, settings.meshOn)
        if (settings.meshOn) {
            invalidate()
        }
    }

    /**
     * Fades to [newColors]. With [durationSeconds] above 0 this one change takes that long
     * (Automix uses it to end together with the cover art); otherwise the user's own
     * transition setting decides, as always.
     */
    fun setPalette(newColors: List<Int>, durationSeconds: Float = 0f) {
        overrideSeconds = if (durationSeconds > 0f && !settings.freeze) durationSeconds else 0f
        val hadColors = colors.isNotEmpty()
        colors = newColors
        lastChangeSeconds = 0f
        if (newColors.isEmpty()) {
            specks.forEach { it.on = false }
            invalidate()
            return
        }
        val used = if (settings.repeat) List(8) { newColors[it % newColors.size] } else newColors.take(8)
        val animate = hadColors && (settings.transition > 0f || overrideSeconds > 0f) && !settings.freeze
        lastChangeSeconds = when {
            !animate -> 0f
            overrideSeconds > 0f -> overrideSeconds
            else -> (FADE_SPRING_SECONDS / settings.transition).toFloat()
        }
        specks.forEachIndexed { i, sp ->
            if (i >= used.size) {
                sp.on = false
                return@forEachIndexed
            }
            val target = cxLab(used[i])
            // Same color as before: nothing to fade (the original skips it too).
            if (sp.on && sp.to.contentEquals(target)) {
                return@forEachIndexed
            }
            if (sp.on && animate) {
                sp.from = sp.lab()
                sp.prog.pos = 0.0
                sp.prog.vel = 0.0
                sp.prog.target = 1.0
            } else {
                sp.from = target
                sp.prog.jump(1.0)
            }
            sp.to = target
            sp.on = true
        }
        syncRect()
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

    // ---------------------------------------------------------------- animation

    private fun step(dt: Float) {
        val d = dt.toDouble()
        val s = settings

        // Color changes: a critically damped spring from 0 to 1. The transition setting is its speed.
        val ts = if (overrideSeconds > 0f) SETTLE_SPRING_SECONDS / overrideSeconds else s.transition.toDouble()
        for (sp in specks) {
            if (sp.on && sp.prog.pos < 1.0) {
                sp.prog.update(d * ts)
                if (abs(sp.prog.pos - 1.0) < 0.002) {
                    sp.prog.jump(1.0)
                }
            }
        }
        if (overrideSeconds > 0f && specks.none { it.on && it.prog.pos < 1.0 }) {
            overrideSeconds = 0f
        }

        if (s.motion == 1) {
            stepRect(d)
        } else {
            val move = d * s.speed * 0.5
            for (sp in specks) {
                if (move > 0.0) {
                    sp.x.update(move)
                    sp.y.update(move)
                }
                // Pick a new random target when close to the old one, in either direction.
                if (abs(sp.x.pos - sp.x.target) < 0.125 || abs(sp.y.pos - sp.y.target) < 0.125) {
                    sp.x.target = random.nextDouble()
                    sp.y.target = random.nextDouble()
                }
            }
        }
    }

    private fun stepRect(d: Double) {
        val s = settings
        syncRect()
        val delta = d * s.speed * s.move * (if (s.direction < 0) -1.0 else 1.0)
        if (abs(delta) > 1e-6) {
            for (i in dist) {
                progress[i] = wrap(progress[i] + delta)
            }
        }
        val response = d * s.speed * s.response
        for (i in specks.indices) {
            val sp = specks[i]
            sample(progress[i], tmp)
            if (abs(sp.x.target - tmp[0]) > 1e-6 || abs(sp.y.target - tmp[1]) > 1e-6) {
                sp.x.target = tmp[0]
                sp.y.target = tmp[1]
            }
            if (response > 0.0) {
                sp.x.update(response)
                sp.y.update(response)
            }
        }
    }

    private fun wrap(v: Double): Double {
        var r = v % 1.0
        if (r < 0.0) {
            r += 1.0
        }
        return r
    }

    /** Spreads the points evenly on the path when needed and puts them in place. */
    private fun syncRect() {
        if (settings.motion != 1) {
            return
        }
        ensurePath()
        val enabled = specks.indices.filter { specks[it].on }
        val desired = if (enabled.isEmpty()) specks.indices.toList() else enabled
        if (distDirty || desired != dist) {
            dist = desired
            val total = max(dist.size, 1)
            dist.forEachIndexed { offset, index -> progress[index] = offset.toDouble() / total }
            distDirty = false
            needsSnap = true
        }
        if (needsSnap) {
            for (i in specks.indices) {
                sample(progress[i], tmp)
                specks[i].x.jump(tmp[0])
                specks[i].y.jump(tmp[1])
            }
            needsSnap = false
        }
    }

    private fun ensurePath() {
        if (!pathDirty) {
            return
        }
        pathDirty = false
        val inset = settings.inset.toDouble().let { if (it >= 0.0) it.coerceIn(0.0, 1.0) else it }
        val left = inset
        val right = 1.0 - inset
        val top = inset
        val bottom = 1.0 - inset
        val width = max(right - left, 0.0)
        val height = max(bottom - top, 0.0)
        if (width <= 1e-6 || height <= 1e-6) {
            path = emptyList()
            pathTotal = 1.0
            return
        }
        val radius = min(max(settings.radius.toDouble().coerceIn(0.0, 0.5), 0.0), min(width, height) / 2)
        val segs = ArrayList<Seg>()
        fun line(x0: Double, y0: Double, x1: Double, y1: Double) {
            val len = hypot(x1 - x0, y1 - y0)
            if (len > 1e-6) segs.add(Seg(len, true, x0, y0, x1, y1))
        }
        fun arc(cx: Double, cy: Double, a0: Double, a1: Double) {
            val len = abs(a1 - a0) * radius
            if (len > 1e-6) segs.add(Seg(len, false, cx, cy, a0, a1, radius))
        }
        if (radius <= 1e-6) {
            line(left, top, right, top)
            line(right, top, right, bottom)
            line(right, bottom, left, bottom)
            line(left, bottom, left, top)
        } else {
            val p = PI
            line(left + radius, top, right - radius, top)
            arc(right - radius, top + radius, 1.5 * p, 2 * p)
            line(right, top + radius, right, bottom - radius)
            arc(right - radius, bottom - radius, 0.0, 0.5 * p)
            line(right - radius, bottom, left + radius, bottom)
            arc(left + radius, bottom - radius, 0.5 * p, p)
            line(left, bottom - radius, left, top + radius)
            arc(left + radius, top + radius, p, 1.5 * p)
        }
        path = segs
        pathTotal = max(segs.sumOf { it.len }, 1e-6)
    }

    private fun sample(progressValue: Double, out: DoubleArray) {
        ensurePath()
        if (path.isEmpty()) {
            out[0] = 0.5
            out[1] = 0.5
            return
        }
        var remaining = wrap(progressValue) * pathTotal
        for (seg in path) {
            if (remaining <= seg.len) {
                seg.at(remaining / seg.len, out)
                return
            }
            remaining -= seg.len
        }
        path.last().at(1.0, out)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) {
            return
        }
        if (settings.meshOn && mesh.ready) {
            mesh.draw(canvas, width, height)
            return
        }
        val active = specks.filter { it.on }
        if (active.isEmpty()) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            drawShader(canvas, active)
        } else {
            soft.draw(canvas, width, height, active.map { floatArrayOf(it.x.pos.toFloat(), it.y.pos.toFloat()) }, active.map { it.lab() }, settings)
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

    /** Android 12 and older: the same blend, calculated on a small bitmap and scaled up smoothly. */
    private class SoftRenderer {
        private var bitmap: Bitmap? = null
        private var pixels = IntArray(0)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dest = RectF()
        private val gammaTable = FloatArray(GAMMA_SIZE + 1) { gam(it / GAMMA_SIZE.toFloat()) }
        private val weights = FloatArray(8)

        fun draw(canvas: Canvas, width: Int, height: Int, pts: List<FloatArray>, labs: List<FloatArray>, s: CxSettings) {
            val gw = (width * s.scale).roundToInt().coerceIn(8, 64)
            val gh = (gw * height / width.toFloat()).roundToInt().coerceAtLeast(8)
            var bmp = bitmap
            if (bmp == null || bmp.width != gw || bmp.height != gh) {
                bmp?.recycle()
                bmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
                bitmap = bmp
                pixels = IntArray(gw * gh)
            }
            val n = pts.size
            val ratio = gh / gw.toFloat()
            val bias = s.bias
            val power = s.power
            val square = power == 4f
            val halfPower = power / 2f
            for (py in 0 until gh) {
                val uy = (py + 0.5f) / gw
                for (px in 0 until gw) {
                    val ux = (px + 0.5f) / gw
                    var total = 0f
                    for (i in 0 until n) {
                        val dx = ux - pts[i][0]
                        val dy = uy - pts[i][1] * ratio
                        val d2 = dx * dx + dy * dy
                        val dp = if (square) d2 * d2 else d2.pow(halfPower)
                        val c = 1f / (bias + dp)
                        weights[i] = c
                        total += c
                    }
                    var l = 0f
                    var a = 0f
                    var b = 0f
                    for (i in 0 until n) {
                        val f = weights[i] / total
                        l += labs[i][0] * f
                        a += labs[i][1] * f
                        b += labs[i][2] * f
                    }
                    pixels[py * gw + px] = labToRgb(l, a, b)
                }
            }
            bmp.setPixels(pixels, 0, gw, 0, 0, gw, gh)
            dest.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(bmp, null, dest, paint)
        }

        private fun inv(t: Float): Float {
            val c = t * t * t
            return if (c > 0.008856f) c else (t - 0.137931034f) / 7.787f
        }

        private fun gamma(v: Float): Float {
            val i = (v.coerceIn(0f, 1f) * GAMMA_SIZE).roundToInt()
            return gammaTable[i]
        }

        private fun labToRgb(l: Float, a: Float, b: Float): Int {
            val y = (l + 16f) / 116f
            val x = a / 500f + y
            val z = y - b / 200f
            val xx = 0.95047f * inv(x)
            val yy = inv(y)
            val zz = 1.08883f * inv(z)
            val r = gamma(xx * 3.2406f + yy * -1.5372f + zz * -0.4986f)
            val g = gamma(xx * -0.9689f + yy * 1.8758f + zz * 0.0415f)
            val bl = gamma(xx * 0.0557f + yy * -0.2040f + zz * 1.0570f)
            return (0xFF shl 24) or ((r * 255f + 0.5f).toInt() shl 16) or ((g * 255f + 0.5f).toInt() shl 8) or (bl * 255f + 0.5f).toInt()
        }

        companion object {
            private const val GAMMA_SIZE = 4096

            private fun gam(v: Float): Float =
                if (v > 0.0031308f) 1.055f * v.toDouble().pow(0.41666667).toFloat() - 0.055f else 12.92f * v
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
                pts[i * 2] = sp.x.pos.toFloat()
                pts[i * 2 + 1] = sp.y.pos.toFloat()
                val lab = sp.lab()
                cols[i * 3] = lab[0]
                cols[i * 3 + 1] = lab[1]
                cols[i * 3 + 2] = lab[2]
            }
            shader.setFloatUniform("res", w, h)
            shader.setIntUniform("n", active.size)
            shader.setFloatUniform("bias", s.bias)
            shader.setFloatUniform("power", s.power)
            shader.setFloatUniform("noise", s.noise)
            shader.setFloatUniform("pts", pts)
            shader.setFloatUniform("cols", cols)
        }

        companion object {
            const val SOURCE = """
uniform float2 res;
uniform int n;
uniform float bias;
uniform float power;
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
    // Pixel index like the Metal grid id (AGSL gives the pixel center).
    float2 px = fc - 0.5;
    float2 nz = h23(float3(px / float2(res.x, res.x), 0.0));
    float2 uv = (px + float2(sin(nz.x * 6.2831853), sin(nz.y * 6.2831853)) * noise) / float2(res.x, res.x);
    float tot = 0.0;
    float3 sum = float3(0.0);
    for (int i = 0; i < 8; i++) {
        if (i < n) {
            float2 q = uv - pts[i] * float2(1.0, res.y / res.x);
            float c = 1.0 / (bias + pow(length(q), power));
            tot += c;
            sum += cols[i] * c;
        }
    }
    return half4(half3(clamp(labToRgb(sum / tot), 0.0, 1.0)), 1.0);
}
"""
        }
    }

    private companion object {
        /** Spring time a color change needs to get within 0.2% of the end (critically damped, w = 0.5). */
        const val SETTLE_SPRING_SECONDS = 16.9

        /** Spring time to get within 5%: the text colors fade over this long. */
        const val FADE_SPRING_SECONDS = 9.5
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
