package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.widget.FrameLayout
import androidx.annotation.RequiresApi

/** Holds the lyrics view and fades or blurs it where it passes behind the top and bottom bars. */
class LyricsFadeLayout(context: Context) : FrameLayout(context) {
    class Edge(val end: Float, val fade: Float, val strength: Float, val haze: Boolean, val blur: Float)

    private var upperEdge: Edge? = null
    private var lowerEdge: Edge? = null
    private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val topNode by lazy { RenderNode("lyrics_top") }
    private val bottomNode by lazy { RenderNode("lyrics_bottom") }

    fun setEdges(newTop: Edge, newBottom: Edge) {
        upperEdge = newTop
        lowerEdge = newBottom
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val upper = upperEdge
        val lower = lowerEdge
        if (upper == null || lower == null || width == 0 || height == 0) {
            super.dispatchDraw(canvas)
            return
        }

        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        mask(canvas, upper, true, 1f - upper.strength, 1f)
        mask(canvas, lower, false, 1f - lower.strength, 1f)
        canvas.restoreToCount(layer)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
            if (upper.haze) drawHaze(canvas, topNode, upper, true)
            if (lower.haze) drawHaze(canvas, bottomNode, lower, false)
        }
    }

    /** [barAlpha] is the opacity behind the bar, [openAlpha] the opacity past the soft edge. */
    private fun mask(canvas: Canvas, edge: Edge, isTop: Boolean, barAlpha: Float, openAlpha: Float) {
        val bar = Color.argb((barAlpha * 255).toInt().coerceIn(0, 255), 0, 0, 0)
        val open = Color.argb((openAlpha * 255).toInt().coerceIn(0, 255), 0, 0, 0)
        val fade = edge.fade.coerceAtLeast(1f)
        val start = edge.end - fade
        paint.shader = LinearGradient(
            0f, start, 0f, edge.end,
            if (isTop) bar else open,
            if (isTop) open else bar,
            Shader.TileMode.CLAMP
        )
        if (isTop) {
            canvas.drawRect(0f, 0f, width.toFloat(), edge.end, paint)
        } else {
            canvas.drawRect(0f, start, width.toFloat(), height.toFloat(), paint)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawHaze(canvas: Canvas, node: RenderNode, edge: Edge, isTop: Boolean) {
        node.setPosition(0, 0, width, height)
        node.setRenderEffect(RenderEffect.createBlurEffect(edge.blur, edge.blur, Shader.TileMode.CLAMP))
        val recording = node.beginRecording()
        try {
            super.dispatchDraw(recording)
        } finally {
            node.endRecording()
        }

        val from = if (isTop) 0f else edge.end - edge.fade.coerceAtLeast(1f)
        val to = if (isTop) edge.end else height.toFloat()
        if (to <= from) return

        val layer = canvas.saveLayer(0f, from, width.toFloat(), to, null)
        canvas.clipRect(0f, from, width.toFloat(), to)
        canvas.drawRenderNode(node)
        mask(canvas, edge, isTop, edge.strength, 0f)
        canvas.restoreToCount(layer)
    }
}
