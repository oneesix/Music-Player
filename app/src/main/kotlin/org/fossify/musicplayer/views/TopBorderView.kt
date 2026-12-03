package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Draws only the left, top (with rounded corners) and right border of the content area.
 */
class TopBorderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val oval = RectF()
    private var radius = 0f

    fun setBorder(widthPx: Int, color: Int, radiusPx: Int) {
        paint.strokeWidth = widthPx.toFloat()
        paint.color = color
        radius = radiusPx.toFloat()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val stroke = paint.strokeWidth
        if (stroke <= 0f) {
            return
        }

        val half = stroke / 2f
        val left = half
        val top = half
        val right = width - half
        val bottom = height.toFloat()
        val r = max(0f, radius - half)

        path.reset()
        path.moveTo(left, bottom)
        if (r <= 0f) {
            path.lineTo(left, top)
            path.lineTo(right, top)
        } else {
            path.lineTo(left, top + r)
            oval.set(left, top, left + 2 * r, top + 2 * r)
            path.arcTo(oval, 180f, 90f, false)
            path.lineTo(right - r, top)
            oval.set(right - 2 * r, top, right, top + 2 * r)
            path.arcTo(oval, 270f, 90f, false)
        }
        path.lineTo(right, bottom)
        canvas.drawPath(path, paint)
    }
}
