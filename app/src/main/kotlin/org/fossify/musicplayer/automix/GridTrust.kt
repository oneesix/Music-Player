package org.fossify.musicplayer.automix

import kotlin.math.abs

/**
 * Decides whether a track's beat grid can be relied on to line two songs up.
 *
 * A grid that is wrong is worse than none: the planner would beat-match on it and the mix would
 * drift. So a grid has to agree with itself (its beats really are spaced at its stated tempo), agree
 * with the independent tempo analyzer, and be steady. Anything else is marked untrusted and the
 * planner falls back to a plain crossfade.
 */
object GridTrust {

    class Verdict(val trusted: Boolean, val reason: String)

    private const val TEMPO_TOLERANCE = 0.03
    private const val STEADY_BEAT_TOLERANCE = 0.15
    private const val MIN_STEADY_SHARE = 0.85
    private const val MIN_BEATS = 16

    fun check(analysis: AutomixAnalysis): Verdict {
        val grid = analysis.grid ?: return Verdict(false, "no beat grid")
        val beats = grid.beats
        if (beats.size < MIN_BEATS) return Verdict(false, "only ${beats.size} beats")

        val implied = 60.0 * (beats.size - 1) / (beats.last() - beats.first())
        if (abs(implied / grid.bpm - 1) > TEMPO_TOLERANCE) {
            return Verdict(false, "beats average %.1f BPM but the grid says %.1f".format(implied, grid.bpm))
        }

        val tempo = analysis.features?.bpm?.takeIf { it > 0 }
        if (tempo != null) {
            val ratio = grid.bpm / tempo
            // The two analyzers may legitimately pick a tempo and its half or double.
            if (listOf(1.0, 2.0, 0.5).none { abs(ratio / it - 1) <= TEMPO_TOLERANCE }) {
                return Verdict(false, "grid %.1f BPM disagrees with the tempo analyzer's %.1f".format(grid.bpm, tempo))
            }
        }

        val intervals = beats.zipWithNext { a, b -> b - a }
        val median = intervals.sorted()[intervals.size / 2]
        val steady = intervals.count { abs(it / median - 1) <= STEADY_BEAT_TOLERANCE }.toDouble() / intervals.size
        if (steady < MIN_STEADY_SHARE) {
            return Verdict(false, "uneven beats (only %.0f%% regular)".format(steady * 100))
        }
        return Verdict(true, "%.1f BPM, %.0f%% regular".format(grid.bpm, steady * 100))
    }
}
