package org.fossify.musicplayer.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.max

/**
 * Sits exactly over the player's progress bar and draws the Automix extras on top of it: a band
 * where the blend will happen, and a soft pulse over the played part while it is happening.
 * It never takes touches.
 */
class AutomixBarOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Same thickness as the bar's own track, in pixels. */
    var thickness = 0f
        set(value) {
            field = value
            invalidate()
        }

    var markColor = Color.WHITE
        set(value) {
            field = value
            markPaint.color = ColorUtils.setAlphaComponent(value, MARK_ALPHA)
            pulsePaint.color = value
            invalidate()
        }

    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(Color.WHITE, MARK_ALPHA) }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    private var markStart = 0f
    private var markEnd = 0f
    private var progress = 0f
    private var pulsing = false
    private var pulse = 0.5f
    private var animator: ValueAnimator? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** All values are fractions of the bar, 0 to 1. */
    fun setState(markStart: Float, markEnd: Float, progress: Float, pulsing: Boolean) {
        val changed = markStart != this.markStart || markEnd != this.markEnd || progress != this.progress || pulsing != this.pulsing
        this.markStart = markStart
        this.markEnd = markEnd
        this.progress = progress
        if (pulsing != this.pulsing) {
            this.pulsing = pulsing
            if (pulsing) startPulse() else stopPulse()
        }
        if (changed) invalidate()
    }

    private fun startPulse() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            pulse = 0.5f
            return
        }
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopPulse() {
        animator?.cancel()
        animator = null
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (thickness <= 0f) return
        val w = width.toFloat()
        val radius = thickness / 2f
        val top = height / 2f - radius
        if (markEnd > markStart) {
            rect.set(w * markStart, top, w * markEnd, top + thickness)
            canvas.drawRoundRect(rect, radius, radius, markPaint)
        }
        if (pulsing && progress > 0f) {
            rect.set(0f, top, max(w * progress, thickness), top + thickness)
            pulsePaint.alpha = (PULSE_MIN_ALPHA + (PULSE_MAX_ALPHA - PULSE_MIN_ALPHA) * pulse).toInt()
            canvas.drawRoundRect(rect, radius, radius, pulsePaint)
        }
    }

    private companion object {
        const val MARK_ALPHA = 110
        const val PULSE_MS = 650L
        const val PULSE_MIN_ALPHA = 20
        const val PULSE_MAX_ALPHA = 150
    }
}
