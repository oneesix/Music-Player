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
        check(NativeAnalysisLibrary.available) { "The analysis library did not load" }
        check(AutomixModels.isReady(context)) { "The Automix model is not downloaded" }

        val source = LocalAudioSource.open(context.contentResolver, uri)
            ?: error("Could not open the file")
        source.use { data ->
            val duration = AudioDecoder.containerDurationSeconds(data) ?: MAX_SECONDS
            val end = min(duration, MAX_SECONDS)
            val (pcm, offset) = AudioDecoder.decodeRegion(data, 0.0, end, abort)
                ?: error("Could not decode the audio")

            val featureRate = TrackFeatures.sampleRate
            val low = TrackFeatures.resample(pcm.samples, pcm.sampleRate, featureRate)
                ?: error("Could not resample the audio")
            val features = TrackFeatures.analyze(low, low.size / featureRate)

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

            return Report(
                durationSeconds = duration,
                analysedSeconds = end,
                bpm = features?.bpm?.takeIf { it > 0 },
                gridBpm = grid?.bpm,
                beats = grid?.beats?.size ?: 0,
                downbeats = grid?.downbeats?.size ?: 0,
                key = features?.key.orEmpty(),
                vocalProbability = features?.vocalProbability,
                tookMs = SystemClock.elapsedRealtime() - started,
            )
        }
    }
}
