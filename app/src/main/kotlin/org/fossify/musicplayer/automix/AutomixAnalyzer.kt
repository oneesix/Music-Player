package org.fossify.musicplayer.automix

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import org.fossify.musicplayer.helpers.AUTOMIX_EFFICIENT
import org.fossify.musicplayer.helpers.AUTOMIX_PERFORMANCE_MODE
import org.fossify.musicplayer.helpers.AutomixModels
import kotlin.math.min

/**
 * Whole-track analysis of a local file: tempo, key and structure from the native analyzer, plus a
 * beat and downbeat grid from the Beat This! model.
 *
 * Blocking and heavy, so call it from a background thread. Nothing here is saved yet; it is the
 * foundation the transition planner will read.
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

    /** Throws [IllegalStateException] with a readable reason when the track cannot be analysed. */
    fun analyze(
        context: Context,
        uri: Uri,
        threads: Int,
        abort: () -> Boolean = { false },
    ): Report {
        val started = SystemClock.elapsedRealtime()
        AnalysisLog.clear()
        AnalysisLog.note("Analysing $uri with $threads thread(s)")
        check(NativeAnalysisLibrary.available) { "The analysis library did not load" }
        check(AutomixModels.isReady(context)) { "The Automix model is not downloaded" }

        val source = LocalAudioSource.open(context.contentResolver, uri)
        if (source == null) AnalysisLog.note("Random-access open failed; will use the URI directly")
        try {
            val duration = source?.let { AudioDecoder.containerDurationSeconds(it) }
            AnalysisLog.note("Container duration: $duration s")
            val end = min(duration ?: MAX_SECONDS, MAX_SECONDS)
            var decoded = source?.let { AudioDecoder.decodeRegion(it, 0.0, end, abort) }
            if (decoded == null) {
                AnalysisLog.note("Decoding through the data source failed; trying the URI directly")
                decoded = AudioDecoder.decodeRegion(context, uri, 0.0, end, abort)
            }
            if (decoded == null) {
                AutomixDebug.describe(context, uri)
                error("Could not decode the audio")
            }
            val (pcm, offset) = decoded
            val total = duration ?: (pcm.samples.size / pcm.sampleRate)
            AnalysisLog.note("Decoded ${pcm.samples.size} samples at ${pcm.sampleRate} Hz")

            val featureRate = TrackFeatures.sampleRate
            val low = TrackFeatures.resample(pcm.samples, pcm.sampleRate, featureRate)
                ?: error("Could not resample the audio")
            val features = TrackFeatures.analyze(low, low.size / featureRate)
            AnalysisLog.note("Features: ${features?.let { "bpm ${it.bpm}, key ${it.key}" } ?: "none"}")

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
            AnalysisLog.note("Beat grid: ${grid?.let { "${it.beats.size} beats, bpm ${it.bpm}" } ?: "none"}")
            if (features == null && grid == null) error("The analyzer returned no result")

            return Report(
                durationSeconds = total,
                analysedSeconds = min(total, end),
                bpm = features?.bpm?.takeIf { it > 0 },
                gridBpm = grid?.bpm,
                beats = grid?.beats?.size ?: 0,
                downbeats = grid?.downbeats?.size ?: 0,
                key = features?.key.orEmpty(),
                vocalProbability = features?.vocalProbability,
                tookMs = SystemClock.elapsedRealtime() - started,
            )
        } finally {
            runCatching { source?.close() }
        }
    }
}
