package org.fossify.musicplayer.automix

/**
 * What the crossfade is doing right now, for the crossfade test screen to show and check.
 * Written by the playback service, read from the UI; plain fields are enough for that.
 */
object AutomixLive {
    @Volatile var phase = "idle"
    @Volatile var outgoing = 1f
    @Volatile var incoming = 0f

    @Volatile var started = 0
    @Volatile var finished = 0
    @Volatile var cancelled = 0
    @Volatile var lastCancel = ""

    @Volatile var beatMatched = false
    @Volatile var ramping = false
    @Volatile var rampAt = 0L
    @Volatile var phaseErrorMs = 0.0

    // For the player screen: where the blend sits on the song, and how far along it is.
    @Volatile var markMediaId = ""
    @Volatile var markStartMs = 0L
    @Volatile var markEndMs = 0L
    @Volatile var rampProgress = 0f
    @Volatile var rampMs = 0L
    @Volatile var swapped = false
    @Volatile var fromId = ""
    @Volatile var toId = ""
}
