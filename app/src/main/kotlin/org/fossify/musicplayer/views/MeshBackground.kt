package org.fossify.musicplayer.views

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import org.fossify.musicplayer.helpers.MeshPresets
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Mesh gradient background, ported from the Mesh renderer of applemusic-like-lyrics (AMLL).
 *
 * The album cover is shrunk to 32x32, made more contrasty and saturated, and blurred. That small
 * picture is stretched over a grid of Hermite patches built from a preset of control points, so the
 * cover looks like folded cloth. The mesh itself stands still. The motion comes from the texture,
 * which slowly turns inside the mesh. A vignette darkens the edges, and a new cover fades in
 * over the old one in half a second.
 *
 * The original draws the mesh with WebGL. Here the turning texture and the vignette are baked into a
 * small bitmap every frame, and the mesh is drawn with Canvas.drawBitmapMesh.
 * Everything runs on the main thread.
 */
class MeshBackground {

    private class State(val tex: Bitmap, val clip: FloatArray, val cols: Int, val rows: Int) {
        val dest: Bitmap = Bitmap.createBitmap(DEST, DEST, Bitmap.Config.ARGB_8888)
        val destCanvas = Canvas(dest)
        val shader = BitmapShader(tex, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
        var screen = FloatArray(clip.size)
        var screenW = 0
        var screenH = 0
        var alpha = 0f

        /** Clip space (-1..1) to view pixels, with the same aspect handling as the original vertex shader. */
        fun mapToScreen(w: Int, h: Int) {
            val aspect = w.toFloat() / h.toFloat()
            var i = 0
            while (i < clip.size) {
                var x = clip[i]
                var y = clip[i + 1]
                if (aspect > 1f) {
                    y *= aspect
                } else {
                    x /= aspect
                }
                screen[i] = (x + 1f) * 0.5f * w
                screen[i + 1] = (1f - y) * 0.5f * h
                i += 2
            }
            screenW = w
            screenH = h
        }

        fun release() {
            tex.recycle()
            dest.recycle()
        }
    }

    private val states = ArrayList<State>()
    private val random = Random()
    private var source: Bitmap? = null
    private var built: Bitmap? = null
    private var builtPreset = Int.MIN_VALUE
    private var timeMs = 0.0

    private val texPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private val values = FloatArray(9)

    /** True when a mesh is ready to draw. */
    val ready: Boolean get() = states.isNotEmpty()

    /** True while a new cover is still fading in. */
    val fading: Boolean get() = states.size > 1 || (states.isNotEmpty() && states.last().alpha < 1.1f)

    /** Remembers [cover] and, if [enabled], builds a mesh for it. The same cover and preset again does nothing. */
    fun setCover(cover: Bitmap?, preset: Int, enabled: Boolean) {
        source = cover
        if (!enabled) {
            return
        }
        if (cover != null && cover === built && preset == builtPreset && states.isNotEmpty()) {
            return
        }
        rebuild(preset)
    }

    /** Builds a new mesh of the remembered cover and fades to it. [preset] -1 picks a random one. */
    fun rebuild(preset: Int) {
        val src = source
        if (src == null || src.isRecycled) {
            clear()
            return
        }
        val presets = MeshPresets.all
        val index = if (preset in presets.indices) preset else random.nextInt(presets.size)
        val state = try {
            makeState(src, presets[index])
        } catch (e: Exception) {
            return
        }
        // The first mesh appears at once. Later ones fade in over the old one.
        state.alpha = if (states.isEmpty()) 1.1f else 0f
        states.add(state)
        while (states.size > 3) {
            states.removeAt(0).release()
        }
        built = src
        builtPreset = preset
    }

    /** Builds a mesh if there is a cover but no mesh yet. */
    fun ensure(preset: Int) {
        if (states.isEmpty() && source != null) {
            rebuild(preset)
        }
    }

    fun clear() {
        states.forEach { it.release() }
        states.clear()
        built = null
        builtPreset = Int.MIN_VALUE
    }

    /** Moves time on by [dt] seconds. [flow] is the flow speed (1 = original). */
    fun advance(dt: Float, flow: Float) {
        timeMs += dt * 1000.0 * flow
        val last = states.lastOrNull() ?: return
        if (last.alpha >= 1.1f) {
            while (states.size > 1) {
                states.removeAt(0).release()
            }
        } else {
            last.alpha = min(1.1f, last.alpha + dt * 1000f / FADE_MS)
        }
    }

    fun draw(canvas: Canvas, width: Int, height: Int) {
        if (states.isEmpty() || width <= 0 || height <= 0) {
            return
        }
        val angle = timeMs / 10000.0 * 2.0
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        for (state in states) {
            if (state.screenW != width || state.screenH != height) {
                state.mapToScreen(width, height)
            }
            renderTexture(state, c, s)
            meshPaint.alpha = (ease(state.alpha.coerceIn(0f, 1f)) * 255f).roundToInt()
            canvas.drawBitmapMesh(state.dest, state.cols, state.rows, state.screen, 0, null, 0, meshPaint)
        }
    }

    private fun ease(x: Float): Float = (-(cos(PI * x) - 1.0) / 2.0).toFloat()

    /**
     * What the fragment shader does per pixel: turn the texture around (0.2, 0.2), sample it
     * with mirrored edges, and darken the edges. Done once per frame on a small bitmap.
     */
    private fun renderTexture(state: State, c: Float, s: Float) {
        val d = DEST.toFloat()
        val a = d / TEX
        values[0] = a * c
        values[1] = a * s
        values[2] = d * (-0.5f * (c + s) + 0.2f)
        values[3] = -a * s
        values[4] = a * c
        values[5] = d * (-0.5f * (c - s) + 0.2f)
        values[6] = 0f
        values[7] = 0f
        values[8] = 1f
        matrix.setValues(values)
        state.shader.setLocalMatrix(matrix)
        texPaint.shader = state.shader
        state.destCanvas.drawColor(Color.BLACK)
        state.destCanvas.drawRect(0f, 0f, d, d, texPaint)
        state.destCanvas.drawBitmap(vignette, 0f, 0f, multiplyPaint)
    }

    // ---------------------------------------------------------------- texture

    private fun makeState(src: Bitmap, preset: MeshPresets.Preset): State {
        val clip = buildClip(preset)
        return State(makeTexture(src), clip, (preset.width - 1) * STEPS, (preset.height - 1) * STEPS)
    }

    // ---------------------------------------------------------------- mesh

    /**
     * Port of BHPMesh.updateMesh(): every square of 4 control points becomes a bicubic Hermite
     * patch, sampled STEPS times per side. Returns positions in clip space, in the grid order
     * that drawBitmapMesh expects (column = texture x, row = texture y from the top).
     */
    private fun buildClip(p: MeshPresets.Preset): FloatArray {
        val w = p.width
        val h = p.height
        val count = w * h
        val lx = FloatArray(count)
        val ly = FloatArray(count)
        val utx = FloatArray(count)
        val uty = FloatArray(count)
        val vtx = FloatArray(count)
        val vty = FloatArray(count)
        val uPower = 2f / (w - 1)
        val vPower = 2f / (h - 1)
        for (i in 0 until count) {
            val o = i * 6
            lx[i] = p.points[o]
            ly[i] = p.points[o + 1]
            val ur = Math.toRadians(p.points[o + 2].toDouble())
            val vr = Math.toRadians(p.points[o + 3].toDouble())
            val us = uPower * p.points[o + 4]
            val vs = vPower * p.points[o + 5]
            utx[i] = (cos(ur) * us).toFloat()
            uty[i] = (sin(ur) * us).toFloat()
            vtx[i] = (-sin(vr) * vs).toFloat()
            vty[i] = (cos(vr) * vs).toFloat()
        }

        val cols = (w - 1) * STEPS
        val rows = (h - 1) * STEPS
        val clip = FloatArray((cols + 1) * (rows + 1) * 2)
        val powers = Array(STEPS + 1) {
            val t = it.toFloat() / STEPS
            floatArrayOf(t * t * t, t * t, t, 1f)
        }

        for (x in 0 until w - 1) {
            for (y in 0 until h - 1) {
                val i00 = x + y * w
                val i01 = x + (y + 1) * w
                val i10 = x + 1 + y * w
                val i11 = x + 1 + (y + 1) * w
                val ax = accumulate(coefficients(i00, i01, i10, i11, lx, utx, vtx))
                val ay = accumulate(coefficients(i00, i01, i10, i11, ly, uty, vty))
                for (u in 0..STEPS) {
                    val ux = transform(ax, powers[u])
                    val uy = transform(ay, powers[u])
                    val row = rows - (y * STEPS + u)
                    for (v in 0..STEPS) {
                        val nv = powers[v]
                        val px = nv[0] * ux[0] + nv[1] * ux[1] + nv[2] * ux[2] + nv[3] * ux[3]
                        val py = nv[0] * uy[0] + nv[1] * uy[1] + nv[2] * uy[2] + nv[3] * uy[3]
                        val idx = (row * (cols + 1) + (x * STEPS + v)) * 2
                        clip[idx] = px
                        clip[idx + 1] = py
                    }
                }
            }
        }
        return clip
    }

    private fun coefficients(
        i00: Int, i01: Int, i10: Int, i11: Int,
        l: FloatArray, u: FloatArray, v: FloatArray
    ) = floatArrayOf(
        l[i00], l[i01], v[i00], v[i01],
        l[i10], l[i11], v[i10], v[i11],
        u[i00], u[i01], 0f, 0f,
        u[i10], u[i11], 0f, 0f
    )

    // 4x4 matrices are stored column by column, like gl-matrix.
    private fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (i in 0..3) {
            for (j in 0..3) {
                var sum = 0f
                for (k in 0..3) {
                    sum += a[k * 4 + i] * b[j * 4 + k]
                }
                o[j * 4 + i] = sum
            }
        }
        return o
    }

    private fun transpose(a: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (i in 0..3) {
            for (j in 0..3) {
                o[j * 4 + i] = a[i * 4 + j]
            }
        }
        return o
    }

    /** H^T * M^T * H, as precomputeMatrix() does. */
    private fun accumulate(m: FloatArray): FloatArray = multiply(HERMITE_T, multiply(transpose(m), HERMITE))

    private fun transform(m: FloatArray, v: FloatArray) = FloatArray(4) {
        m[it] * v[0] + m[4 + it] * v[1] + m[8 + it] * v[2] + m[12 + it] * v[3]
    }

    companion object {
        /**
         * 32x32, contrast 0.4, saturation 3, contrast 1.7, brightness 0.75, then a box blur of radius 2, 4 times.
         * Also used to take the theme colors from what the mesh really shows.
         */
        fun makeTexture(src: Bitmap): Bitmap {
            val small = Bitmap.createScaledBitmap(src, TEX, TEX, true)
            val argb = IntArray(TEX * TEX)
            small.getPixels(argb, 0, TEX, 0, 0, TEX, TEX)
            val px = IntArray(TEX * TEX * 4)
            for (i in argb.indices) {
                val p = argb[i]
                var r = ((p shr 16) and 255).toFloat()
                var g = ((p shr 8) and 255).toFloat()
                var b = (p and 255).toFloat()
                r = (r - 128f) * 0.4f + 128f
                g = (g - 128f) * 0.4f + 128f
                b = (b - 128f) * 0.4f + 128f
                val gray = r * 0.3f + g * 0.59f + b * 0.11f
                r = gray * -2f + r * 3f
                g = gray * -2f + g * 3f
                b = gray * -2f + b * 3f
                r = (r - 128f) * 1.7f + 128f
                g = (g - 128f) * 1.7f + 128f
                b = (b - 128f) * 1.7f + 128f
                px[i * 4] = to255(r * 0.75f)
                px[i * 4 + 1] = to255(g * 0.75f)
                px[i * 4 + 2] = to255(b * 0.75f)
                px[i * 4 + 3] = (p ushr 24) and 255
            }
            blur(px, TEX, TEX, 2, 4)
            val out = IntArray(TEX * TEX) {
                (px[it * 4 + 3] shl 24) or (px[it * 4] shl 16) or (px[it * 4 + 1] shl 8) or px[it * 4 + 2]
            }
            return Bitmap.createBitmap(out, TEX, TEX, Bitmap.Config.ARGB_8888)
        }

        private fun to255(v: Float): Int = v.roundToInt().coerceIn(0, 255)

        /** Port of blurImage() from AMLL (img.ts): a box blur, repeated [quality] times. */
        private fun blur(pixels: IntArray, width: Int, height: Int, radius: Int, quality: Int) {
            val wm = width - 1
            val hm = height - 1
            val rad1x = radius + 1
            val divx = radius + rad1x
            val rad1y = radius + 1
            val divy = radius + rad1y
            val div2 = 1.0 / (divx * divy)
            val n = width * height
            val r = IntArray(n)
            val g = IntArray(n)
            val b = IntArray(n)
            val a = IntArray(n)
            val vmin = IntArray(max(width, height))
            val vmax = IntArray(max(width, height))
            repeat(quality) {
                var yw = 0
                var yi = 0
                for (y in 0 until height) {
                    var rsum = pixels[yw] * rad1x
                    var gsum = pixels[yw + 1] * rad1x
                    var bsum = pixels[yw + 2] * rad1x
                    var asum = pixels[yw + 3] * rad1x
                    for (i in 1..radius) {
                        val p = yw + ((if (i > wm) wm else i) shl 2)
                        rsum += pixels[p]
                        gsum += pixels[p + 1]
                        bsum += pixels[p + 2]
                        asum += pixels[p + 3]
                    }
                    for (x in 0 until width) {
                        r[yi] = rsum
                        g[yi] = gsum
                        b[yi] = bsum
                        a[yi] = asum
                        if (y == 0) {
                            vmin[x] = min(x + rad1x, wm) shl 2
                            vmax[x] = max(x - radius, 0) shl 2
                        }
                        val p1 = yw + vmin[x]
                        val p2 = yw + vmax[x]
                        rsum += pixels[p1] - pixels[p2]
                        gsum += pixels[p1 + 1] - pixels[p2 + 1]
                        bsum += pixels[p1 + 2] - pixels[p2 + 2]
                        asum += pixels[p1 + 3] - pixels[p2 + 3]
                        yi++
                    }
                    yw += width shl 2
                }
                for (x in 0 until width) {
                    var yp = x
                    var rsum = r[yp] * rad1y
                    var gsum = g[yp] * rad1y
                    var bsum = b[yp] * rad1y
                    var asum = a[yp] * rad1y
                    for (i in 1..radius) {
                        yp += if (i > hm) 0 else width
                        rsum += r[yp]
                        gsum += g[yp]
                        bsum += b[yp]
                        asum += a[yp]
                    }
                    var yi2 = x shl 2
                    for (y in 0 until height) {
                        pixels[yi2] = (rsum * div2 + 0.5).toInt()
                        pixels[yi2 + 1] = (gsum * div2 + 0.5).toInt()
                        pixels[yi2 + 2] = (bsum * div2 + 0.5).toInt()
                        pixels[yi2 + 3] = (asum * div2 + 0.5).toInt()
                        if (x == 0) {
                            vmin[y] = min(y + rad1y, hm) * width
                            vmax[y] = max(y - radius, 0) * width
                        }
                        val p1 = x + vmin[y]
                        val p2 = x + vmax[y]
                        rsum += r[p1] - r[p2]
                        gsum += g[p1] - g[p2]
                        bsum += b[p1] - b[p2]
                        asum += a[p1] - a[p2]
                        yi2 += width shl 2
                    }
                }
            }
        }

        /** Size of the small cover texture, as in the original. */
        private const val TEX = 32

        /** Size of the bitmap that holds the turned texture. */
        private const val DEST = 64

        /** Steps per patch side. The original uses 50. 24 looks the same and is lighter on phones. */
        private const val STEPS = 24

        private const val FADE_MS = 500f

        private val HERMITE = floatArrayOf(
            2f, -2f, 1f, 1f,
            -3f, 3f, -2f, -1f,
            0f, 0f, 1f, 0f,
            1f, 0f, 0f, 0f
        )

        private val HERMITE_T = floatArrayOf(
            2f, -3f, 0f, 1f,
            -2f, 3f, 0f, 0f,
            1f, -2f, 1f, 0f,
            1f, -1f, 0f, 0f
        )

        private val multiplyPaint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        }

        /** mask = 0.6 + smoothstep(0.8, 0.3, distance to the center) * 0.4, as in the fragment shader. */
        private val vignette: Bitmap by lazy {
            val pixels = IntArray(DEST * DEST)
            for (j in 0 until DEST) {
                for (i in 0 until DEST) {
                    val dist = hypot((i + 0.5f) / DEST - 0.5f, (j + 0.5f) / DEST - 0.5f)
                    val t = ((dist - 0.8f) / (0.3f - 0.8f)).coerceIn(0f, 1f)
                    val mask = 0.6f + t * t * (3f - 2f * t) * 0.4f
                    val gray = (mask * 255f).roundToInt().coerceIn(0, 255)
                    pixels[j * DEST + i] = Color.rgb(gray, gray, gray)
                }
            }
            Bitmap.createBitmap(pixels, DEST, DEST, Bitmap.Config.ARGB_8888)
        }
    }
}
