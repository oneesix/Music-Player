package org.fossify.musicplayer.automix

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import androidx.media3.common.MediaItem
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AutomixModels
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Analyses the playing track and the one after it in the background, so a transition has what it
 * needs before it is due. Each track is analysed once and kept (see [AutomixAnalysisStore]).
 *
 * Polite by design: one track at a time, background thread priority, nothing while Battery Saver is
 * on, and anything that is no longer current or next is dropped.
 */
object AutomixPreparer {

    /** Memory guard: a longer track is analysed over its first part only, for now. */
    private const val MAX_SECONDS = 420.0

    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }.apply {
            name = "automix-prepare"
            isDaemon = true
        }
    }

    private val wanted: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
    private val queued: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var lastPlanned = ""

    /** Called whenever the queue position changes; cheap when there is nothing new to do. */
    fun update(context: Context, current: MediaItem?, next: MediaItem?) {
        val app = context.applicationContext
        if (!app.config.automixEnabled || !AutomixModels.isReady(app)) {
            wanted.clear()
            if (current != null) {
                AnalysisLog.decision(
                    if (!app.config.automixEnabled) "Analysis: not running, Automix is off" else "Analysis: not running, the Automix models are not downloaded",
                    "prep|off|${app.config.automixEnabled}"
                )
            }
            return
        }
        val uris = listOfNotNull(current, next)
            .mapNotNull { it.localConfiguration?.uri }
            .filter { it.scheme == "content" || it.scheme == "file" }
        wanted.clear()
        wanted.addAll(uris.map { it.toString() })
        for (uri in uris) {
            val key = uri.toString()
            if (key in failed || !queued.add(key)) continue
            executor.execute {
                try {
                    prepare(app, uri)
                } finally {
                    queued.remove(key)
                }
            }
        }
        if (uris.size == 2) {
            val from = uris[0]
            val to = uris[1]
            executor.execute { logPlan(app, from, to) }
        }
    }

    /** Writes the transition the planner would choose to the debug log, once both tracks are saved. */
    private fun logPlan(context: Context, from: Uri, to: Uri) {
        val pair = "$from -> $to"
        if (pair == lastPlanned) return
        val fromSize = AutomixAnalysisStore.fileSize(context, from)
        val toSize = AutomixAnalysisStore.fileSize(context, to)
        if (!AutomixAnalysisStore.exists(context, from, fromSize) || !AutomixAnalysisStore.exists(context, to, toSize)) return
        val outgoing = AutomixAnalysisStore.load(context, from, fromSize) ?: return
        val incoming = AutomixAnalysisStore.load(context, to, toSize) ?: return
        lastPlanned = pair
        AnalysisLog.note("$pair\n  " + AutomixPlanner.plan(outgoing, incoming).describe())
    }

    private fun name(uri: Uri): String = uri.lastPathSegment ?: uri.toString()

    private fun prepare(context: Context, uri: Uri) {
        val key = uri.toString()
        if (key !in wanted) return
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (power.isPowerSaveMode) {
            AnalysisLog.decision("Analysis: ${name(uri)} not analysed, Battery Saver is on", "prep|$key|saver")
            return
        }
        val size = AutomixAnalysisStore.fileSize(context, uri)
        if (size <= 0) {
            failed.add(key)
            AnalysisLog.decision("Analysis: ${name(uri)} cannot be opened (size $size), it will not be retried until the app restarts", "prep|$key|size")
            return
        }
        if (AutomixAnalysisStore.exists(context, uri, size)) return
        try {
            val result = AutomixAnalyzer.computeAndStore(
                context = context,
                uri = uri,
                size = size,
                threads = AutomixAnalyzer.threadsFor(context.config.automixPerformance),
                maxSeconds = MAX_SECONDS,
                abort = { key !in wanted || !context.config.automixEnabled },
            )
            if (result.fresh) AnalysisLog.note("Prepared $uri in ${result.analysis.tookMs} ms")
            val a = result.analysis
            val part = if (a.analysedSeconds + 1.0 < a.durationSeconds) {
                ", only the first %.0f s of %.0f s (a long song cannot be blended out of)".format(a.analysedSeconds, a.durationSeconds)
            } else {
                ""
            }
            if (result.fresh) AnalysisLog.decision("Analysis: ${name(uri)} ready in ${a.tookMs} ms$part", "prep|$key|ready")
        } catch (e: CancellationException) {
            AnalysisLog.note("Dropped $uri: no longer needed")
            AnalysisLog.decision("Analysis: ${name(uri)} dropped before it finished (no longer current or next)", "prep|$key|dropped")
        } catch (e: Throwable) {
            AnalysisLog.warn("Could not prepare $uri", e)
            failed.add(key)
            AnalysisLog.decision("Analysis: ${name(uri)} FAILED (${e.javaClass.simpleName}: ${e.message}), it will not be retried until the app restarts", "prep|$key|failed")
        }
    }
}
