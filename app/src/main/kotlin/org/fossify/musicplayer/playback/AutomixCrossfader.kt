@file:UnstableApi

package org.fossify.musicplayer.playback

import android.content.Context
import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.automix.AutomixAnalysisStore
import org.fossify.musicplayer.automix.AutomixPlanner
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.playback.player.AudioOnlyRenderersFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays an equal-power crossfade between two queue items when Automix is on.
 *
 * The app's own player stays the only player the queue, notification, widgets and sleep timer know.
 * A second, hidden player ("ghost") only ever plays the song that is ending:
 *
 * 1. A few seconds before the leave point, the ghost starts the same song, muted, and is nudged
 *    into step with the real player.
 * 2. At the leave point the ghost becomes audible and the real player jumps to the next song's
 *    entry point (muted). The listener hears one unbroken song, now coming from the ghost.
 * 3. The two are faded against each other, then the ghost is dropped.
 *
 * Anything unexpected (a seek, skip, pause-and-stop, a missing analysis, a ghost that will not sync)
 * ends the blend and leaves the normal gapless playback in charge. All of it runs on the player's
 * own thread.
 */
class AutomixCrossfader(context: Context, private val player: Player) {

    private enum class State { IDLE, ARMED, FADING }

    private class Entry(val key: String, val plan: AutomixPlanner.Plan?)

    private val app = context.applicationContext
    private val handler = Handler(player.applicationLooper)

    private var state = State.IDLE
    private var tickScheduled = false

    // The plan for the current -> next pair, loaded off the player thread.
    private var entry: Entry? = null
    private var planning = false
    private var lastPlanTry = 0L
    private var blockedKey: String? = null

    // What the running blend is working with.
    private var ghost: ExoPlayer? = null
    private var ghostEqualizer: Equalizer? = null
    private var ghostFailed = false
    private var key = ""
    private var outgoingId = ""
    private var incomingId = ""
    private var plan: AutomixPlanner.Plan? = null
    private var leaveMs = 0L
    private var enterMs = 0L
    private var armedAt = 0L
    private var baseSpeed = 1f
    private var lastSyncLogAt = 0L
    private var lastWatchAt = 0L
    private var handingOff = false
    private var handoffStartAt = 0L
    private var blockedBelowMs = 0L

    private var triggerAt = 0L
    private var lastTickAt = 0L
    private var rampStarted = false
    private var progressMs = 0.0
    private var rampMs = 1.0
    private var incomingStartPosition = 0L

    private val tickRunnable = Runnable {
        tickScheduled = false
        tick()
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = kick()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = kick()
    }

    init {
        player.addListener(listener)
        kick()
    }

    fun release() {
        handler.removeCallbacks(tickRunnable)
        tickScheduled = false
        player.removeListener(listener)
        if (state != State.IDLE) abort("service closing", block = false) else releaseGhost()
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
        if (state != State.IDLE && player.playbackState == Player.STATE_IDLE) {
            abort("playback stopped", block = false)
            return
        }
        when (state) {
            State.IDLE -> idle()
            State.ARMED -> armed()
            State.FADING -> fading()
        }
        if (state != State.IDLE || player.isPlaying) {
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
        arm(current, next, pairKey, found, leave)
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
                val outgoing = AutomixAnalysisStore.load(app, from, fromSize)
                val incoming = AutomixAnalysisStore.load(app, to, toSize)
                when {
                    outgoing == null || incoming == null -> null
                    // A track analysed only in part has no usable end.
                    outgoing.analysedSeconds + 1.0 < outgoing.durationSeconds -> null
                    else -> AutomixPlanner.plainCrossfade(outgoing, incoming)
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

    // ---- The muted ghost catches up ----

    private fun arm(current: MediaItem, next: MediaItem, pairKey: String, found: AutomixPlanner.Plan, leave: Long) {
        val extra = runCatching { buildGhost() }.getOrNull()
        if (extra == null) {
            blockedKey = pairKey
            return
        }
        key = pairKey
        outgoingId = current.mediaId
        incomingId = next.mediaId
        plan = found
        leaveMs = leave
        enterMs = max((found.incomingStartSeconds * 1000).toLong(), 0L)
        baseSpeed = player.playbackParameters.speed
        armedAt = SystemClock.uptimeMillis()
        ghostFailed = false
        ghost = extra
        extra.volume = 0f
        extra.setPlaybackSpeed(baseSpeed)
        extra.setMediaItem(current, player.currentPosition + GHOST_HEAD_START_MS)
        extra.playWhenReady = true
        extra.prepare()
        state = State.ARMED
        handingOff = false
        AutomixLive.phase = "armed"
        AnalysisLog.note("Blend armed: ${current.mediaId} -> ${next.mediaId}, leave at ${leaveMs} ms, enter at ${enterMs} ms")
    }

    private fun buildGhost(): ExoPlayer {
        val extra = ExoPlayer.Builder(app, AudioOnlyRenderersFactory(app))
            .setHandleAudioBecomingNoisy(false)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false // audio focus belongs to the real player
            )
            .build()
        extra.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                ghostFailed = true
            }
        })
        ghostEqualizer = SimpleEqualizer.mirrorTo(extra.audioSessionId)
        return extra
    }

    private fun armed() {
        val extra = ghost ?: return abort("no second player", block = true)
        if (player.currentMediaItem?.mediaId != outgoingId) return abort("the song changed", block = false)
        if (ghostFailed) return abort("the second player failed", block = true)
        // Keep the ghost's play state in step with the real player (pause, buffering, focus loss).
        extra.playWhenReady = player.playWhenReady
        if (!player.isPlaying) return

        val position = player.currentPosition
        if (position < leaveMs - ARM_LEAD_MS - 1500L) return abort("seeked back", block = false)
        if (position > leaveMs + SYNC_GRACE_MS + 500L) return abort("missed the leave point", block = true)
        if (extra.playbackState != Player.STATE_READY || !extra.isPlaying) {
            if (SystemClock.uptimeMillis() - armedAt > GHOST_READY_TIMEOUT_MS) {
                abort("the second player was not ready in time", block = true)
            }
            return
        }

        // The ghost is muted, so it can be sped up or slowed down a little to creep into step.
        val delta = extra.currentPosition - position
        val trim = if (abs(delta) <= 6) 0.0 else (-delta / 1000.0 * 1.6).coerceIn(-0.25, 0.25)
        val speed = (baseSpeed * (1 + trim)).toFloat()
        if (abs(speed - extra.playbackParameters.speed) > 0.01f) extra.setPlaybackSpeed(speed)
        val now = SystemClock.uptimeMillis()
        if (now - lastSyncLogAt >= SYNC_LOG_MS) {
            lastSyncLogAt = now
            AnalysisLog.note("Blend sync: second player ${delta} ms off, speed %.3f, %d ms to the leave point".format(speed, leaveMs - position))
        }

        if (position >= leaveMs) {
            if (abs(delta) <= SYNC_TOLERANCE_MS) {
                trigger(extra, delta)
            } else if (position > leaveMs + SYNC_GRACE_MS) {
                abort("the second player was ${delta} ms out of step", block = true)
            }
        }
    }

    // ---- The blend ----

    private fun trigger(extra: ExoPlayer, delta: Long) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || player.getMediaItemAt(nextIndex).mediaId != incomingId) {
            return abort("the next song changed", block = false)
        }
        // First a short hand-off: both players play the same song in step while the ghost fades in and
        // the real player fades out, so there is never a moment with nothing playing. The speed the
        // ghost was nudged to is left alone, because changing it while audible can glitch.
        state = State.FADING
        handingOff = true
        handoffStartAt = SystemClock.uptimeMillis()
        lastTickAt = handoffStartAt
        AutomixLive.phase = "fading"
        AutomixLive.outgoing = 1f
        AutomixLive.incoming = 0f
        AutomixLive.started++
        AnalysisLog.note("Blend started: hand-off to the second player (ghost ${delta} ms off, speed %.3f)".format(extra.playbackParameters.speed))
        watch(extra, "hand-off")
    }

    private fun handOff(extra: ExoPlayer) {
        if (player.currentMediaItem?.mediaId != outgoingId) return abort("the song changed", block = false)
        extra.playWhenReady = player.playWhenReady
        if (!player.playWhenReady) {
            handoffStartAt += FADE_TICK_MS
            return
        }
        val g = ((SystemClock.uptimeMillis() - handoffStartAt).toFloat() / HANDOFF_MS).coerceIn(0f, 1f)
        extra.volume = g
        player.volume = 1f - g
        watch(extra, "hand-off")
        if (g < 1f) return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || player.getMediaItemAt(nextIndex).mediaId != incomingId) {
            return abort("the next song changed", block = false)
        }
        player.volume = 0f
        player.seekTo(nextIndex, enterMs)
        handingOff = false
        triggerAt = SystemClock.uptimeMillis()
        lastTickAt = triggerAt
        rampStarted = false
        progressMs = 0.0
        AnalysisLog.note("Blend: new song started at ${player.currentPosition} ms")
    }

    /** Writes what both players are doing to the log, a few times a second, around the switch. */
    private fun watch(extra: ExoPlayer, label: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastWatchAt < WATCH_EVERY_MS) return
        lastWatchAt = now
        AnalysisLog.note(
            "Blend watch ($label): ghost state ${extra.playbackState} playing ${extra.isPlaying} pos ${extra.currentPosition} vol %.2f".format(extra.volume) +
                " | main state ${player.playbackState} playing ${player.isPlaying} pos ${player.currentPosition} vol %.2f".format(player.volume)
        )
    }

    private fun fading() {
        val extra = ghost ?: return abort("no second player", block = false)
        if (handingOff) return handOff(extra)
        if (player.currentMediaItem?.mediaId != incomingId) return abort("the song changed during the blend", block = false)
        val now = SystemClock.uptimeMillis()
        val dt = now - lastTickAt
        lastTickAt = now
        if (now - triggerAt < WATCH_MS) watch(extra, "+${now - triggerAt} ms")
        extra.playWhenReady = player.playWhenReady
        if (!player.playWhenReady) return

        if (!rampStarted) {
            if (player.playbackState == Player.STATE_READY && player.isPlaying) {
                rampStarted = true
                incomingStartPosition = player.currentPosition
                val speed = max(baseSpeed, 0.1f)
                val overlapWall = (plan?.overlapSeconds ?: 0.0) * 1000 / speed
                var ramp = max(overlapWall - (now - triggerAt), MIN_RAMP_MS)
                val ghostDuration = extra.duration
                if (ghostDuration != C.TIME_UNSET) {
                    val left = (ghostDuration - extra.currentPosition) / speed
                    ramp = min(ramp, max(left - 100.0, 500.0))
                }
                rampMs = ramp
            } else {
                if (now - triggerAt > INCOMING_START_TIMEOUT_MS) abort("the next song did not start", block = true)
                return
            }
        }

        if (player.isPlaying) progressMs += dt
        val expected = incomingStartPosition + progressMs * baseSpeed
        if (abs(player.currentPosition - expected) > POSITION_TOLERANCE_MS) {
            return abort("seek during the blend", block = false)
        }

        val p = (progressMs / rampMs).coerceIn(0.0, 1.0)
        extra.volume = cos(p * PI / 2).toFloat()
        player.volume = sin(p * PI / 2).toFloat()
        AutomixLive.outgoing = extra.volume
        AutomixLive.incoming = player.volume
        val ghostDone = extra.playbackState == Player.STATE_ENDED || ghostFailed
        if (p >= 1.0 || ghostDone) finish()
    }

    private fun finish() {
        player.volume = 1f
        releaseGhost()
        state = State.IDLE
        AutomixLive.finished++
        AutomixLive.phase = "idle"
        blockedKey = null
        AnalysisLog.note("Blend finished")
    }

    private fun abort(reason: String, block: Boolean) {
        AnalysisLog.note("Blend cancelled: $reason")
        if (state == State.FADING) AutomixLive.cancelled++
        AutomixLive.lastCancel = reason
        AutomixLive.phase = "idle"
        player.volume = 1f
        releaseGhost()
        state = State.IDLE
        if (block) {
            blockedKey = key
            blockedBelowMs = leaveMs - ARM_LEAD_MS - 1500L
        }
    }

    private fun releaseGhost() {
        runCatching { ghostEqualizer?.release() }
        ghostEqualizer = null
        runCatching { ghost?.release() }
        ghost = null
    }

    private companion object {
        const val IDLE_TICK_MS = 250L
        const val ARMED_TICK_MS = 50L
        const val FADE_TICK_MS = 40L
        const val ARM_LEAD_MS = 8000L
        const val GHOST_HEAD_START_MS = 300L
        const val GHOST_READY_TIMEOUT_MS = 4000L
        const val SYNC_TOLERANCE_MS = 50L
        const val SYNC_GRACE_MS = 2000L
        const val SYNC_LOG_MS = 1000L
        const val HANDOFF_MS = 250L
        const val WATCH_MS = 1500L
        const val WATCH_EVERY_MS = 150L
        const val INCOMING_START_TIMEOUT_MS = 2500L
        const val POSITION_TOLERANCE_MS = 1200.0
        const val PLAN_RETRY_MS = 4000L
        const val MIN_TRACK_MS = 20_000L
        const val MIN_OVERLAP_MS = 1000L
        const val MIN_LEAVE_MS = 2000L
        const val MIN_RAMP_MS = 1000.0
    }
}
