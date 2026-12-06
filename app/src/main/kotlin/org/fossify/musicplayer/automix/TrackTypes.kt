package org.fossify.musicplayer.automix

/** One point on an energy curve. [energy] is in whatever scale the analyzer chose. */
data class EnergySample(val time: Double, val energy: Double)

/**
 * A candidate point for a transition to enter or leave on. [score] is the analyzer's own
 * confidence; [type] is what it recognized.
 */
data class MixCandidate(val time: Double, val score: Double, val type: String)
