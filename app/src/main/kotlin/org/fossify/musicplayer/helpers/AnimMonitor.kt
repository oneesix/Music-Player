package org.fossify.musicplayer.helpers

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.Window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Watches the phone while the automatic animation test runs:
 * - frames per second and frame times for every step (main thread and drawn frames, including GPU time on Android 12+)
 * - once per second: app CPU use, CPU clocks, GPU clock when the phone lets apps read it, temperature and thermal state
 * Phones hide some of these files from apps. Whatever cannot be read is written down as "not readable".
 */
object AnimMonitor {
    private class Bucket(val name: String) {
        val gaps = ArrayList<Float>()
        val total = ArrayList<Float>()
        val layout = ArrayList<Float>()
        val draw = ArrayList<Float>()
        val gpu = ArrayList<Float>()
        val wait = ArrayList<Float>()
        val anim = ArrayList<Float>()
        val sync = ArrayList<Float>()
        val issue = ArrayList<Float>()
        val swap = ArrayList<Float>()
    }

    private val buckets = ArrayList<Bucket>()
    private var current: Bucket? = null
    private var running = false
    private var lastFrameNanos = 0L
    private val frames = AtomicInteger(0)
    private var vsyncMs = 16.7f
    private var window: Window? = null
    private var frameListener: Window.OnFrameMetricsAvailableListener? = null
    private var sampler: Job? = null
    private val systemLog = StringBuilder()
    private val header = StringBuilder()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) {
                return
            }

            if (lastFrameNanos != 0L) {
                current?.gaps?.add((frameTimeNanos - lastFrameNanos) / 1e6f)
            }
            lastFrameNanos = frameTimeNanos
            frames.incrementAndGet()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Call on the main thread. */
    fun start(activity: Activity) {
        stop()
        buckets.clear()
        current = null
        systemLog.setLength(0)
        header.setLength(0)
        frames.set(0)
        lastFrameNanos = 0L

        @Suppress("DEPRECATION")
        val refresh = activity.windowManager.defaultDisplay.refreshRate
        vsyncMs = if (refresh > 1f) 1000f / refresh else 16.7f
        running = true
        Choreographer.getInstance().postFrameCallback(frameCallback)

        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val bucket = current
            if (bucket != null) {
                bucket.total.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6f)
                bucket.layout.add(metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) / 1e6f)
                bucket.draw.add(metrics.getMetric(FrameMetrics.DRAW_DURATION) / 1e6f)
                bucket.wait.add(metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION) / 1e6f)
                bucket.anim.add(metrics.getMetric(FrameMetrics.ANIMATION_DURATION) / 1e6f)
                bucket.sync.add(metrics.getMetric(FrameMetrics.SYNC_DURATION) / 1e6f)
                bucket.issue.add(metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) / 1e6f)
                bucket.swap.add(metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION) / 1e6f)
                if (Build.VERSION.SDK_INT >= 31) {
                    bucket.gpu.add(metrics.getMetric(FrameMetrics.GPU_DURATION) / 1e6f)
                }
            }
        }
        frameListener = listener
        window = activity.window
        try {
            activity.window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            header.append("Frame metrics could not be started: ${e.message}\n")
        }

        val app = activity.applicationContext
        buildHeader(app)
        sampler = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch { sampleLoop(app) }
    }

    /** Starts a new group of numbers (one per test step). */
    fun mark(name: String) {
        val bucket = Bucket(name)
        buckets.add(bucket)
        current = bucket
    }

    /** Stops counting into a step (the waiting time between steps is not measured). */
    fun pause() {
        current = null
    }

    fun stop() {
        running = false
        sampler?.cancel()
        sampler = null
        try {
            frameListener?.let { window?.removeOnFrameMetricsAvailableListener(it) }
        } catch (e: Exception) {
            // The window is already gone.
        }
        frameListener = null
        window = null
    }

    private fun read(path: String): String? = try {
        File(path).readText().trim().takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    private fun mhz(kHz: String?): String = kHz?.toLongOrNull()?.let { "${it / 1000}" } ?: "?"

    private val gpuFiles = ArrayList<Pair<String, String>>()

    private fun buildHeader(context: Context) {
        val cores = Runtime.getRuntime().availableProcessors()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        header.append("CPU cores: $cores | power saver on: ${pm.isPowerSaveMode}")
        header.append(" | governor cpu0: ${read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor") ?: "not readable"}\n")

        val max = StringBuilder()
        for (i in 0 until cores) {
            max.append("c$i=").append(mhz(read("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq"))).append(' ')
        }
        header.append("CPU max clocks MHz: $max\n")

        gpuFiles.clear()
        val fixed = listOf(
            "gpu clock" to "/sys/class/kgsl/kgsl-3d0/gpuclk",
            "gpu busy %" to "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "gpu clock" to "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq",
            "gpu busy" to "/sys/kernel/gpu/gpu_busy",
            "gpu clock" to "/sys/kernel/gpu/gpu_clock"
        )
        fixed.forEach { if (read(it.second) != null) gpuFiles.add(it) }
        try {
            File("/sys/class/devfreq").listFiles()?.forEach { dir ->
                val n = dir.name.lowercase(Locale.US)
                if (n.contains("gpu") || n.contains("mali") || n.contains("kgsl") || n.contains("g3d")) {
                    val file = File(dir, "cur_freq").path
                    if (read(file) != null) {
                        gpuFiles.add("gpu clock ${dir.name}" to file)
                    }
                }
            }
        } catch (e: Exception) {
            // Not readable.
        }

        if (gpuFiles.isEmpty()) {
            header.append("GPU clock/load: not readable by apps on this phone (normal). Use the GPU time per frame below.\n")
        } else {
            header.append("GPU sources readable: ${gpuFiles.joinToString { it.first }}\n")
        }
        header.append("CPU load of the whole phone is hidden from apps since Android 8, so the log shows this app's CPU use.\n")
    }

    private fun thermalName(status: Int) = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "?"
    }

    private suspend fun sampleLoop(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val cores = Runtime.getRuntime().availableProcessors()
        val started = SystemClock.uptimeMillis()
        var lastWall = started
        var lastCpu = Process.getElapsedCpuTime()
        while (running) {
            delay(1000)
            val now = SystemClock.uptimeMillis()
            val wall = (now - lastWall).coerceAtLeast(1)
            val cpu = Process.getElapsedCpuTime()
            val appCpu = ((cpu - lastCpu) * 100f / wall).toInt()
            val fps = frames.getAndSet(0) * 1000f / wall
            lastWall = now
            lastCpu = cpu

            val thermal = if (Build.VERSION.SDK_INT >= 29) thermalName(pm.currentThermalStatus) else "n/a"
            val headroom = if (Build.VERSION.SDK_INT >= 30) {
                val h = pm.getThermalHeadroom(0)
                if (h.isNaN()) "n/a" else String.format(Locale.US, "%.2f", h)
            } else {
                "n/a"
            }
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val tempText = if (temp >= 0) String.format(Locale.US, "%.1fC", temp / 10f) else "n/a"

            val clocks = StringBuilder()
            for (i in 0 until cores) {
                clocks.append(mhz(read("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq"))).append(' ')
            }
            val gpu = StringBuilder()
            gpuFiles.forEach { gpu.append(it.first).append('=').append(read(it.second)).append("  ") }

            val line = String.format(
                Locale.US, "t=%ds | %s | main fps %.0f | app cpu %d%% of one core | thermal %s headroom %s | battery %s | cpu MHz %s%s",
                (now - started) / 1000, current?.name ?: "waiting", fps, appCpu, thermal, headroom, tempText, clocks.toString().trim(),
                if (gpu.isEmpty()) "" else " | $gpu"
            )
            synchronized(systemLog) { systemLog.append(line).append('\n') }
        }
    }

    private fun avg(list: List<Float>) = if (list.isEmpty()) 0f else list.sum() / list.size

    private fun pct95(list: List<Float>): Float {
        if (list.isEmpty()) {
            return 0f
        }
        val sorted = list.sorted()
        return sorted[((sorted.size - 1) * 0.95f).toInt()]
    }

    private fun f1(x: Float) = String.format(Locale.US, "%.1f", x)

    fun report(): String {
        val out = StringBuilder()
        out.append(header)
        out.append(String.format(Locale.US, "Frame budget at this refresh rate: %.1f ms\n\n", vsyncMs))
        out.append("FRAMES PER STEP\n")
        out.append("(main fps = how often the main thread got a frame; drawn = frames the phone really drew; all times in ms)\n")
        buckets.forEach { b ->
            val seconds = b.gaps.sum()
            val fps = if (seconds > 0f) b.gaps.size * 1000f / seconds else 0f
            val janky = b.gaps.count { it > vsyncMs * 1.5f }
            val over = b.total.count { it > vsyncMs }
            out.append("${b.name}\n")
            out.append("  main: fps ${f1(fps)}, worst gap ${f1(b.gaps.maxOrNull() ?: 0f)}, p95 gap ${f1(pct95(b.gaps))}, janky $janky of ${b.gaps.size}\n")
            out.append("  drawn: ${b.total.size} frames, total avg ${f1(avg(b.total))} p95 ${f1(pct95(b.total))} max ${f1(b.total.maxOrNull() ?: 0f)}")
            out.append(", layout avg ${f1(avg(b.layout))}, draw avg ${f1(avg(b.draw))}, over budget $over")
            if (b.gpu.isNotEmpty()) {
                out.append(", GPU avg ${f1(avg(b.gpu))} p95 ${f1(pct95(b.gpu))} max ${f1(b.gpu.maxOrNull() ?: 0f)}")
            } else {
                out.append(", GPU time n/a (needs Android 12)")
            }
            out.append('\n')
            out.append("  stages avg: wait ${f1(avg(b.wait))}, animation ${f1(avg(b.anim))}, sync ${f1(avg(b.sync))}, issue ${f1(avg(b.issue))}, swap ${f1(avg(b.swap))}, worst wait ${f1(b.wait.maxOrNull() ?: 0f)}\n")
        }

        out.append("\nSYSTEM LOG (once per second)\n")
        synchronized(systemLog) { out.append(systemLog) }
        return out.toString()
    }
}
