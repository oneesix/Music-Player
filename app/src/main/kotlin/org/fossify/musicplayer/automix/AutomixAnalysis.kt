package org.fossify.musicplayer.automix

/** Everything one analysis of a track produces. What the transition planner reads. */
class AutomixAnalysis(
    val durationSeconds: Double,
    val analysedSeconds: Double,
    val features: TrackFeatures.Features?,
    /** The native analyzer's own JSON, kept so it can be cached exactly as produced. */
    val featuresJson: String?,
    val grid: BeatTracker.Grid?,
    val tookMs: Long,
)
