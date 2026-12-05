package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.musicplayer.helpers.AikuConfig
import org.fossify.musicplayer.helpers.AikuLog
import org.fossify.musicplayer.helpers.AikuMorph
import org.fossify.musicplayer.helpers.AikuStyle
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Aiku: a little buddy whose eyes sit on a ball, not in front of it. One turn (yaw and pitch) is
 * sprung toward the finger and both eyes are read off it, so the eye heading for the rim moves
 * less and narrows. It blinks on its own and talks back when tapped.
 */
class AikuView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var cfg = AikuConfig.from(context)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bodyShader: RadialGradient? = null
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Path()
    private val work = Matrix()
    private val eyeRect = RectF()
    private val bounds = RectF()
    private val location = IntArray(2)
    private val bubble = AikuBubble(this)

    /** The face on the ball in fractions of the radius, its speed, and where it is heading. */
    private var turnX = 0f
    private var turnY = 0f
    private var speedX = 0f
    private var speedY = 0f
    private var aimX = 0f
    private var aimY = 0f
    private var prev = 0L
    private var blinkStart = 0L
    private var nextBlink = SystemClock.uptimeMillis() + 2200L
    private var lid = 1f

    private var still = false

    /** The shape that is drawn (or being morphed to), and the distances of the outline while it morphs. */
    private var shownShape = -1
    private var morphing = false
    private var morphShown: FloatArray? = null
    private var morphFrom: FloatArray? = null
    private var morphTo: FloatArray? = null
    private var morphStart = 0L
    private val morphRun = Runnable { morphStep() }

    /** Idle: with nothing touching the screen it glances somewhere every few seconds. */
    private var touching = false
    private val glanceRun = Runnable { glance() }
    private val glanceBack = Runnable { glanceHome() }

    private val tick = Runnable {
        try {
            step(SystemClock.uptimeMillis())
        } catch (t: Throwable) {
            AikuLog.save(context, t)
        }
    }

    init {
        setOnClickListener { poke() }
        contentDescription = context.getString(org.fossify.musicplayer.R.string.ai_content_desc)
    }

    /** Reads the saved settings again. [defaultSizePx] is used when the size setting is on Auto. */
    fun applyAiku(defaultSizePx: Int, marginEndPx: Int = 0, player: Boolean = false, titleColor: Int? = null) {
        cfg = AikuConfig.from(context, player, titleColor)
        visibility = if (cfg.enabled) VISIBLE else GONE
        val density = resources.displayMetrics.density
        val size = if (cfg.sizeDp > 0) (cfg.sizeDp * density).roundToInt() else defaultSizePx
        val params = layoutParams ?: ViewGroup.MarginLayoutParams(size, size)
        params.width = size
        params.height = size
        (params as? ViewGroup.MarginLayoutParams)?.marginEnd = marginEndPx
        layoutParams = params
        rebuild()
        wake()
        if (!cfg.idle && !touching) {
            aimX = 0f
            aimY = 0f
        }
        armGlance()
    }

    /** Says [text] in the bubble, like a poke does with one of its own lines. */
    fun say(text: String) {
        try {
            bubble.poke(cfg, text)
        } catch (t: Throwable) {
            AikuLog.save(context, t)
        }
    }

    fun poke() {
        try {
            bubble.poke(cfg)
        } catch (t: Throwable) {
            AikuLog.save(context, t)
        }
    }

    /** Looks toward a point on the screen. The reach is measured against [frameW] by [frameH]. */
    fun lookAt(rawX: Float, rawY: Float, frameW: Float, frameH: Float) {
        if (!cfg.enabled || width == 0) {
            return
        }
        touching = true
        removeCallbacks(glanceRun)
        removeCallbacks(glanceBack)
        getLocationOnScreen(location)
        val dx = rawX - (location[0] + width / 2f)
        val dy = rawY - (location[1] + height / 2f)
        val d = max(1f, hypot(dx, dy))
        val reach = max(60f * resources.displayMetrics.density, min(frameW, frameH) * 0.28f)
        val far = min(0.85f, tanh(d / reach) * (cfg.follow.coerceIn(0, 100) / 100f) * 1.5f)
        aimX = dx / d * far
        aimY = dy / d * far
        wake()
    }

    fun lookRest() {
        touching = false
        aimX = 0f
        aimY = 0f
        wake()
        armGlance()
    }

    private fun rebuild() {
        val size = min(width, height).toFloat()
        if (size <= 0f) {
            return
        }
        val scale = size / 100f
        val target = cfg.shape
        if (still && morphing) {
            morphing = false
            morphShown = null
            removeCallbacks(morphRun)
        }
        if (shownShape != -1 && shownShape != target && !still) {
            startMorph(shownShape, scale)
        } else if (!morphing) {
            setExactBody(target, scale)
        }
        shownShape = target

        /* a radial gradient over the body's own box, like an SVG one: the centre colour up to
           the centre size, then fading to the edge colour at the rim. With Aiku's liquid glass on the
           colours are see-through, so the glass shows through them. */
        val centerAlpha = if (cfg.glassOn) cfg.centerOpacity else 1f
        val edgeAlpha = if (cfg.glassOn) cfg.edgeOpacity else 1f
        bodyShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                ColorUtils.setAlphaComponent(cfg.centerColor, (centerAlpha * 255f).roundToInt().coerceIn(0, 255)),
                ColorUtils.setAlphaComponent(cfg.edgeColor, (edgeAlpha * 255f).roundToInt().coerceIn(0, 255)),
            ),
            floatArrayOf(cfg.centerSize.coerceIn(0f, 0.95f), 1f),
            Shader.TileMode.CLAMP,
        )
        eyePaint.color = cfg.eyeColor
        eyePaint.xfermode = if (cfg.eyeClear) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null
        updateShader()
        invalidate()
    }

    /* the depth: the centre colour slides toward where the eyes look, and the circle grows so the far
       edge still gets its colour. The body stays flat, but the colour moves over it like light on a ball. */
    private fun updateShader() {
        val shader = bodyShader ?: return
        val shift = cfg.depth * 0.3f
        val sx = turnX.coerceIn(-1f, 1f) * shift
        val sy = turnY.coerceIn(-1f, 1f) * shift
        val r = 0.5f + hypot(sx, sy)
        work.reset()
        work.postScale(r * bounds.width(), r * bounds.height())
        work.postTranslate(bounds.left + (0.5f + sx) * bounds.width(), bounds.top + (0.5f + sy) * bounds.height())
        shader.setLocalMatrix(work)
        bodyPaint.shader = shader
    }

    /** The body's box for the glass engine, in this view's pixels. */
    fun glassBody(): AikuStyle.GlassShape = AikuStyle.glassShapes[cfg.shape]

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        wake()
        armGlance()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        removeCallbacks(glanceRun)
        removeCallbacks(glanceBack)
        removeCallbacks(morphRun)
        if (morphing) {
            morphing = false
            morphShown = null
            val size = min(width, height).toFloat()
            if (size > 0f && shownShape >= 0) {
                setExactBody(shownShape, size / 100f)
                updateShader()
            }
        }
        bubble.dismiss()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (!isAttachedToWindow) {
            return
        }
        if (visibility == VISIBLE) {
            wake()
            armGlance()
        } else {
            removeCallbacks(tick)
            removeCallbacks(glanceRun)
            removeCallbacks(glanceBack)
        }
    }

    private fun wake() {
        if (!isAttachedToWindow) {
            return
        }
        still = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        removeCallbacks(tick)
        prev = 0L
        postOnAnimation(tick)
    }

    private fun armGlance() {
        removeCallbacks(glanceRun)
        removeCallbacks(glanceBack)
        if (cfg.idle && cfg.enabled && !touching && isAttachedToWindow) {
            postDelayed(glanceRun, cfg.idleEverySec * 1000L)
        }
    }

    /** Looks off in a random direction for a moment, then comes back and waits for the next one. */
    private fun glance() {
        if (!cfg.enabled || touching || !isAttachedToWindow) {
            return
        }
        val angle = Math.random() * Math.PI * 2
        val far = 0.45f + (Math.random() * 0.25).toFloat()
        aimX = (cos(angle) * far).toFloat()
        aimY = (sin(angle) * far).toFloat()
        wake()
        postDelayed(glanceBack, 900L)
    }

    private fun glanceHome() {
        aimX = 0f
        aimY = 0f
        wake()
        armGlance()
    }

    private fun setExactBody(index: Int, scale: Float) {
        body.set(PathParser.createPathFromPathData(AikuStyle.shapePaths[index]))
        work.setScale(scale, scale)
        body.transform(work)
        body.computeBounds(bounds, true)
    }

    /** A change of shape is a morph, not a swap: the outline eases across in about half a second. */
    private fun startMorph(from: Int, scale: Float) {
        val start = morphShown ?: AikuMorph.radii(from)
        morphFrom = start
        morphTo = AikuMorph.radii(cfg.shape)
        morphShown = start
        morphStart = SystemClock.uptimeMillis()
        morphing = true
        AikuMorph.outline(start, scale, body)
        body.computeBounds(bounds, true)
        removeCallbacks(morphRun)
        postOnAnimation(morphRun)
    }

    private fun morphStep() {
        try {
            val from = morphFrom
            val to = morphTo
            val size = min(width, height).toFloat()
            if (!morphing || from == null || to == null || size <= 0f) {
                return
            }
            val u = min(1f, (SystemClock.uptimeMillis() - morphStart) / 520f)
            /* ease out with a touch of overshoot */
            val c = 1.3f
            val e = 1f + (c + 1f) * (u - 1f).pow(3) + c * (u - 1f).pow(2)
            val r = FloatArray(from.size) { from[it] + (to[it] - from[it]) * e }
            morphShown = r
            AikuMorph.outline(r, size / 100f, body)
            body.computeBounds(bounds, true)
            updateShader()
            invalidate()
            if (u < 1f) {
                postOnAnimation(morphRun)
            } else {
                morphing = false
                morphShown = null
                morphFrom = null
                morphTo = null
                setExactBody(shownShape, size / 100f)
                updateShader()
                invalidate()
            }
        } catch (t: Throwable) {
            morphing = false
            morphShown = null
            AikuLog.save(context, t)
        }
    }

    private fun step(now: Long) {
        if (now > nextBlink) {
            blinkStart = now
            nextBlink = now + 2600L + (Math.random() * 3200L).toLong()
        }

        val since = now - blinkStart
        lid = if (since < 160L) 1f - 0.9f * sin(since / 160f * Math.PI.toFloat()) else 1f

        val dt = if (prev == 0L) 1f else min(2.5f, (now - prev) / 16.67f)
        prev = now
        if (still) {
            turnX = aimX
            turnY = aimY
            speedX = 0f
            speedY = 0f
        } else {
            val k = 0.06f
            val d = 0.34f - (cfg.bounce.coerceIn(0, 100) / 100f) * 0.22f
            speedX += ((aimX - turnX) * k - speedX * d) * dt
            speedY += ((aimY - turnY) * k - speedY * d) * dt
            turnX += speedX * dt
            turnY += speedY * dt
        }

        invalidate()

        val moving = abs(speedX) + abs(speedY) + abs(aimX - turnX) + abs(aimY - turnY) > 0.002f
        if (moving || since < 160L) {
            postOnAnimation(tick)
        } else {
            prev = 0L
            postDelayed(tick, max(16L, nextBlink - now))
        }
    }

    override fun onDraw(canvas: Canvas) {
        try {
            drawAiku(canvas)
        } catch (t: Throwable) {
            AikuLog.save(context, t)
        }
    }

    private fun drawAiku(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) {
            return
        }
        val s = size / 100f
        updateShader()
        /* Cut-out eyes need their own layer, so they clear the body and not the player behind it. */
        val layer = if (cfg.eyeClear) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        canvas.drawPath(body, bodyPaint)

        val base = AikuStyle.eyeBases[cfg.eyes]
        val eyeW = base[0] * cfg.eyeScale * cfg.eyeWidth
        val eyeH = base[1] * cfg.eyeScale * cfg.eyeHeight
        val eyeR = base[2] * cfg.eyeScale * cfg.eyeWidth * cfg.eyeRound

        /* the turn that brings the front of the ball to the face's spot */
        val yaw = asin(turnX.coerceIn(-0.92f, 0.92f))
        val pitch = -asin(turnY.coerceIn(-0.92f, 0.92f))
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        /* the pair leans with a diagonal look and stands level on the axes */
        val tilt = TILT * turnX * turnY
        val gap = GAP * max(1f, cfg.eyeScale * 0.8f)

        canvas.save()
        canvas.clipPath(body)
        for (x0 in floatArrayOf(-gap, gap)) {
            val z0 = sqrt(1f - x0 * x0)
            val x1 = x0 * cy + z0 * sy
            val z1 = -x0 * sy + z0 * cy
            val y2 = -z1 * sp
            val z2 = z1 * cp
            if (z2 < 0.05f) {
                continue
            }

            /* the eye nearer the rim is further away: smaller all over and narrower still */
            val near = z2.coerceIn(0f, 1f)
            val k = 0.45f + 0.55f * near
            val sx = k * (0.7f + 0.3f * near)
            val w = eyeW * sx
            val h = max(0.6f, eyeH * k * lid)
            val r = min(eyeR, min(w / 2f, h / 2f))

            canvas.save()
            canvas.translate((50f + x1 * R) * s, (50f + y2 * R) * s)
            canvas.rotate(tilt)
            eyeRect.set(-w / 2f * s, -h / 2f * s, w / 2f * s, h / 2f * s)
            canvas.drawRoundRect(eyeRect, r * s, r * s, eyePaint)
            canvas.restore()
        }
        canvas.restore()
        if (layer != -1) {
            canvas.restoreToCount(layer)
        }
    }

    companion object {
        private const val R = 50f
        private const val GAP = 0.19f
        private const val TILT = 64f
    }
}

/** The chat bubble: types one short line, holds it, and folds away. Never the same line twice running. */
private class AikuBubble(private val anchor: View) {

    private val handler = Handler(Looper.getMainLooper())
    private var popup: PopupWindow? = null
    private var token = 0
    private var last = -1

    fun poke(cfg: AikuConfig, forced: String? = null) {
        dismiss()
        if (!anchor.isAttachedToWindow) {
            return
        }

        val mine = ++token
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        val line: String
        if (forced != null) {
            line = forced
        } else {
            val pool = LINES.indices.filter { it != last }
            val index = pool.random()
            last = index
            line = LINES[index]
        }

        val tint = if (cfg.bubbleMatchBody) {
            intArrayOf(cfg.centerColor, cfg.edgeColor).random()
        } else {
            TINTS.random()
        }

        val tail = 4f
        val round = 14f
        /* the corner next to the buddy is the small one: top left, top right, bottom right, bottom left */
        val radii = when (cfg.bubblePos) {
            0 -> floatArrayOf(round, round, round, tail)
            1 -> floatArrayOf(round, round, tail, round)
            2 -> floatArrayOf(round, round, round, tail)
            else -> floatArrayOf(round, round, tail, round)
        }.map { it * density }
        val bubbleBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(
                radii[0], radii[0], radii[1], radii[1], radii[2], radii[2], radii[3], radii[3],
            )
            setColor(ColorUtils.blendARGB(context.getProperBackgroundColor(), tint, 0.16f))
            setStroke(max(1, density.roundToInt()), tint)
        }

        val text = TextView(context).apply {
            /* without layout params, setText() fails with a NullPointerException once the view has been measured */
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, cfg.bubbleTextSp)
            setTextColor(tint)
            setSingleLine()
            this.background = bubbleBg
            val padH = (10 * density).roundToInt()
            val padV = (6 * density).roundToInt()
            setPadding(padH, padV, padH, padV)
            this.text = line
            measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            /* the full width is kept from the start, so the bubble does not grow as it types */
            minWidth = measuredWidth
            minHeight = measuredHeight
            this.text = ""
            measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
        }

        val bubbleW = text.measuredWidth
        val bubbleH = text.measuredHeight
        val screen = context.resources.displayMetrics
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val w = anchor.width
        val h = anchor.height
        val right = cfg.bubblePos == 0 || cfg.bubblePos == 2
        val below = cfg.bubblePos == 0 || cfg.bubblePos == 1
        var px = loc[0] + (if (right) 0.78f else 0.22f) * w - (if (right) 0 else bubbleW)
        var py = loc[1] + (if (below) 0.78f else 0.22f) * h - (if (below) 0 else bubbleH)
        px += cfg.bubbleX * density
        py += cfg.bubbleY * density
        px = px.coerceIn(0f, max(0f, (screen.widthPixels - bubbleW).toFloat()))
        py = py.coerceIn(0f, max(0f, (screen.heightPixels - bubbleH).toFloat()))

        val window = PopupWindow(text, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false)
        window.isTouchable = false
        window.isOutsideTouchable = false
        popup = window
        try {
            window.showAtLocation(anchor, Gravity.NO_GRAVITY, px.roundToInt(), py.roundToInt())
        } catch (e: Exception) {
            popup = null
            return
        }

        fun type(count: Int) {
            if (mine != token) {
                return
            }
            if (count > line.length) {
                handler.postDelayed({
                    if (mine == token) {
                        dismiss()
                    }
                }, HOLD_MS)
                return
            }
            try {
                text.text = line.substring(0, count)
                handler.postDelayed({ type(count + 1) }, KEY_MS + (Math.random() * 30).toLong())
            } catch (t: Throwable) {
                AikuLog.save(context, t)
                dismiss()
            }
        }
        type(1)
    }

    fun dismiss() {
        token++
        handler.removeCallbacksAndMessages(null)
        try {
            popup?.dismiss()
        } catch (e: Exception) {
        }
        popup = null
    }

    private companion object {
        const val KEY_MS = 38L
        const val HOLD_MS = 1500L
        val TINTS = intArrayOf(0xFF3B5BFF.toInt(), 0xFF179C52.toInt(), 0xFFE0307F.toInt())
        val LINES = listOf(
            "Hey, I see you.",
            "Boop.",
            "That tickles.",
            "Hi there!",
            "Stop poking me.",
            "I'm watching you.",
            "Again? Okay.",
            "You found me.",
        )
    }
}
