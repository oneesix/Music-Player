package org.fossify.musicplayer.helpers

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import java.util.Locale

/**
 * Records one animation value per frame for the automatic animation test.
 * The same file (same output format) is used in my app and in SPICaMusic, so the two results can be compared.
 */
object AnimProbe {
    private class Series(val name: String, val t0: Long) {
        val ms = ArrayList<Int>()
        val v = ArrayList<Float>()
    }

    private val finished = ArrayList<Series>()
    private val notes = ArrayList<String>()
    private var current: Series? = null

    @Synchronized
    fun clear() {
        finished.clear()
        notes.clear()
        current = null
    }

    @Synchronized
    fun note(text: String) {
        notes.add(text)
    }

    /** Starts a new series. Time 0 is now, so call it right before the animation is triggered. */
    @Synchronized
    fun begin(name: String) {
        end()
        current = Series(name, SystemClock.uptimeMillis())
    }

    @Synchronized
    fun end() {
        current?.let { finished.add(it) }
        current = null
    }

    /** Adds a value to the running series, but only if it has this [name]. */
    @Synchronized
    fun add(name: String, value: Float) {
        val s = current ?: return
        if (s.name != name) {
            return
        }

        s.ms.add((SystemClock.uptimeMillis() - s.t0).toInt())
        s.v.add(value)
    }

    private fun f3(x: Float) = String.format(Locale.US, "%.3f", x)

    fun deviceInfo(context: Context): String {
        val dm = context.resources.displayMetrics
        @Suppress("DEPRECATION")
        val refresh = (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.refreshRate
        val scale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (e: Exception) {
            -1f
        }
        return "Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Screen: ${dm.widthPixels}x${dm.heightPixels}px, density ${f3(dm.density)}, ${f3(refresh)}Hz, system animator scale $scale\n"
    }

    @Synchronized
    fun report(): String {
        val out = StringBuilder()
        notes.forEach { out.append("NOTE: ").append(it).append('\n') }
        if (notes.isNotEmpty()) {
            out.append('\n')
        }

        finished.forEach { s ->
            if (s.v.isEmpty()) {
                out.append("${s.name}: no frames recorded\n\n")
                return@forEach
            }

            val from = s.v.first()
            val to = s.v.last()
            val span = to - from
            fun reach(fraction: Float): String {
                if (Math.abs(span) < 0.01f) {
                    return "-"
                }
                for (i in s.v.indices) {
                    if ((s.v[i] - from) / span >= fraction) {
                        return "${s.ms[i]}ms"
                    }
                }
                return "-"
            }

            var moves = "-"
            for (i in s.v.indices) {
                if (Math.abs(s.v[i] - from) > 0.002f) {
                    moves = "${s.ms[i]}ms"
                    break
                }
            }

            var peak = 0f
            if (Math.abs(span) >= 0.01f) {
                s.v.forEach { peak = Math.max(peak, (it - from) / span) }
            }

            var worst = 0
            var slow = 0
            for (i in 1 until s.ms.size) {
                val gap = s.ms[i] - s.ms[i - 1]
                if (gap > worst) {
                    worst = gap
                }
                if (gap > 24) {
                    slow++
                }
            }

            out.append("${s.name}: ${f3(from)} -> ${f3(to)} | moves at $moves | 50% ${reach(0.5f)} | 90% ${reach(0.9f)} | 99% ${reach(0.99f)}")
            out.append(" | peak ${f3(peak)} | frames ${s.v.size} | worst gap ${worst}ms | slow frames $slow\n")
            out.append("  ms:value  ")
            for (i in s.v.indices) {
                out.append(s.ms[i]).append(':').append(f3(s.v[i])).append(' ')
            }
            out.append("\n\n")
        }
        return out.toString()
    }
}
