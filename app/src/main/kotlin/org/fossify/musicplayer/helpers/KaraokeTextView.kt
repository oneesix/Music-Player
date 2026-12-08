package org.fossify.musicplayer.helpers

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.text.Layout
import android.text.TextPaint
import android.view.animation.PathInterpolator
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One timed word: character range [start, end) in the line text and its time in ms. */
data class WordSpan(val start: Int, val end: Int, val from: Long, val to: Long)

/**
 * A lyric line that can draw itself word by word: soft sweep, word lift and per-letter emphasis
 * (formulas ported from AMLL). Without words it draws like a normal TextView. Left-to-right text only.
 */
@SuppressLint("AppCompatCustomView")
class KaraokeTextView(context: Context) : TextView(context) {
    var nowMs: () -> Long = { 0L }
    var playing: () -> Boolean = { false }

    /** 1 = AMLL strength, 0 = off. */
    var glow = 0f
    var lift = 1f
    private var words: List<WordSpan> = emptyList()
    private var sung = 0
    private var dim = 0

    private class Segment(val word: WordSpan, val line: Int, val start: Int, val end: Int, val from: Float, val to: Float) {
        var left = 0f
        var width = 0f
    }

    private var segments: List<Segment> = emptyList()
    private var builtFor: Layout? = null
    private val ink = TextPaint()
    private var gradient: Shader? = null
    private val matrix2 = Matrix()
    private val rise = PathInterpolator(0f, 0f, 0.58f, 1f)
    private val swell = PathInterpolator(0.2f, 0.4f, 0.58f, 1f)
    private val settle = PathInterpolator(0.3f, 0f, 0.58f, 1f)

    fun setKaraoke(spans: List<WordSpan>, sungColor: Int, dimColor: Int) {
        if (sungColor != sung || dimColor != dim) gradient = null
        words = spans
        sung = sungColor
        dim = dimColor
        builtFor = null
        invalidate()
    }

    private fun build(layout: Layout) {
        val result = ArrayList<Segment>()
        words.forEach { word ->
            if (word.start < 0 || word.end > layout.text.length || word.start >= word.end) return@forEach
            val first = layout.getLineForOffset(word.start)
            val last = layout.getLineForOffset(word.end - 1)
            val count = (word.end - word.start).toFloat()
            val duration = (word.to - word.from).toFloat()
            for (line in first..last) {
                val start = max(word.start, layout.getLineStart(line))
                val end = min(word.end, layout.getLineEnd(line))
                if (start >= end) continue
                // A word broken over two rows shares its time by character count.
                val segment = Segment(
                    word, line, start, end,
                    word.from + duration * (start - word.start) / count,
                    word.from + duration * (end - word.start) / count
                )
                segment.left = layout.getPrimaryHorizontal(start)
                segment.width = paint.measureText(layout.text, start, end)
                result.add(segment)
            }
        }
        segments = result
        builtFor = layout
    }

    override fun onDraw(canvas: Canvas) {
        val textLayout = layout
        if (words.isEmpty() || textLayout == null) {
            super.onDraw(canvas)
            return
        }
        if (builtFor !== textLayout) build(textLayout)
        val now = nowMs()
        val fade = textSize * 0.6f
        var sweep = -2f * fade
        segments.forEachIndexed { index, s ->
            var distance = s.width
            if (index == 0) distance += 1.5f * fade
            if (index == segments.lastIndex) distance += 0.5f * fade
            sweep += distance * fraction(now, s.from, s.to - s.from)
        }
        ink.set(paint)
        canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        var before = 0f
        segments.forEach { s ->
            drawSegment(canvas, textLayout, s, now, sweep - before, fade)
            before += s.width
        }
        canvas.restore()
        if (playing()) postInvalidateOnAnimation()
    }

    private fun drawSegment(canvas: Canvas, textLayout: Layout, s: Segment, now: Long, edge: Float, fade: Float) {
        val word = s.word
        val duration = (word.to - word.from).toFloat()
        val baseline = textLayout.getLineBaseline(s.line).toFloat()
        val up = -0.05f * textSize * lift * rise.getInterpolation(fraction(now, word.from.toFloat(), max(1000f, duration)))
        val text = textLayout.text
        val length = word.end - word.start
        if (duration < 1000f || length !in 2..7) {
            applyFill(s.left, edge, s.width, fade)
            canvas.drawText(text, s.start, s.end, s.left, baseline + up, ink)
            return
        }
        var i = s.start
        while (i < s.end) {
            val next = i + Character.charCount(Character.codePointAt(text, i))
            val x = textLayout.getPrimaryHorizontal(i)
            val width = paint.measureText(text, i, next)
            drawEmphasized(canvas, text, i, next, x, width, baseline + up, word, i - word.start, now, s.left + edge, fade)
            i = next
        }
    }

    private fun drawEmphasized(
        canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, width: Float, y: Float,
        word: WordSpan, index: Int, now: Long, boundary: Float, fade: Float
    ) {
        val count = word.end - word.start
        var duration = max(1000f, (word.to - word.from).toFloat())
        var amount = duration / 2000f
        amount = (if (amount > 1f) sqrt(amount) else amount.pow(3)) * 0.6f
        var blur = duration / 3000f
        blur = (if (blur > 1f) sqrt(blur) else blur.pow(3)) * 0.5f
        if (word === words.last()) {
            amount *= 1.6f
            blur *= 1.5f
            duration *= 1.2f
        }
        amount = min(1.2f, amount)
        blur = min(0.8f, blur)
        val delay = word.from + duration / 2.5f / count * index
        val p = (now - delay) / duration
        val g = when {
            p <= 0f || p >= 1f -> 0f
            p < 0.5f -> swell.getInterpolation(p / 0.5f)
            else -> 1f - settle.getInterpolation((p - 0.5f) / 0.5f)
        }
        val floating = sin(fraction(now, delay - 400f, duration * 1.4f) * Math.PI.toFloat()) * 0.05f
        val dx = -g * 0.03f * amount * (count / 2f - index) * textSize
        val dy = -(g * 0.025f * amount + floating) * textSize * lift
        val scale = 1f + g * 0.1f * amount

        canvas.save()
        canvas.scale(scale, scale, x + width / 2f, y - textSize * 0.35f)
        canvas.translate(dx, dy)
        val sungPart = ((boundary + fade - x) / max(1f, width)).coerceIn(0f, 1f)
        val strength = min(1f, g * blur * glow) * (0.12f + 0.88f * sungPart)
        if (strength > 0.02f) {
            // A shadow color that isn't opaque keeps its own alpha, so the glyph pass stays invisible.
            ink.shader = null
            ink.color = withAlpha(sung, 1)
            val radius = min(0.3f, blur * 0.3f) * textSize * max(1f, glow)
            ink.setShadowLayer(max(1f, radius), 0f, 0f, withAlpha(sung, (strength * 254).toInt()))
            canvas.drawText(text, start, end, x, y, ink)
            ink.clearShadowLayer()
        }
        applyFill(x, boundary - x, width, fade)
        canvas.drawText(text, start, end, x, y, ink)
        canvas.restore()
    }

    /** Colors the ink for text at [left] whose sung part ends [edge] px to the right of it. */
    private fun applyFill(left: Float, edge: Float, width: Float, fade: Float) {
        ink.shader = null
        when {
            edge >= width -> ink.color = sung
            edge + fade <= 0f -> ink.color = dim
            else -> {
                val shader = gradient ?: LinearGradient(0f, 0f, 1f, 0f, sung, dim, Shader.TileMode.CLAMP).also { gradient = it }
                matrix2.setScale(fade, 1f)
                matrix2.postTranslate(left + edge, 0f)
                shader.setLocalMatrix(matrix2)
                ink.color = -0x1000000
                ink.shader = shader
            }
        }
    }

    private fun fraction(now: Long, from: Float, duration: Float): Float =
        if (duration <= 0f) {
            if (now >= from) 1f else 0f
        } else {
            ((now - from) / duration).coerceIn(0f, 1f)
        }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 254) shl 24)
}
