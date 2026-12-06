package org.fossify.musicplayer.automix

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Chooses how one track hands over to the next, from the two tracks' saved analyses.
 *
 * Deliberately conservative: it only beat-matches when both beat grids are trusted ([GridTrust]) and
 * the tempos are close enough to stretch without sounding odd. Otherwise it plans a plain crossfade.
 * Times are seconds into each track.
 */
object AutomixPlanner {

    enum class Tier { BEAT_MATCHED, CROSSFADE }

    class Plan(
        val tier: Tier,
        /** Where in the outgoing track the blend begins. */
        val outgoingStartSeconds: Double,
        /** Where in the incoming track it enters. */
        val incomingStartSeconds: Double,
        val overlapSeconds: Double,
        val bars: Int,
        /** Playback rate the incoming track needs to match the outgoing tempo (1.0 when unchanged). */
        val incomingSpeed: Double,
        val notes: List<String>,
    ) {
        fun describe(): String = buildString {
            append("Plan: $tier")
            if (bars > 0) append(", $bars bars")
            append(", %.1f s overlap, leave at %.1f s, enter at %.1f s".format(overlapSeconds, outgoingStartSeconds, incomingStartSeconds))
            if (tier == Tier.BEAT_MATCHED) append(", incoming speed %.3fx".format(incomingSpeed))
            if (notes.isNotEmpty()) append(" | ").append(notes.joinToString("; "))
        }
    }

    private const val CROSSFADE_SECONDS = 6.0
    private const val BEATS_PER_BAR = 4
    private const val MAX_SPEED_CHANGE_LONG = 0.08
    private const val MAX_SPEED_CHANGE_SHORT = 0.12

    fun plan(outgoing: AutomixAnalysis, incoming: AutomixAnalysis): Plan {
        val notes = mutableListOf<String>()
        val outTrust = GridTrust.check(outgoing)
        val inTrust = GridTrust.check(incoming)
        notes += "outgoing grid " + (if (outTrust.trusted) "trusted" else "not trusted") + " (${outTrust.reason})"
        notes += "incoming grid " + (if (inTrust.trusted) "trusted" else "not trusted") + " (${inTrust.reason})"

        if (outTrust.trusted && inTrust.trusted) {
            beatMatched(outgoing, incoming, notes)?.let { return it }
        }
        return crossfade(outgoing, incoming, notes)
    }

    private fun beatMatched(out: AutomixAnalysis, inn: AutomixAnalysis, notes: MutableList<String>): Plan? {
        val outGrid = out.grid ?: return null
        val inGrid = inn.grid ?: return null
        val outBpm = outGrid.bpm

        // Compare against the incoming tempo and its half and double, and take the closest.
        val inBpm = listOf(inGrid.bpm, inGrid.bpm * 2, inGrid.bpm / 2).minBy { abs(ln(outBpm / it)) }
        val speed = outBpm / inBpm
        val change = abs(speed - 1)
        val barOptions = when {
            change <= MAX_SPEED_CHANGE_LONG -> listOf(8, 4, 2)
            change <= MAX_SPEED_CHANGE_SHORT -> listOf(4, 2)
            else -> {
                notes += "tempos %.1f and %.1f are too far apart to match".format(outBpm, inBpm)
                return null
            }
        }

        val contentEnd = out.features?.contentEndTime?.takeIf { it > 0 } ?: out.durationSeconds
        for (bars in barOptions) {
            val overlap = bars * BEATS_PER_BAR * 60.0 / outBpm
            val hint = out.features?.mixOutTime?.takeIf { it > 0 } ?: (contentEnd - overlap)
            val exit = outGrid.downbeats
                .filter { it >= out.durationSeconds * 0.4 && it + overlap <= contentEnd + 0.5 }
                .minByOrNull { abs(it - hint) }
            if (exit != null) {
                return Plan(Tier.BEAT_MATCHED, exit, entryPoint(inn), overlap, bars, speed, notes)
            }
        }
        notes += "no downbeat leaves room for the overlap"
        return null
    }

    private fun entryPoint(inn: AutomixAnalysis): Double {
        val features = inn.features
        val hint = max(features?.mixInTime ?: 0.0, features?.audibleStartTime ?: 0.0)
        val downbeats = inn.grid?.downbeats.orEmpty()
        return downbeats.firstOrNull { it >= hint - 0.05 } ?: downbeats.firstOrNull() ?: hint
    }

    private fun crossfade(out: AutomixAnalysis, inn: AutomixAnalysis, notes: MutableList<String>): Plan {
        val overlap = min(CROSSFADE_SECONDS, min(out.durationSeconds, inn.durationSeconds) / 4)
        val contentEnd = out.features?.contentEndTime?.takeIf { it > 0 } ?: out.durationSeconds
        val start = max(contentEnd - overlap, 0.0)
        val enter = inn.features?.audibleStartTime?.takeIf { it > 0 } ?: 0.0
        return Plan(Tier.CROSSFADE, start, enter, overlap, 0, 1.0, notes)
    }
}
