package org.fossify.musicplayer.helpers

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Region
import androidx.core.graphics.PathParser
import kotlin.math.cos
import kotlin.math.sin

/**
 * Morphing between body shapes, like the original Watcher. Every shape is star-shaped about the centre, so
 * it is read as its distance from the centre at [RAYS] evenly spaced angles. A morph eases those
 * distances from one shape to the other and draws them back out as a path.
 */
object AikuMorph {
    const val RAYS = 120
    private const val GRID = 1000
    private val cache = HashMap<Int, FloatArray>()

    fun radii(index: Int): FloatArray = cache.getOrPut(index) { measure(index) }

    private fun measure(index: Int): FloatArray {
        val path = PathParser.createPathFromPathData(AikuStyle.shapePaths[index])
        val matrix = Matrix()
        matrix.setScale(GRID / 100f, GRID / 100f)
        path.transform(matrix)
        val region = Region()
        region.setPath(path, Region(0, 0, GRID, GRID))
        val out = FloatArray(RAYS)
        for (i in 0 until RAYS) {
            val angle = i.toDouble() / RAYS * Math.PI * 2 - Math.PI / 2
            var lo = 0f
            var hi = 60f
            repeat(16) {
                val mid = (lo + hi) / 2f
                val x = ((50 + cos(angle) * mid) * (GRID / 100)).toInt()
                val y = ((50 + sin(angle) * mid) * (GRID / 100)).toInt()
                if (region.contains(x, y)) {
                    lo = mid
                } else {
                    hi = mid
                }
            }
            out[i] = lo
        }
        return out
    }

    /** Draws [radii] into [path], in a box of [scale] pixels per unit. */
    fun outline(radii: FloatArray, scale: Float, path: Path) {
        path.rewind()
        for (i in radii.indices) {
            val angle = i.toDouble() / radii.size * Math.PI * 2 - Math.PI / 2
            val x = ((50 + cos(angle) * radii[i]) * scale).toFloat()
            val y = ((50 + sin(angle) * radii[i]) * scale).toFloat()
            if (i == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }
        path.close()
    }
}
