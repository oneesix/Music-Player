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
 * When the planner found a beat-matched handover, the standby deck starts silently a few seconds
 * early at the incoming song's tempo (its playback speed set to match), is nudged until its beats
 * land on the old song's beats, and only then is the fade begun. After the blend the incoming song's
 * speed eases back to normal.
 *
 * Anything unexpected (a seek, a skip, a stop, a missing analysis, a deck that will not start)
 * ends the blend and leaves normal gapless playback in charge. All of it runs on the main thread.
 * Design after BitChord's CrossfadeController and StableSessionPlayer (Apache-2.0).
 */
class AutomixCrossfader(private val service: PlaybackService) {

    private enum class State { IDLE, ARMED, FADING }

    private class Entry(val key: String, val plan: AutomixPlanner.Plan?, val why: String = "", val provisional: Boolean = false)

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
    private var planWhy = ""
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
    private var beat = false
    private var late = false
    private var lateEndMs = 0L
    private var seekPending = false
    private var speedT = 1f
    private var startOutMs = 0L
    private var prerollMs = 0L
    private var lockedTicks = 0
    private var lastTrimAt = 0L
    private val outClock = DeckClock()
    private val inClock = DeckClock()

    private var easeDeck: SimpleMusicPlayer? = null
    private var easeId = ""
    private var easeFrom = 1f
    private var easeTo = 1f
    private var easeStartAt = 0L
    private val easeRunnable = object : Runnable {
        override fun run() = easeStep()
    }

    private var fadeStartAt = 0L
    private var lastTickAt = 0L
    private var lastWatchAt = 0L
    private var lastSyncLogAt = 0L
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
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (state != State.IDLE) record("Playback ${if (isPlaying) "resumed" else "paused or stalled"} during the blend (${state.name.lowercase()})")
            kick()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = kick()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return
            AnalysisLog.resetDecisionDedupe()
            record("Seek ${oldPosition.positionMs} -> ${newPosition.positionMs} ms (blend state ${state.name.lowercase()})")
            seekPending = true
            kick()
        }
    }

    init {
        AnalysisLog.attachDecisionFile(java.io.File(app.filesDir, "automix/handover.log"))
        listened.addListener(listener)
        kick()
    }

    fun release() {
        handler.removeCallbacks(tickRunnable)
        tickScheduled = false
        handler.removeCallbacks(easeRunnable)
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
            else decide("-", "automix-off", "No blends: Automix is off")
            return
        }
        if (state != State.IDLE && active.playbackState == Player.STATE_IDLE) {
            abort("playback stopped", block = false)
            return
        }
        if (seekPending) {
            seekPending = false
            // A seek makes the second deck's position and the beat lock out of date. Start over from
            // where the playhead is now: idle() arms again, joining late if the blend is under way.
            if (state == State.ARMED) abort("seek while the second deck was armed", block = false)
            else if (state == State.FADING && !rampStarted) abort("seek before the fade began", block = false)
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
        if (!player.isPlaying) return
        val current = player.currentMediaItem ?: return
        if (player.repeatMode == Player.REPEAT_MODE_ONE) {
            decide(current.mediaId, "repeat-one", "${describe(current)}: no blend, repeat-one is on")
            return
        }
        if (AutomixLive.markMediaId != current.mediaId) AutomixLive.markMediaId = ""
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) {
            decide(current.mediaId, "no-next", "${describe(current)}: no blend, there is no next song (last song, repeat off)")
            return
        }
        if (nextIndex == player.currentMediaItemIndex) {
            decide(current.mediaId, "same-index", "${describe(current)}: no blend, the queue has only this song")
            return
        }
        val next = player.getMediaItemAt(nextIndex)
        if (next.mediaId == current.mediaId) {
            decide(current.mediaId, "same-song", "${describe(current)}: no blend, the next song is the same song")
            return
        }
        val pairKey = current.mediaId + ">" + next.mediaId
        val pairName = "${describe(current)} -> ${describe(next)}"
        if (pairKey == blockedKey) {
            if (player.currentPosition < blockedBelowMs) {
                blockedKey = null
            } else {
                decide(pairKey, "blocked", "$pairName: no blend, blocked after an earlier failure (clears when playback is before $blockedBelowMs ms)")
                return
            }
        }
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) {
            decide(pairKey, "no-duration", "$pairName: waiting, the song length is not known yet")
            return
        }
        val found = planFor(current, next, pairKey, duration)
        if (found == null) {
            decide(pairKey, "plan-$planWhy", "$pairName: no plan yet, $planWhy")
            return
        }
        if (duration < MIN_TRACK_MS) {
            decide(pairKey, "short", "$pairName: no blend, the song is too short (duration $duration ms, minimum $MIN_TRACK_MS)")
            return
        }
        val overlapMs = (found.overlapSeconds * 1000).toLong()
        if (overlapMs < MIN_OVERLAP_MS) {
            decide(pairKey, "overlap", "$pairName: no blend, the planned overlap is only $overlapMs ms (minimum $MIN_OVERLAP_MS)")
            return
        }
        var matched = found.tier == AutomixPlanner.Tier.BEAT_MATCHED
        val speed = app.config.playbackSpeed
        var leave = (found.outgoingStartSeconds * 1000).toLong().let {
            // A beat-matched exit sits on a beat and must not move; a plain one may shift to fit.
            if (matched) it else min(it, duration - overlapMs - 200L)
        }
        if (leave < MIN_LEAVE_MS) {
            decide(pairKey, "early-leave", "$pairName: no blend, the leave point $leave ms is too close to the start of the song (minimum $MIN_LEAVE_MS)")
            return
        }
        if (matched && leave + overlapMs > duration + 500L) {
            decide(pairKey, "past-end", "$pairName: no blend, the beat-matched blend (leave $leave ms + overlap $overlapMs ms) would run past the song's end ($duration ms)")
            return
        }
        var preroll = if (matched) {
            min(PREROLL_MS, (found.incomingStartSeconds * 1000 / (found.incomingSpeed * speed)).toLong())
        } else {
            0L
        }
        if (matched && preroll < MIN_PREROLL_MS) {
            // Not enough room before the new song's entry point to line the beats up: blend plainly
            // at the same place rather than not at all.
            decide(
                pairKey, "degrade-preroll",
                "$pairName: beat-matching dropped, the new song's entry point leaves only $preroll ms of silent pre-roll (minimum $MIN_PREROLL_MS); plain crossfade instead"
            )
            matched = false
            preroll = 0L
            leave = min(leave, duration - overlapMs - 200L)
            if (leave < MIN_LEAVE_MS) return
        }
        val startOut = leave - (preroll * speed).toLong()
        decide(
            pairKey, "plan-${found.describe().hashCode()}",
            "$pairName: ${found.describe()} | arms from ${startOut - ARM_LEAD_MS} ms, starts at $startOut ms, leaves at $leave ms, overlap $overlapMs ms, song length $duration ms" +
                (if (found.tier == AutomixPlanner.Tier.BEAT_MATCHED && !matched) ", used as a plain crossfade" else "")
        )
        AutomixLive.markMediaId = current.mediaId
        AutomixLive.markStartMs = leave
        AutomixLive.markEndMs = leave + overlapMs
        val position = player.currentPosition
        if (position < startOut - ARM_LEAD_MS) return
        if (position <= startOut + 1000L) {
            arm(player, current, next, pairKey, found, leave, preroll, startOut, matched, late = false, lateEnd = 0L)
            return
        }
        // Already past the start point (a jump into the blend, or a slow start): join it late with a
        // plain crossfade for whatever is left of the window, instead of letting the song end bare.
        val fadeEnd = min(leave + overlapMs, duration - LATE_END_MARGIN_MS)
        val left = fadeEnd - position
        if (left < LATE_MIN_LEFT_MS) {
            decide(
                pairKey, "past-window",
                "$pairName: no blend, playback is at $position ms and only $left ms of the blend window (ends $fadeEnd ms) are left (minimum $LATE_MIN_LEFT_MS), so this song ends gaplessly"
            )
            return
        }
        arm(player, current, next, pairKey, found, leave, 0L, position, false, late = true, lateEnd = fadeEnd)
    }

    /**
     * The plan for this pair if it is known; otherwise starts loading it and returns null ([planWhy]
     * says why). When an analysis is missing or partial the plan is a plain crossfade built from the
     * real song lengths; a missing analysis is looked for again every few seconds, so a plan made
     * before it finished is replaced by the real one.
     */
    private fun planFor(current: MediaItem, next: MediaItem, pairKey: String, durationMs: Long): AutomixPlanner.Plan? {
        val known = entry?.takeIf { it.key == pairKey }
        val now = SystemClock.uptimeMillis()
        if (known != null && (known.plan != null && !known.provisional || now - lastPlanTry < PLAN_RETRY_MS)) {
            planWhy = known.why
            return known.plan
        }
        if (planning) {
            planWhy = "still loading the analysis"
            return known?.plan
        }
        val from = current.localConfiguration?.uri
        val to = next.localConfiguration?.uri
        if (from == null || to == null) {
            planWhy = "one of the songs has no file address"
            return null
        }
        planning = true
        lastPlanTry = now
        planWhy = "loading the analysis"
        val outSeconds = durationMs / 1000.0
        ensureBackgroundThread {
            var why = ""
            var provisional = false
            val result = runCatching {
                val fromSize = AutomixAnalysisStore.fileSize(app, from)
                val toSize = AutomixAnalysisStore.fileSize(app, to)
                val outgoingAnalysis = AutomixAnalysisStore.load(app, from, fromSize)
                val incomingAnalysis = AutomixAnalysisStore.load(app, to, toSize)
                when {
                    outgoingAnalysis == null || incomingAnalysis == null -> {
                        val missing = when {
                            outgoingAnalysis == null && incomingAnalysis == null -> "neither song is analysed yet"
                            outgoingAnalysis == null -> "the current song is not analysed yet"
                            else -> "the next song is not analysed yet"
                        }
                        why = "$missing, using a plain crossfade for now and checking again every ${PLAN_RETRY_MS / 1000} s"
                        provisional = true
                        AutomixPlanner.fallbackCrossfade(outSeconds, incomingAnalysis?.durationSeconds, incomingAnalysis, why)
                    }
                    // A track analysed only in part has no usable end: a plain crossfade at the real end.
                    outgoingAnalysis.analysedSeconds + 1.0 < outgoingAnalysis.durationSeconds -> {
                        why = "the current song was analysed only in part (%.0f of %.0f s), so a plain crossfade at its real end is used".format(
                            outgoingAnalysis.analysedSeconds, outgoingAnalysis.durationSeconds
                        )
                        AutomixPlanner.fallbackCrossfade(outSeconds, incomingAnalysis.durationSeconds, incomingAnalysis, why)
                    }
                    else -> AutomixPlanner.plan(outgoingAnalysis, incomingAnalysis)
                }
            }.onFailure { why = "reading the analysis failed (${it.javaClass.simpleName}: ${it.message})" }.getOrNull()
            handler.post {
                planning = false
                entry = Entry(pairKey, result, why, provisional)
                kick()
            }
        }
        return known?.plan
    }

    // ---- The standby deck gets ready ----

    @Suppress("DEPRECATION")
    private fun arm(
        out: SimpleMusicPlayer,
        current: MediaItem,
        next: MediaItem,
        pairKey: String,
        found: AutomixPlanner.Plan,
        leave: Long,
        preroll: Long,
        startOut: Long,
        beatMatched: Boolean,
        late: Boolean,
        lateEnd: Long,
    ) {
        val into = runCatching { service.createStandbyPlayer() }.getOrNull()
        if (into == null) {
            blockedKey = pairKey
            blockedBelowMs = leave - ARM_LEAD_MS - 1500L
            record("${describe(current)} -> ${describe(next)}: no blend, the second player could not be created, pair blocked")
            return
        }
        key = pairKey
        outgoingId = current.mediaId
        incomingId = next.mediaId
        plan = found
        leaveMs = leave
        enterMs = max((found.incomingStartSeconds * 1000).toLong(), 0L)
        baseSpeed = app.config.playbackSpeed
        beat = beatMatched
        this.late = late
        lateEndMs = lateEnd
        speedT = if (beat) (found.incomingSpeed * baseSpeed).toFloat() else baseSpeed
        prerollMs = preroll
        startOutMs = startOut
        lockedTicks = 0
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
        into.setPlaybackSpeed(speedT)
        into.repeatMode = out.repeatMode
        // A new deck takes about 0.6 s to get going (its position barely moves at first), so it is
        // started that much ahead and the beat lock has far less to catch up.
        val startPosition = if (beat) max(enterMs - ((preroll - START_LEAD_MS) * speedT).toLong(), 0L) else enterMs
        into.setMediaItems(out.currentMediaItems, out.nextMediaItemIndex, startPosition)
        into.shuffleModeEnabled = out.shuffleModeEnabled
        if (out.shuffleModeEnabled) {
            into.setShuffleIndices(out.shuffledMediaItemsIndices.toIntArray())
        }
        into.playWhenReady = false
        into.prepare()
        standbyEqualizer = SimpleEqualizer.mirrorTo(into.audioSessionId)
        state = State.ARMED
        AutomixLive.phase = "armed"
        AutomixLive.beatMatched = beat
        AutomixLive.ramping = false
        AutomixLive.swapped = false
        AutomixLive.rampProgress = 0f
        AutomixLive.fromId = current.mediaId
        AutomixLive.toId = next.mediaId
        record(
            "${describe(current)} -> ${describe(next)}: armed (${if (beat) "beat-matched" else if (late) "plain, joined late" else "plain"}) at ${out.currentPosition} ms, " +
                "start $startOutMs ms, leave $leaveMs ms, enter $enterMs ms"
        )
        AnalysisLog.note(
            "Blend armed (${if (beat) "beat-matched, new song at %.3fx".format(speedT / baseSpeed) else if (late) "plain, joined late, fade ends at $lateEndMs ms" else "plain"}): " +
                "${current.mediaId} -> ${next.mediaId}, start at $startOutMs ms, leave at $leaveMs ms, enter at $enterMs ms"
        )
    }

    private fun armed() {
        val into = incoming ?: return abort("no second deck", block = true)
        val out = active
        if (out.currentMediaItem?.mediaId != outgoingId) return abort("the song changed", block = false)
        if (standbyFailed) return abort("the second deck failed", block = true)
        if (!out.isPlaying) return

        val position = out.currentPosition
        if (position < startOutMs - ARM_LEAD_MS - 1500L) return abort("seeked back", block = false)
        // Not blocking: idle() sees the playhead is past the start and joins late instead.
        if (!late && position > startOutMs + 2500L) return abort("missed the start point", block = false)
        if (into.playbackState != Player.STATE_READY) {
            if (SystemClock.uptimeMillis() - armedAt > READY_TIMEOUT_MS) {
                abort("the second deck was not ready in time", block = true)
            }
            return
        }
        if (late && lateEndMs - position < LATE_READY_MIN_LEFT_MS) {
            return abort("too late: only ${lateEndMs - position} ms of the blend window were left when the second deck was ready", block = false)
        }
        if (position >= startOutMs) startFade(into)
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
        lockedTicks = 0
        outClock.reset()
        inClock.reset()
        AutomixLive.phase = "fading"
        AutomixLive.outgoing = 1f
        AutomixLive.incoming = 0f
        AutomixLive.started++
        AnalysisLog.note("Blend started: second deck starts silently, old song at ${active.currentPosition} ms")
        record("Blend started, old song at ${active.currentPosition} ms")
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
            if (into.playbackState != Player.STATE_READY || !into.isPlaying) {
                if (now - fadeStartAt > INCOMING_START_TIMEOUT_MS) abort("the new song did not start", block = true)
                return
            }
            if (!beat) {
                beginRamp(out, into, now)
            } else {
                val outEst = outClock.read(out)
                val error = phaseErrorMs(out, into)
                AutomixLive.phaseErrorMs = error
                trim(into, error, PRE_TRIM, now, silent = true)
                lockedTicks = if (abs(error) <= LOCK_TOLERANCE_MS) lockedTicks + 1 else 0
                logLock(error, into, now)
                if (outEst < leaveMs - (prerollMs * baseSpeed) - 1500.0) return abort("seeked back", block = false)
                if (outEst >= leaveMs) {
                    if (lockedTicks >= LOCK_TICKS) {
                        AnalysisLog.note("Blend lock: locked, ${(outEst - leaveMs).toInt()} ms after the planned start")
                        beginRamp(out, into, now)
                    } else if (outEst > leaveMs + LOCK_GRACE_MS) {
                        // Plain crossfade for the rest of the window rather than a bare cut.
                        degradeToPlain(into, "could not line the beats up (off by ${error.toInt()} ms)")
                        beginRamp(out, into, now)
                    }
                }
                if (!rampStarted) return
            }
        } else if (beat) {
            val error = phaseErrorMs(out, into)
            AutomixLive.phaseErrorMs = error
            trim(into, error, BLEND_TRIM, now, silent = false)
            logLock(error, into, now)
        }

        if (master.isPlaying) progressMs += dt
        val expected = if (swapped) inPos0 + progressMs * speedT else outPos0 + progressMs * baseSpeed
        if (abs(master.currentPosition - expected) > POSITION_TOLERANCE_MS) {
            return abort("seek during the blend", block = false)
        }

        val p = (progressMs / rampMs).coerceIn(0.0, 1.0)
        out.volume = cos(p * PI / 2).toFloat()
        into.volume = sin(p * PI / 2).toFloat()
        AutomixLive.outgoing = out.volume
        AutomixLive.incoming = into.volume
        AutomixLive.rampProgress = p.toFloat()
        if (!swapped && p >= SWAP_AT) swapRoles()
        if (p >= 1.0 || out.playbackState == Player.STATE_ENDED) finish()
    }

    /** Gives up beat-matching mid-blend: the new deck goes back to normal speed and the rest is a plain fade. */
    private fun degradeToPlain(into: SimpleMusicPlayer, reason: String) {
        beat = false
        speedT = baseSpeed
        into.setPlaybackSpeed(baseSpeed)
        val duration = outgoing?.duration ?: C.TIME_UNSET
        val end = leaveMs + ((plan?.overlapSeconds ?: 0.0) * 1000).toLong()
        lateEndMs = if (duration != C.TIME_UNSET) min(end, duration - LATE_END_MARGIN_MS) else end
        AutomixLive.beatMatched = false
        record("Beat-matching dropped mid-blend: $reason; plain crossfade for the rest, ending at $lateEndMs ms")
        AnalysisLog.note("Blend: beat-matching dropped ($reason), plain fade instead")
    }

    private fun beginRamp(out: SimpleMusicPlayer, into: SimpleMusicPlayer, now: Long) {
        rampStarted = true
        progressMs = 0.0
        outPos0 = out.currentPosition
        inPos0 = into.currentPosition
        val speed = max(baseSpeed, 0.1f)
        val overlapWall = (plan?.overlapSeconds ?: 0.0) * 1000 / speed
        var ramp = when {
            beat -> overlapWall
            lateEndMs > 0L -> min((lateEndMs - out.currentPosition) / speed.toDouble(), overlapWall)
            else -> max(overlapWall - (now - fadeStartAt), MIN_RAMP_MS)
        }
        val outDuration = out.duration
        if (outDuration != C.TIME_UNSET) {
            val left = (outDuration - out.currentPosition) / speed
            ramp = min(ramp, max(left - 150.0, 500.0))
        }
        rampMs = max(ramp, if (lateEndMs > 0L) LATE_MIN_RAMP_MS else MIN_RAMP_MS)
        AutomixLive.rampMs = rampMs.toLong()
        AutomixLive.ramping = true
        AutomixLive.rampAt = now
        AnalysisLog.note("Blend: fade begins, %.1f s long".format(rampMs / 1000))
        record("Fade begins (${if (beat) "beat-matched" else "plain"}), %.1f s long".format(rampMs / 1000))
    }

    /** How far the new song's beats are ahead of the old song's (in ms); positive means ahead. */
    private fun phaseErrorMs(out: SimpleMusicPlayer, into: SimpleMusicPlayer): Double {
        val outEst = outClock.read(out)
        val inEst = inClock.read(into)
        return (inEst - enterMs) / speedT - (outEst - leaveMs) / baseSpeed
    }

    /** Nudges the new deck's speed so its beats drift toward the old song's. */
    private fun trim(into: SimpleMusicPlayer, error: Double, limit: Double, now: Long, silent: Boolean) {
        if (!silent && now - lastTrimAt < BLEND_TRIM_EVERY_MS) return
        val change = if (abs(error) <= 6.0) 0.0 else (-error / 1000.0 * LOCK_GAIN).coerceIn(-limit, limit)
        val speed = (speedT * (1 + change)).toFloat()
        if (abs(speed - into.playbackParameters.speed) > 0.004f) {
            into.setPlaybackSpeed(speed)
            lastTrimAt = now
        }
    }

    private fun logLock(error: Double, into: SimpleMusicPlayer, now: Long) {
        if (now - lastSyncLogAt < SYNC_LOG_MS) return
        lastSyncLogAt = now
        AnalysisLog.note("Blend lock: beats ${error.toInt()} ms off, new song at %.3fx".format(into.playbackParameters.speed))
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
        AutomixLive.swapped = true
        AnalysisLog.note("Blend: roles swapped, the new song is now the session's player")
        service.updatePlaybackState()
    }

    private fun finish() {
        if (!swapped) swapRoles()
        incoming?.volume = 1f
        incoming?.let { startEase(it, incomingId) }
        runCatching { outgoing?.release() }
        clearBlend()
        blockedKey = null
        AutomixLive.finished++
        AutomixLive.phase = "idle"
        AutomixLive.ramping = false
        AutomixLive.swapped = false
        AutomixLive.rampProgress = 0f
        AnalysisLog.note("Blend finished")
        record("Blend finished: ${describe(outgoingId)} -> ${describe(incomingId)}")
    }

    private fun abort(reason: String, block: Boolean) {
        AnalysisLog.note("Blend cancelled: $reason")
        record(
            "Blend cancelled: $reason (was ${state.name.lowercase()}, roles ${if (swapped) "swapped" else "not swapped"}, " +
                "playing at ${runCatching { active.currentPosition }.getOrDefault(-1L)} ms, " +
                "${if (block) "pair blocked" else "pair not blocked"}, ${describe(outgoingId)} -> ${describe(incomingId)})"
        )
        if (state == State.FADING) AutomixLive.cancelled++
        AutomixLive.lastCancel = reason
        AutomixLive.phase = "idle"
        AutomixLive.ramping = false
        AutomixLive.swapped = false
        AutomixLive.rampProgress = 0f
        if (swapped) {
            // The new deck is the session's player now; the old one is only fading out.
            runCatching { outgoing?.release() }
            incoming?.volume = 1f
            incoming?.let { startEase(it, incomingId) }
        } else {
            runCatching { incoming?.release() }
            runCatching { standbyEqualizer?.release() }
            outgoing?.volume = 1f
        }
        clearBlend()
        if (block) {
            blockedKey = key
            blockedBelowMs = startOutMs - ARM_LEAD_MS - 1500L
        }
    }

    // ---- Tempo easing after a beat-matched blend ----

    /** Brings [deck]'s speed back to the user's normal speed gradually. */
    private fun startEase(deck: SimpleMusicPlayer, id: String) {
        val target = app.config.playbackSpeed
        val from = deck.playbackParameters.speed
        handler.removeCallbacks(easeRunnable)
        if (abs(from - target) < 0.002f) {
            deck.setPlaybackSpeed(target)
            easeDeck = null
            return
        }
        easeDeck = deck
        easeId = id
        easeFrom = from
        easeTo = target
        easeStartAt = SystemClock.uptimeMillis()
        handler.post(easeRunnable)
    }

    private fun easeStep() {
        val deck = easeDeck ?: return
        // Only a deck still on the same song keeps easing; anything else goes straight to normal.
        if (deck !== service.player || deck.currentMediaItem?.mediaId != easeId) {
            runCatching { deck.setPlaybackSpeed(easeTo) }
            easeDeck = null
            return
        }
        val t = ((SystemClock.uptimeMillis() - easeStartAt).toDouble() / EASE_MS).coerceIn(0.0, 1.0)
        deck.setPlaybackSpeed(easeFrom + (easeTo - easeFrom) * t.toFloat())
        if (t >= 1.0) easeDeck = null else handler.postDelayed(easeRunnable, EASE_STEP_MS)
    }

    // ---- The permanent handover log (see AnalysisLog.decision) ----

    private fun describe(item: MediaItem): String {
        val title = item.mediaMetadata.title?.toString()?.take(40)
        return if (title.isNullOrBlank()) item.mediaId else "\"$title\" (${item.mediaId})"
    }

    private fun describe(mediaId: String): String = mediaId.ifEmpty { "?" }

    /** A reason that can come up on every check: written once per [code] until a seek or a new event. */
    private fun decide(pairKey: String, code: String, text: String) =
        AnalysisLog.decision(text, "$pairKey|$code")

    /** An event that is always written. */
    private fun record(text: String) {
        AnalysisLog.decision(text)
        AnalysisLog.resetDecisionDedupe()
    }

    /**
     * A position clock that moves smoothly between the player's coarse position updates, so two
     * decks' beat positions can be compared to a few tens of milliseconds.
     */
    private class DeckClock {
        private var deck: Player? = null
        private var reported = 0L
        private var seenAt = 0L

        fun reset() {
            deck = null
        }

        fun read(player: Player): Double {
            val now = System.nanoTime()
            val position = player.currentPosition
            if (player !== deck || position != reported) {
                seenAt = if (player === deck) now - HALF_TICK_NANOS else now
                deck = player
                reported = position
            }
            if (!player.isPlaying) return position.toDouble()
            val since = (now - seenAt).coerceIn(0L, MAX_EXTRAPOLATION_NANOS)
            return position + since / 1e6 * player.playbackParameters.speed
        }
    }

    private fun clearBlend() {
        standbyEqualizer = null
        outgoing = null
        incoming = null
        swapped = false
        late = false
        lateEndMs = 0L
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
        const val LATE_MIN_LEFT_MS = 1500L
        const val LATE_READY_MIN_LEFT_MS = 700L
        const val LATE_END_MARGIN_MS = 150L
        const val LATE_MIN_RAMP_MS = 500.0
        const val PLAN_RETRY_MS = 4000L
        const val MIN_TRACK_MS = 20_000L
        const val MIN_OVERLAP_MS = 1000L
        const val MIN_LEAVE_MS = 2000L
        const val MIN_RAMP_MS = 1000.0
        const val SWAP_AT = 0.5
        const val PREROLL_MS = 5000L
        const val MIN_PREROLL_MS = 1800L
        const val LOCK_TOLERANCE_MS = 25.0
        const val START_LEAD_MS = 600L
        const val LOCK_TICKS = 5
        const val LOCK_GRACE_MS = 2500.0
        const val LOCK_GAIN = 0.9
        const val PRE_TRIM = 0.2
        const val BLEND_TRIM = 0.03
        const val BLEND_TRIM_EVERY_MS = 400L
        const val EASE_MS = 8000L
        const val EASE_STEP_MS = 250L
        const val HALF_TICK_NANOS = 25_000_000L
        const val MAX_EXTRAPOLATION_NANOS = 400_000_000L
        const val WATCH_MS = 1500L
        const val SYNC_LOG_MS = 1000L
        const val WATCH_EVERY_MS = 150L
    }
}
