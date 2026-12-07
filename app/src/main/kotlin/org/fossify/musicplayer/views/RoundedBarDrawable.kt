package org.fossify.musicplayer.views

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.max

/**
 * A rounded bar for SeekBar.progressDrawable: a rounded track with a rounded fill on top of it.
 */
class RoundedBarDrawable(
    private val thickness: Float,
    trackColor: Int,
    fillColor: Int
) : Drawable() {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val radius = thickness / 2f
        val top = b.exactCenterY() - radius
        rect.set(b.left.toFloat(), top, b.right.toFloat(), top + thickness)
        canvas.drawRoundRect(rect, radius, radius, trackPaint)

        val fillWidth = b.width() * level / 10000f
        if (fillWidth > 0f) {
            rect.set(b.left.toFloat(), top, b.left + max(fillWidth, thickness), top + thickness)
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
        }
    }

    /** Changes the colors of the track and the fill (used while the player colors fade). */
    fun setColors(trackColor: Int, fillColor: Int) {
        trackPaint.color = trackColor
        fillPaint.color = fillColor
        invalidateSelf()
    }

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun getIntrinsicHeight() = thickness.toInt()

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
