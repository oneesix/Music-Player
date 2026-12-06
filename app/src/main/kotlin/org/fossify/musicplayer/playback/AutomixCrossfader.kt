@file:UnstableApi

package org.fossify.musicplayer.playback

import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixAnalysisStore
import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.automix.AutomixPlanner
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.currentMediaItems
import org.fossify.musicplayer.extensions.shuffledMediaItemsIndices
import org.fossify.musicplayer.playback.player.SimpleMusicPlayer
import org.fossify.musicplayer.playback.player.createStandbyPlayer
import org.fossify.musicplayer.playback.player.updatePlaybackState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays an equal-power crossfade between two queue items when Automix is on.
 *
 * Two decks (ExoPlayers) take turns being the session's player, the way BitChord's crossfade
 * controller works:
 *
 * 1. Shortly before the leave point the standby deck gets the same queue, positioned on the next
 *    song's entry point, and buffers silently.
 * 2. At the leave point the standby starts at volume 0 and the two are faded against each other.
 *    The ending song never leaves its own deck, so nothing about it is interrupted.
 * 3. About halfway the roles swap: the media session, the listener, audio focus and the equalizer
 *    move to the new deck. The old deck keeps fading out, then is released.
 *
 * Anything unexpected (a seek, a skip, a stop, a missing analysis, a deck that will not start)
 * ends the blend and leaves normal gapless playback in charge. All of it runs on the main thread.
 * Design after BitChord's CrossfadeController and StableSessionPlayer (Apache-2.0).
 */
class AutomixCrossfader(private val service: PlaybackService) {

    private enum class State { IDLE, ARMED, FADING }

    private class Entry(val key: String, val plan: AutomixPlanner.Plan?)

    private val app = service.applicationContext
    private val handler = Handler(Looper.getMainLooper())

    /** The deck the session (and so the listener) currently uses. */
    private val active: SimpleMusicPlayer get() = service.player

    private var state = State.IDLE
    private var tickScheduled = false

    // The plan for the current -> next pair, loaded off the main thread.
    private var entry: Entry? = null
    private var planning = false
    private var lastPlanTry = 0L
    private var blockedKey: String? = null
    private var blockedBelowMs = 0L

    // What the running blend works with.
    private var outgoing: SimpleMusicPlayer? = null
    private var incoming: SimpleMusicPlayer? = null
    private var standbyEqualizer: Equalizer? = null
    private var standbyFailed = false
    private var swapped = false
    private var key = ""
    private var outgoingId = ""
    private var incomingId = ""
    private var plan: AutomixPlanner.Plan? = null
    private var leaveMs = 0L
    private var enterMs = 0L
    private var armedAt = 0L
    private var baseSpeed = 1f

    private var fadeStartAt = 0L
    private var lastTickAt = 0L
    private var lastWatchAt = 0L
    private var rampStarted = false
    private var progressMs = 0.0
    private var rampMs = 1.0
    private var outPos0 = 0L
    private var inPos0 = 0L

    private var listened: Player = service.player

    private val tickRunnable = Runnable {
        tickScheduled = false
        tick()
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = kick()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = kick()
    }

    init {
        listened.addListener(listener)
        kick()
    }

    fun release() {
        handler.removeCallbacks(tickRunnable)
        tickScheduled = false
        listened.removeListener(listener)
        if (state != State.IDLE) abort("service closing", block = false)
    }

    private fun kick() {
        if (!tickScheduled) {
            tickScheduled = true
            handler.post(tickRunnable)
        }
    }

    private fun tick() {
        if (!app.config.automixEnabled) {
            if (state != State.IDLE) abort("Automix was turned off", block = false)
            return
        }
        if (state != State.IDLE && active.playbackState == Player.STATE_IDLE) {
            abort("playback stopped", block = false)
            return
        }
        when (state) {
            State.IDLE -> idle()
            State.ARMED -> armed()
            State.FADING -> fading()
        }
        if (state != State.IDLE || active.isPlaying) {
            val delay = when (state) {
                State.FADING -> FADE_TICK_MS
                State.ARMED -> ARMED_TICK_MS
                State.IDLE -> IDLE_TICK_MS
            }
            tickScheduled = true
            handler.postDelayed(tickRunnable, delay)
        }
    }

    // ---- Waiting for the leave point ----

    private fun idle() {
        val player = active
        if (!player.isPlaying || player.repeatMode == Player.REPEAT_MODE_ONE) return
        val current = player.currentMediaItem ?: return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex == player.currentMediaItemIndex) return
        val next = player.getMediaItemAt(nextIndex)
        if (next.mediaId == current.mediaId) return
        val pairKey = current.mediaId + ">" + next.mediaId
        if (pairKey == blockedKey) {
            if (player.currentPosition < blockedBelowMs) blockedKey = null else return
        }
        val found = planFor(current, next, pairKey) ?: return

        val duration = player.duration
        if (duration == C.TIME_UNSET || duration < MIN_TRACK_MS) return
        val overlapMs = (found.overlapSeconds * 1000).toLong()
        if (overlapMs < MIN_OVERLAP_MS) return
        val leave = min((found.outgoingStartSeconds * 1000).toLong(), duration - overlapMs - 200L)
        if (leave < MIN_LEAVE_MS) return
        val position = player.currentPosition
        if (position < leave - ARM_LEAD_MS || position > leave + 1000L) return
        arm(player, current, next, pairKey, found, leave)
    }

    /** The plan for this pair if it is known; otherwise starts loading it and returns null. */
    private fun planFor(current: MediaItem, next: MediaItem, pairKey: String): AutomixPlanner.Plan? {
        val known = entry
        val now = SystemClock.uptimeMillis()
        if (known != null && known.key == pairKey && (known.plan != null || now - lastPlanTry < PLAN_RETRY_MS)) {
            return known.plan
        }
        if (planning) return null
        val from = current.localConfiguration?.uri ?: return null
        val to = next.localConfiguration?.uri ?: return null
        planning = true
        lastPlanTry = now
        ensureBackgroundThread {
            val result = runCatching {
                val fromSize = AutomixAnalysisStore.fileSize(app, from)
                val toSize = AutomixAnalysisStore.fileSize(app, to)
                val outgoingAnalysis = AutomixAnalysisStore.load(app, from, fromSize)
                val incomingAnalysis = AutomixAnalysisStore.load(app, to, toSize)
                when {
                    outgoingAnalysis == null || incomingAnalysis == null -> null
                    // A track analysed only in part has no usable end.
                    outgoingAnalysis.analysedSeconds + 1.0 < outgoingAnalysis.durationSeconds -> null
                    else -> AutomixPlanner.plainCrossfade(outgoingAnalysis, incomingAnalysis)
                }
            }.getOrNull()
            handler.post {
                planning = false
                entry = Entry(pairKey, result)
                kick()
            }
        }
        return null
    }

    // ---- The standby deck gets ready ----

    @Suppress("DEPRECATION")
    private fun arm(out: SimpleMusicPlayer, current: MediaItem, next: MediaItem, pairKey: String, found: AutomixPlanner.Plan, leave: Long) {
        val into = runCatching { service.createStandbyPlayer() }.getOrNull()
        if (into == null) {
            blockedKey = pairKey
            blockedBelowMs = leave - ARM_LEAD_MS - 1500L
            return
        }
        key = pairKey
        outgoingId = current.mediaId
        incomingId = next.mediaId
        plan = found
        leaveMs = leave
        enterMs = max((found.incomingStartSeconds * 1000).toLong(), 0L)
        baseSpeed = out.playbackParameters.speed
        armedAt = SystemClock.uptimeMillis()
        standbyFailed = false
        swapped = false
        outgoing = out
        incoming = into
        into.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                standbyFailed = true
            }
        })
        into.volume = 0f
        into.setPlaybackSpeed(baseSpeed)
        into.repeatMode = out.repeatMode
        into.setMediaItems(out.currentMediaItems, out.nextMediaItemIndex, enterMs)
        into.shuffleModeEnabled = out.shuffleModeEnabled
        if (out.shuffleModeEnabled) {
            into.setShuffleIndices(out.shuffledMediaItemsIndices.toIntArray())
        }
        into.playWhenReady = false
        into.prepare()
        standbyEqualizer = SimpleEqualizer.mirrorTo(into.audioSessionId)
        state = State.ARMED
        AutomixLive.phase = "armed"
        AnalysisLog.note("Blend armed: ${current.mediaId} -> ${next.mediaId}, leave at $leaveMs ms, enter at $enterMs ms")
    }

    private fun armed() {
        val into = incoming ?: return abort("no second deck", block = true)
        val out = active
        if (out.currentMediaItem?.mediaId != outgoingId) return abort("the song changed", block = false)
        if (standbyFailed) return abort("the second deck failed", block = true)
        if (!out.isPlaying) return

        val position = out.currentPosition
        if (position < leaveMs - ARM_LEAD_MS - 1500L) return abort("seeked back", block = false)
        if (position > leaveMs + 2500L) return abort("missed the leave point", block = true)
        if (into.playbackState != Player.STATE_READY) {
            if (SystemClock.uptimeMillis() - armedAt > READY_TIMEOUT_MS) {
                abort("the second deck was not ready in time", block = true)
            }
            return
        }
        if (position >= leaveMs) startFade(into)
    }

    // ---- The blend ----

    private fun startFade(into: SimpleMusicPlayer) {
        into.volume = 0f
        into.playWhenReady = true
        state = State.FADING
        fadeStartAt = SystemClock.uptimeMillis()
        lastTickAt = fadeStartAt
        rampStarted = false
        progressMs = 0.0
        AutomixLive.phase = "fading"
        AutomixLive.outgoing = 1f
        AutomixLive.incoming = 0f
        AutomixLive.started++
        AnalysisLog.note("Blend started: second deck starts the new song at $enterMs ms, old song at ${active.currentPosition} ms")
    }

    private fun fading() {
        val out = outgoing ?: return abort("lost the old deck", block = false)
        val into = incoming ?: return abort("lost the new deck", block = false)
        val master = active
        val other = if (swapped) out else into
        val expectedId = if (swapped) incomingId else outgoingId
        if (master.currentMediaItem?.mediaId != expectedId) return abort("the song changed during the blend", block = false)
        val now = SystemClock.uptimeMillis()
        val dt = now - lastTickAt
        lastTickAt = now
        other.playWhenReady = master.playWhenReady
        if (now - fadeStartAt < WATCH_MS) watch(out, into, now)
        if (!master.playWhenReady) return

        if (!rampStarted) {
            if (into.playbackState == Player.STATE_READY && into.isPlaying) {
                rampStarted = true
                outPos0 = out.currentPosition
                inPos0 = into.currentPosition
                val speed = max(baseSpeed, 0.1f)
                val overlapWall = (plan?.overlapSeconds ?: 0.0) * 1000 / speed
                var ramp = max(overlapWall - (now - fadeStartAt), MIN_RAMP_MS)
                val outDuration = out.duration
                if (outDuration != C.TIME_UNSET) {
                    val left = (outDuration - out.currentPosition) / speed
                    ramp = min(ramp, max(left - 150.0, 500.0))
                }
                rampMs = ramp
            } else {
                if (now - fadeStartAt > INCOMING_START_TIMEOUT_MS) abort("the new song did not start", block = true)
                return
            }
        }

        if (master.isPlaying) progressMs += dt
        val expected = (if (swapped) inPos0 else outPos0) + progressMs * baseSpeed
        if (abs(master.currentPosition - expected) > POSITION_TOLERANCE_MS) {
            return abort("seek during the blend", block = false)
        }

        val p = (progressMs / rampMs).coerceIn(0.0, 1.0)
        out.volume = cos(p * PI / 2).toFloat()
        into.volume = sin(p * PI / 2).toFloat()
        AutomixLive.outgoing = out.volume
        AutomixLive.incoming = into.volume
        if (!swapped && p >= SWAP_AT) swapRoles()
        if (p >= 1.0 || out.playbackState == Player.STATE_ENDED) finish()
    }

    /** The new deck becomes the one the session, the listener, audio focus and the equalizer use. */
    private fun swapRoles() {
        val old = outgoing ?: return
        val new = incoming ?: return
        old.removeListener(service.playerListener)
        listened.removeListener(listener)
        new.setSessionRole(true)
        old.setSessionRole(false)
        old.holdAtEnd()
        service.player = new
        service.mediaSession.setPlayer(new)
        new.addListener(service.playerListener)
        new.addListener(listener)
        listened = new
        val copy = standbyEqualizer
        standbyEqualizer = null
        if (copy != null) SimpleEqualizer.adopt(copy) else SimpleEqualizer.setupEqualizer(app, new)
        swapped = true
        AnalysisLog.note("Blend: roles swapped, the new song is now the session's player")
        service.updatePlaybackState()
    }

    private fun finish() {
        if (!swapped) swapRoles()
        incoming?.volume = 1f
        runCatching { outgoing?.release() }
        clearBlend()
        blockedKey = null
        AutomixLive.finished++
        AutomixLive.phase = "idle"
        AnalysisLog.note("Blend finished")
    }

    private fun abort(reason: String, block: Boolean) {
        AnalysisLog.note("Blend cancelled: $reason")
        if (state == State.FADING) AutomixLive.cancelled++
        AutomixLive.lastCancel = reason
        AutomixLive.phase = "idle"
        if (swapped) {
            // The new deck is the session's player now; the old one is only fading out.
            runCatching { outgoing?.release() }
            incoming?.volume = 1f
        } else {
            runCatching { incoming?.release() }
            runCatching { standbyEqualizer?.release() }
            outgoing?.volume = 1f
        }
        clearBlend()
        if (block) {
            blockedKey = key
            blockedBelowMs = leaveMs - ARM_LEAD_MS - 1500L
        }
    }

    private fun clearBlend() {
        standbyEqualizer = null
        outgoing = null
        incoming = null
        swapped = false
        state = State.IDLE
    }

    /** Writes what both decks are doing to the log, a few times a second, around the start. */
    private fun watch(out: Player, into: Player, now: Long) {
        if (now - lastWatchAt < WATCH_EVERY_MS) return
        lastWatchAt = now
        AnalysisLog.note(
            "Blend watch +${now - fadeStartAt} ms: old deck state ${out.playbackState} playing ${out.isPlaying} pos ${out.currentPosition} vol %.2f".format(out.volume) +
                " | new deck state ${into.playbackState} playing ${into.isPlaying} pos ${into.currentPosition} vol %.2f".format(into.volume)
        )
    }

    private companion object {
        const val IDLE_TICK_MS = 250L
        const val ARMED_TICK_MS = 50L
        const val FADE_TICK_MS = 40L
        const val ARM_LEAD_MS = 6000L
        const val READY_TIMEOUT_MS = 5000L
        const val INCOMING_START_TIMEOUT_MS = 2500L
        const val POSITION_TOLERANCE_MS = 1200.0
        const val PLAN_RETRY_MS = 4000L
        const val MIN_TRACK_MS = 20_000L
        const val MIN_OVERLAP_MS = 1000L
        const val MIN_LEAVE_MS = 2000L
        const val MIN_RAMP_MS = 1000.0
        const val SWAP_AT = 0.5
        const val WATCH_MS = 1500L
        const val WATCH_EVERY_MS = 150L
    }
}
