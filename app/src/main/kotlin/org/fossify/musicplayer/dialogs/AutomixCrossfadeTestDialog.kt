package org.fossify.musicplayer.dialogs

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.toast
import org.fossify.musicplayer.R
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixAnalysis
import org.fossify.musicplayer.automix.AutomixAnalyzer
import org.fossify.musicplayer.automix.AutomixDebug
import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.automix.AutomixPlanner
import org.fossify.musicplayer.automix.AutomixAnalysisStore
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.SimpleMediaController
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.models.toMediaItemsFast
import kotlin.math.max
import kotlin.math.min

/**
 * Plays two songs and runs three crossfade checks by itself (a normal blend, a pause in the middle
 * of one, and a skip in the middle of one) while showing what is happening, so the person only has
 * to listen. The result and the log are copied to the clipboard at the end.
 */
class AutomixCrossfadeTestDialog(
    private val activity: Activity,
    private val first: Track,
    private val second: Track,
) {

    private class Step(
        val text: String,
        val hint: String,
        val mix: Boolean = false,
        val countdown: Boolean = false,
        val timeoutMs: Long = 0L,
        val enter: () -> Unit = {},
        val done: (elapsedMs: Long) -> Boolean,
    )

    private class Round(val name: String, val steps: List<Step>, val verdict: () -> String?)

    private val app = activity.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val textColor = activity.getProperTextColor()
    private val density = activity.resources.displayMetrics.density

    private var dialog: AlertDialog? = null
    private var controller: MediaController? = null
    private var rounds: List<Round> = emptyList()
    private var roundIndex = 0
    private var stepIndex = 0
    private var stepStartedAt = 0L
    private var failure: String? = null
    private val results = ArrayList<String>()
    private var stopped = false
    private var finished = false

    private var leaveMs = 0L
    private var seekMs = 0L
    private var startedBefore = 0
    private var finishedBefore = 0
    private var cancelledBefore = 0
    private var pausedOk = false
    private var baseStarted = 0
    private var baseFinished = 0
    private var baseCancelled = 0
    private var playingAfterSkip = false

    private val firstId = first.mediaStoreId.toString()
    private val secondId = second.mediaStoreId.toString()

    private val roundLabel = label(13f)
    private val countdown = label(30f)
    private val big = label(22f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }
    private val hint = label(14f)
    private val statusBox = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (14 * density).toInt()
        setPadding(pad, pad, pad, pad)
        addView(roundLabel)
        addView(countdown)
        addView(big)
        addView(hint)
    }
    private val name1 = label(13f).apply { text = "Song 1: ${first.title}" }
    private val bar1 = bar()
    private val name2 = label(13f).apply { text = "Song 2: ${second.title}" }
    private val bar2 = bar()
    private val position = label(13f)
    private val stepsBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val stopButton = Button(activity).apply {
        setText(android.R.string.cancel)
        setOnClickListener { dialog?.dismiss() }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            tick()
            if (!stopped && !finished) handler.postDelayed(this, TICK_MS)
        }
    }

    init {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * density).toInt()
            setPadding(pad, (8 * density).toInt(), pad, (8 * density).toInt())
            addView(statusBox)
            addView(name1)
            addView(bar1)
            addView(name2)
            addView(bar2)
            addView(position)
            addView(stepsBox)
            addView(stopButton)
        }
        setStatus("Getting ready", "Checking the songs.", mix = false)
        activity.getAlertDialogBuilder().apply {
            activity.setupDialogStuff(ScrollView(activity).apply { addView(root) }, this, R.string.automix_crossfade_test) { shown ->
                dialog = shown
                shown.setOnDismissListener { stop() }
            }
        }
        prepare()
    }

    private fun label(sizeSp: Float) = TextView(activity).apply {
        setTextColor(textColor)
        textSize = sizeSp
        val pad = (4 * density).toInt()
        setPadding(0, pad, 0, pad)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun bar() = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (14 * density).toInt())
    }

    private fun clock(ms: Long): String {
        val s = (ms / 1000).toInt().coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun setStatus(title: String, text: String, mix: Boolean) {
        big.text = title
        hint.text = text
        statusBox.setBackgroundColor(if (mix) Color.argb(70, 255, 152, 0) else Color.argb(45, 29, 95, 209))
    }

    // ---- Getting ready: Automix on, both songs analysed, the plan known ----

    private fun prepare() {
        if (!app.config.automixEnabled) return problem("Automix is off. Turn it on in Settings, then try again.")
        Thread {
            AnalysisLog.clear()
            AnalysisLog.note("Crossfade test: ${first.title} -> ${second.title}")
            val threads = AutomixAnalyzer.threadsFor(app.config.automixPerformance)
            val analyses = ArrayList<AutomixAnalysis>()
            for ((index, track) in listOf(first, second).withIndex()) {
                activity.runOnUiThread { if (!stopped) setStatus("Analysing song ${index + 1} of 2", "This can take a minute. Songs already analysed are skipped.", false) }
                val uri = track.getUri()
                val size = AutomixAnalysisStore.fileSize(app, uri)
                try {
                    analyses += AutomixAnalyzer.computeAndStore(app, uri, size, threads, ANALYSIS_MAX_SECONDS) { stopped }.analysis
                } catch (e: Throwable) {
                    AnalysisLog.warn("Analysis failed for ${track.title}", e)
                    activity.runOnUiThread { problem("Could not analyse ${track.title}: ${e.message ?: e.javaClass.simpleName}") }
                    return@Thread
                }
            }
            val out = analyses[0]
            if (out.analysedSeconds + 1.0 < out.durationSeconds) {
                activity.runOnUiThread { problem("Song 1 is too long (only its first part is analysed). Pick a shorter song 1.") }
                return@Thread
            }
            val plan = AutomixPlanner.plan(out, analyses[1])
            val durationMs = (out.durationSeconds * 1000).toLong()
            val overlapMs = (plan.overlapSeconds * 1000).toLong()
            AnalysisLog.note("Crossfade test: ${plan.describe()}")
            leaveMs = if (plan.tier == AutomixPlanner.Tier.BEAT_MATCHED) {
                (plan.outgoingStartSeconds * 1000).toLong()
            } else {
                min((plan.outgoingStartSeconds * 1000).toLong(), durationMs - overlapMs - 200L)
            }
            seekMs = max(leaveMs - SEEK_LEAD_MS, 0L)
            AnalysisLog.note("Crossfade test: leave at $leaveMs ms, seeking to $seekMs ms")
            activity.runOnUiThread { if (!stopped) connect() }
        }.start()
    }

    private fun connect() {
        SimpleMediaController.getInstance(app).withController {
            val c = this
            activity.runOnUiThread {
                if (stopped) return@runOnUiThread
                when {
                    c.repeatMode == Player.REPEAT_MODE_ONE -> problem("Repeat one is on. Turn it off, then try again.")
                    c.shuffleModeEnabled -> problem("Shuffle is on. Turn it off, then try again.")
                    else -> {
                        controller = c
                        begin()
                    }
                }
            }
        }
    }

    private fun problem(message: String) {
        AnalysisLog.note("Crossfade test not run: $message")
        setStatus("Cannot run the test", message, false)
        countdown.text = ""
        stopButton.setText(org.fossify.commons.R.string.close)
    }

    // ---- The script ----

    private fun begin() {
        val c = controller ?: return
        baseStarted = AutomixLive.started
        baseFinished = AutomixLive.finished
        baseCancelled = AutomixLive.cancelled
        val items = listOf(first, second).toMediaItemsFast()
        val items3 = listOf(first, second, first).toMediaItemsFast()

        fun playFrom(list: List<MediaItem>, ms: Long) {
            c.setMediaItems(list, 0, ms)
            c.prepare()
            c.play()
        }

        fun snapshot() {
            AutomixLive.lastCancel = ""
            startedBefore = AutomixLive.started
            finishedBefore = AutomixLive.finished
            cancelledBefore = AutomixLive.cancelled
        }

        fun blendProblem(): String? = when {
            AutomixLive.started <= startedBefore -> "the blend never started (${AutomixLive.lastCancel.ifEmpty { "no reason logged" }})"
            else -> null
        }

        val wait = "Transition starts soon. Listen closely."
        val jump = "The test moved the seek bar for you."
        val back = "Back to song 1, jumping near its end"

        rounds = listOf(
            Round(
                "Round 1: normal transition",
                listOf(
                    Step("Playing song 1 from the start", "Listen: just the song playing normally.", timeoutMs = 20_000, enter = { playFrom(items, 0) }, done = { it >= 4000 && c.isPlaying }),
                    Step("Jumping near the end of song 1", jump, enter = { c.seekTo(seekMs) }, done = { it >= 1500 }),
                    Step("Song 1 is near its end", wait, countdown = true, timeoutMs = SEEK_LEAD_MS + 15_000, enter = { snapshot() }, done = { AutomixLive.started > startedBefore }),
                    Step("TRANSITION NOW", "Song 1 should fade out while song 2 fades in. No dropout, no double beat.", mix = true, timeoutMs = 40_000, done = { AutomixLive.finished > finishedBefore || AutomixLive.cancelled > cancelledBefore }),
                    Step("Song 2 playing alone", "Transition is over. Song 2 should be at full volume.", done = { it >= 3000 }),
                ),
            ) {
                blendProblem()
                    ?: if (AutomixLive.cancelled > cancelledBefore) "the blend was cancelled: ${AutomixLive.lastCancel}"
                    else if (AutomixLive.finished <= finishedBefore) "the blend did not finish"
                    else if (c.currentMediaItem?.mediaId != secondId) "song 2 is not the one playing"
                    else null
            },
            Round(
                "Round 2: pause during transition",
                listOf(
                    Step(back, "The test is repositioning.", timeoutMs = 20_000, enter = { playFrom(items, seekMs) }, done = { it >= 3000 && c.isPlaying }),
                    Step("Waiting for the transition", wait, countdown = true, timeoutMs = SEEK_LEAD_MS + 15_000, enter = { snapshot() }, done = { AutomixLive.started > startedBefore }),
                    Step("TRANSITION NOW", "The transition is running.", mix = true, timeoutMs = 40_000, done = { AutomixLive.ramping && SystemClock.uptimeMillis() - AutomixLive.rampAt >= 2000 }),
                    Step("PAUSED by the test", "Everything should be silent. Both songs paused.", enter = { c.pause() }, done = {
                        if (it >= 3000) {
                            pausedOk = !c.isPlaying
                            true
                        } else false
                    }),
                    Step("RESUMED by the test", "The transition should continue where it stopped.", mix = true, timeoutMs = 40_000, enter = { c.play() }, done = { AutomixLive.finished > finishedBefore || AutomixLive.cancelled > cancelledBefore }),
                    Step("Song 2 playing alone", "Song 2 at full volume.", done = { it >= 2000 }),
                ),
            ) {
                blendProblem()
                    ?: if (AutomixLive.cancelled > cancelledBefore) "the blend was cancelled: ${AutomixLive.lastCancel}"
                    else if (AutomixLive.finished <= finishedBefore) "the blend did not finish after resuming"
                    else if (!pausedOk) "playback kept going while paused"
                    else null
            },
            Round(
                "Round 3: skip during transition",
                listOf(
                    Step(back, "The test is repositioning.", timeoutMs = 20_000, enter = { playFrom(items3, seekMs) }, done = { it >= 3000 && c.isPlaying }),
                    Step("Waiting for the transition", wait, countdown = true, timeoutMs = SEEK_LEAD_MS + 15_000, enter = { snapshot() }, done = { AutomixLive.started > startedBefore }),
                    Step("TRANSITION NOW", "The transition is running.", mix = true, timeoutMs = 40_000, done = { AutomixLive.ramping && SystemClock.uptimeMillis() - AutomixLive.rampAt >= 2000 }),
                    Step("Test pressed Next", "The fading song should stop at once. The next song in the queue plays at full volume.", enter = { c.seekToNextMediaItem() }, done = {
                        if (it >= 3000) {
                            playingAfterSkip = c.isPlaying
                            true
                        } else false
                    }),
                ),
            ) {
                blendProblem()
                    ?: if (AutomixLive.cancelled <= cancelledBefore) "Next did not cancel the blend"
                    else if (!playingAfterSkip) "playback stopped after Next"
                    else null
            },
        )
        roundIndex = 0
        stepIndex = 0
        buildStepViews()
        startStep()
        handler.post(tickRunnable)
    }

    private fun buildStepViews() {
        stepsBox.removeAllViews()
        rounds[roundIndex].steps.forEach { step ->
            stepsBox.addView(label(14f).apply { text = "\u25CB  ${step.text}" })
        }
    }

    private fun renderSteps() {
        val steps = rounds[roundIndex].steps
        for (i in steps.indices) {
            val mark = when {
                i < stepIndex -> "\u2713"
                i == stepIndex -> "\u25B6"
                else -> "\u25CB"
            }
            (stepsBox.getChildAt(i) as? TextView)?.apply {
                text = "$mark  ${steps[i].text}"
                alpha = if (i == stepIndex) 1f else 0.7f
            }
        }
    }

    private fun startStep() {
        val step = rounds[roundIndex].steps[stepIndex]
        stepStartedAt = SystemClock.uptimeMillis()
        roundLabel.text = rounds[roundIndex].name
        setStatus(step.text, step.hint, step.mix)
        renderSteps()
        step.enter()
        AnalysisLog.note("Crossfade test: ${rounds[roundIndex].name} / ${step.text}")
    }

    private fun tick() {
        val c = controller ?: return
        val round = rounds[roundIndex]
        val step = round.steps[stepIndex]
        val elapsed = SystemClock.uptimeMillis() - stepStartedAt

        // Live display.
        val fading = AutomixLive.phase == "fading"
        val onFirst = c.currentMediaItem?.mediaId == firstId
        val level1 = if (fading) AutomixLive.outgoing else if (onFirst) 1f else 0f
        val level2 = if (fading) AutomixLive.incoming else if (onFirst) 0f else 1f
        bar1.progress = (level1 * 100).toInt()
        bar2.progress = (level2 * 100).toInt()
        val duration = c.duration
        position.text = "Now at ${clock(c.currentPosition)}" + (if (duration > 0) " of ${clock(duration)}" else "") +
            (if (fading && AutomixLive.beatMatched) "  ·  beats off by ${AutomixLive.phaseErrorMs.toInt()} ms" else "")
        countdown.text = if (step.countdown && onFirst) "${max(0L, (leaveMs - c.currentPosition) / 1000)} s" else ""

        if (step.done(elapsed)) {
            nextStep()
        } else if (step.timeoutMs > 0 && elapsed > step.timeoutMs) {
            failure = failure ?: "\"${step.text}\" did not happen in time (${AutomixLive.lastCancel.ifEmpty { "no reason logged" }})"
            endRound()
        }
    }

    private fun nextStep() {
        stepIndex++
        if (stepIndex >= rounds[roundIndex].steps.size) {
            endRound()
        } else {
            startStep()
        }
    }

    private fun endRound() {
        val round = rounds[roundIndex]
        val reason = failure ?: round.verdict()
        val line = "${round.name}: " + (if (reason == null) "Pass" else "FAIL ($reason)")
        results += line
        AnalysisLog.note("Crossfade test result, $line")
        failure = null
        roundIndex++
        if (roundIndex >= rounds.size) {
            finish()
        } else {
            stepIndex = 0
            buildStepViews()
            startStep()
        }
    }

    private fun finish() {
        finished = true
        handler.removeCallbacks(tickRunnable)
        controller?.pause()
        val summary = buildString {
            appendLine("CROSSFADE TEST")
            appendLine("Song 1: ${first.title}")
            appendLine("Song 2: ${second.title}")
            appendLine()
            results.forEach { appendLine(it) }
            appendLine()
            append("Blends started ${AutomixLive.started - baseStarted}, finished ${AutomixLive.finished - baseFinished}, cancelled ${AutomixLive.cancelled - baseCancelled}")
        }
        AnalysisLog.note(summary)
        val allPassed = results.all { it.endsWith("Pass") }
        setStatus(if (allPassed) "Test finished: all passed" else "Test finished: something failed", "Results and logs were copied. Paste them to Claude.", false)
        roundLabel.text = ""
        countdown.text = ""
        stepsBox.removeAllViews()
        results.forEach { stepsBox.addView(label(14f).apply { text = it }) }
        stopButton.setText(org.fossify.commons.R.string.close)
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Automix crossfade test", AutomixDebug.report(app)))
        activity.toast(R.string.automix_test_copied)
    }

    private fun stop() {
        if (stopped) return
        stopped = true
        handler.removeCallbacks(tickRunnable)
        if (!finished) controller?.pause()
    }

    private companion object {
        const val TICK_MS = 100L
        const val SEEK_LEAD_MS = 12_000L
        const val ANALYSIS_MAX_SECONDS = 600.0
    }
}
