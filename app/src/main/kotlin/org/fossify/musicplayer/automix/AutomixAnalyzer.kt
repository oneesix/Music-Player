package org.fossify.musicplayer.automix

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import org.fossify.musicplayer.helpers.AUTOMIX_EFFICIENT
import org.fossify.musicplayer.helpers.AUTOMIX_PERFORMANCE_MODE
import org.fossify.musicplayer.helpers.AutomixModels
import org.json.JSONObject
import java.util.concurrent.CancellationException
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

        val source = LocalAudioSource.open(context.contentResolver, uri)
        if (source == null) AnalysisLog.note("Random-access open failed; will use the URI directly")
        try {
            val duration = source?.let { AudioDecoder.containerDurationSeconds(it) }
            AnalysisLog.note("Container duration: $duration s")
            val end = min(duration ?: maxSeconds, maxSeconds)
            var decoded = source?.let { AudioDecoder.decodeRegion(it, 0.0, end, abort) }
            if (decoded == null && !abort()) {
                AnalysisLog.note("Decoding through the data source failed; trying the URI directly")
                decoded = AudioDecoder.decodeRegion(context, uri, 0.0, end, abort)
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
        } finally {
            runCatching { source?.close() }
        }
    }
}
