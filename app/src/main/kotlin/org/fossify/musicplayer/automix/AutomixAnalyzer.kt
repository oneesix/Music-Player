package org.fossify.musicplayer.automix

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import org.fossify.musicplayer.helpers.AUTOMIX_EFFICIENT
import org.fossify.musicplayer.helpers.AUTOMIX_PERFORMANCE_MODE
import org.fossify.musicplayer.helpers.AutomixModels
import org.json.JSONObject
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.min

/**
 * Whole-track analysis of a local file: tempo, key and structure from the native analyzer, plus a
 * beat and downbeat grid from the Beat This! model.
 *
 * Blocking and heavy, so call it from a background thread. [AutomixPreparer] runs it ahead of time
 * and [AutomixAnalysisStore] keeps the result for the transition planner.
 */
object AutomixAnalyzer {

    /** Longest stretch decoded in one go; a longer track is analysed over its first part only. */
    private const val MAX_SECONDS = 600.0

    class Report(
        val durationSeconds: Double,
        val analysedSeconds: Double,
        val bpm: Double?,
        val gridBpm: Double?,
        val beats: Int,
        val downbeats: Int,
        val key: String,
        val vocalProbability: Double?,
        val tookMs: Long,
    )

    /** Only one analysis runs at a time, whoever asks: two at once just slow each other down. */
    private val gate = ReentrantLock()

    class Stored(val analysis: AutomixAnalysis, val fresh: Boolean)

    /**
     * The saved analysis of [uri] if there is one, otherwise a new one that is saved. Waits its turn
     * behind any analysis already running, then checks the store again, so a track that another caller
     * just finished is not analysed a second time. [size] is the file size; 0 or less skips the store.
     * Throws [CancellationException] when [abort] stops the wait or the analysis.
     */
    fun computeAndStore(
        context: Context,
        uri: Uri,
        size: Long,
        threads: Int,
        maxSeconds: Double,
        abort: () -> Boolean = { false },
    ): Stored {
        if (!gate.tryLock()) {
            AnalysisLog.note("Waiting for another analysis to finish before $uri")
            while (!gate.tryLock(250, TimeUnit.MILLISECONDS)) {
                if (abort()) throw CancellationException("Analysis cancelled")
            }
        }
        try {
            if (size > 0) {
                AutomixAnalysisStore.load(context, uri, size)?.let { return Stored(it, false) }
            }
            val analysis = compute(context, uri, threads, maxSeconds, resetLog = false, abort = abort)
            if (size > 0) AutomixAnalysisStore.save(context, uri, size, analysis)
            return Stored(analysis, true)
        } finally {
            gate.unlock()
        }
    }

    /** How many inference threads a performance setting allows. */
    fun threadsFor(performance: Int): Int = when (performance) {
        AUTOMIX_EFFICIENT -> 1
        AUTOMIX_PERFORMANCE_MODE -> 4
        else -> 2
    }

    /** The test row's view of an analysis. Throws [IllegalStateException] with a readable reason. */
    fun analyze(
        context: Context,
        uri: Uri,
        threads: Int,
        abort: () -> Boolean = { false },
    ): Report {
        val analysis = compute(context, uri, threads, MAX_SECONDS, resetLog = true, abort = abort)
        return Report(
            durationSeconds = analysis.durationSeconds,
            analysedSeconds = analysis.analysedSeconds,
            bpm = analysis.features?.bpm?.takeIf { it > 0 },
            gridBpm = analysis.grid?.bpm,
            beats = analysis.grid?.beats?.size ?: 0,
            downbeats = analysis.grid?.downbeats?.size ?: 0,
            key = analysis.features?.key.orEmpty(),
            vocalProbability = analysis.features?.vocalProbability,
            tookMs = analysis.tookMs,
        )
    }

    /**
     * Decodes and analyses up to [maxSeconds] of [uri]. Throws [IllegalStateException] with a readable
     * reason, or [CancellationException] when [abort] stopped it.
     */
    fun compute(
        context: Context,
        uri: Uri,
        threads: Int,
        maxSeconds: Double,
        resetLog: Boolean,
        abort: () -> Boolean = { false },
    ): AutomixAnalysis {
        val started = SystemClock.elapsedRealtime()
        if (resetLog) AnalysisLog.clear()
        AnalysisLog.note("Analysing $uri with $threads thread(s)")
        check(NativeAnalysisLibrary.available) { "The analysis library did not load" }
        check(AutomixModels.isReady(context)) { "The Automix model is not downloaded" }

        // Each use gets its own data source: an extractor that releases one closes it for the next.
        val duration = LocalAudioSource.open(context.contentResolver, uri)
            ?.use { AudioDecoder.containerDurationSeconds(it) }
        AnalysisLog.note("Container duration: $duration s")
        val end = min(duration ?: maxSeconds, maxSeconds)
        var decoded = AudioDecoder.decodeRegion(context, uri, 0.0, end, abort)
        if (decoded == null && !abort()) {
            AnalysisLog.note("Decoding from the URI failed; trying a random-access data source")
            decoded = LocalAudioSource.open(context.contentResolver, uri)
                ?.use { AudioDecoder.decodeRegion(it, 0.0, end, abort) }
        }
        if (decoded == null) {
            if (abort()) throw CancellationException("Analysis cancelled")
            AutomixDebug.describe(context, uri)
            error("Could not decode the audio")
        }
        val (pcm, offset) = decoded
        val decodedSeconds = pcm.samples.size / pcm.sampleRate
        val total = duration ?: decodedSeconds
        AnalysisLog.note("Decoded ${pcm.samples.size} samples at ${pcm.sampleRate} Hz = $decodedSeconds s")

        val featureRate = TrackFeatures.sampleRate
        val low = TrackFeatures.resample(pcm.samples, pcm.sampleRate, featureRate)
            ?: error("Could not resample the audio")
        val featuresJson = TrackFeatures.analyzeJson(low, low.size / featureRate)
        val features = featuresJson?.let { json ->
            runCatching { TrackFeatures.parse(JSONObject(json)) }.getOrNull()
        }
        AnalysisLog.note("Features: ${features?.let { "bpm ${it.bpm}, key ${it.key}" } ?: "none"}")
        if (abort()) throw CancellationException("Analysis cancelled")

        val melAudio = MelSpectrogram.resample(pcm.samples, pcm.sampleRate)
            ?: error("Could not resample the audio")
        val tracker = BeatTracker(
            modelPath = { AutomixModels.modelFile(context, AutomixModels.BEAT).absolutePath },
            inferenceThreads = { threads },
        )
        val grid = try {
            tracker.track(melAudio, offset)
        } finally {
            tracker.release()
        }
        AnalysisLog.note(
            "Beat grid: " + (grid?.let {
                "${it.beats.size} beats, bpm ${it.bpm}, first ${it.beats.first()} s, last ${it.beats.last()} s " +
                    "(audio is $decodedSeconds s)"
            } ?: "none")
        )
        if (features == null && grid == null) error("The analyzer returned no result")

        return AutomixAnalysis(
            durationSeconds = total,
            analysedSeconds = min(total, end),
            features = features,
            featuresJson = featuresJson,
            grid = grid,
            tookMs = SystemClock.elapsedRealtime() - started,
        )
    }
}
