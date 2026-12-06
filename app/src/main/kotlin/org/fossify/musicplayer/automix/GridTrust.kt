package org.fossify.musicplayer.automix

import kotlin.math.abs

/**
 * Decides whether a track's beat grid can be relied on to line two songs up.
 *
 * A wrong grid is worse than none: the planner would beat-match on it and the mix would drift. But a
 * grid can be wrong in one section and fine in another (a breakdown, a double-time passage), and a
 * handover only touches a few bars. So there are two questions:
 *
 * - [check]: is the grid sound overall? It must exist and agree with the independent tempo analyzer.
 * - [checkWindow]: are the beats steady, and at the grid's tempo, in the stretch a handover will use?
 *
 * Only the second decides whether to beat-match.
 */
object GridTrust {

    class Verdict(val trusted: Boolean, val reason: String)

    private const val TEMPO_TOLERANCE = 0.03
    private const val WINDOW_TEMPO_TOLERANCE = 0.04
    private const val WINDOW_STEADY_TOLERANCE = 0.12
    private const val WINDOW_MIN_STEADY_SHARE = 0.9
    private const val WINDOW_MIN_BEATS = 8
    private const val MIN_BEATS = 16

    fun check(analysis: AutomixAnalysis): Verdict {
        val grid = analysis.grid ?: return Verdict(false, "no beat grid")
        val beats = grid.beats
        if (beats.size < MIN_BEATS) return Verdict(false, "only ${beats.size} beats")

        val tempo = analysis.features?.bpm?.takeIf { it > 0 }
        if (tempo != null) {
            val ratio = grid.bpm / tempo
            // The two analyzers may legitimately pick a tempo and its half or double.
            if (listOf(1.0, 2.0, 0.5).none { abs(ratio / it - 1) <= TEMPO_TOLERANCE }) {
                return Verdict(false, "grid %.1f BPM disagrees with the tempo analyzer's %.1f".format(grid.bpm, tempo))
            }
        }

        // Informational: how the grid behaves over the whole track.
        val implied = 60.0 * (beats.size - 1) / (beats.last() - beats.first())
        val intervals = beats.zipWithNext { a, b -> b - a }
        val median = intervals.sorted()[intervals.size / 2]
        val steady = intervals.count { abs(it / median - 1) <= WINDOW_STEADY_TOLERANCE }.toDouble() / intervals.size
        return Verdict(
            true,
            "%.1f BPM, beats average %.1f, %.0f%% regular overall".format(grid.bpm, implied, steady * 100)
        )
    }

    /** Judges the beats between [from] and [to] seconds, which is where a handover will actually sit. */
    fun checkWindow(analysis: AutomixAnalysis, from: Double, to: Double): Verdict {
        val grid = analysis.grid ?: return Verdict(false, "no beat grid")
        val inside = grid.beats.filter { it in from..to }
        if (inside.size < WINDOW_MIN_BEATS) {
            return Verdict(false, "only %d beats between %.0f s and %.0f s".format(inside.size, from, to))
        }
        val intervals = inside.zipWithNext { a, b -> b - a }
        val median = intervals.sorted()[intervals.size / 2]
        val local = 60.0 / median
        if (abs(local / grid.bpm - 1) > WINDOW_TEMPO_TOLERANCE) {
            return Verdict(false, "%.0f-%.0f s runs at %.1f BPM, grid says %.1f".format(from, to, local, grid.bpm))
        }
        val steady = intervals.count { abs(it / median - 1) <= WINDOW_STEADY_TOLERANCE }.toDouble() / intervals.size
        if (steady < WINDOW_MIN_STEADY_SHARE) {
            return Verdict(false, "%.0f-%.0f s has uneven beats (%.0f%% regular)".format(from, to, steady * 100))
        }
        return Verdict(true, "%.0f-%.0f s steady (%.1f BPM, %.0f%% regular)".format(from, to, local, steady * 100))
    }
}
