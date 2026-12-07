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
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.toast
import org.fossify.musicplayer.R
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixAnalysis
import org.fossify.musicplayer.automix.AutomixAnalysisStore
import org.fossify.musicplayer.automix.AutomixAnalyzer
import org.fossify.musicplayer.automix.AutomixDebug
import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.automix.AutomixPlanner
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.SimpleMediaController
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.models.toMediaItemsFast
import kotlin.math.max
import kotlin.math.min

/**
 * Plays song 1 for 3 seconds, then jumps the seek bar to a spot around the transition and checks
 * that a blend still happens: just before it, right at its start, in the middle of it, and near its
 * end. The result and the log (which includes the handover decisions) are copied at the end.
 */
class AutomixJumpTestDialog(
    private val activity: Activity,
    private val first: Track,
    private val second: Track,
) {

    private class Step(
        val text: String,
        val hint: String,
        val mix: Boolean = false,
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
    private var overlapMs = 0L
    private var plainFallback = false
    private var startedBefore = 0
    private var finishedBefore = 0
    private var cancelledBefore = 0
    private var baseStarted = 0
    private var baseFinished = 0
    private var baseCancelled = 0

    private val secondId = second.mediaStoreId.toString()

    private val roundLabel = label(13f)
    private val big = label(22f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }
    private val hint = label(14f)
    private val statusBox = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (14 * density).toInt()
        setPadding(pad, pad, pad, pad)
        addView(roundLabel)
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
            activity.setupDialogStuff(ScrollView(activity).apply { addView(root) }, this, R.string.automix_jump_test) { shown ->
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

    /** The newest handover decision, to say why a round failed. */
    private fun lastWhy(): String {
        val line = AnalysisLog.dumpDecisions().lines().lastOrNull { it.isNotBlank() }
        val text = line?.substringAfter(' ')
        return text ?: AutomixLive.lastCancel.ifEmpty { "no reason logged" }
    }

    // ---- Getting ready: Automix on, both songs analysed, the plan known ----

    private fun prepare() {
        if (!app.config.automixEnabled) return problem("Automix is off. Turn it on in Settings, then try again.")
        Thread {
            AnalysisLog.clear()
            AnalysisLog.note("Jump test: ${first.title} -> ${second.title}")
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
            val partial = out.analysedSeconds + 1.0 < out.durationSeconds
            val plan = if (partial) {
                AutomixPlanner.fallbackCrossfade(out.durationSeconds, analyses[1].durationSeconds, analyses[1], "song 1 only analysed in part")
            } else {
                AutomixPlanner.plan(out, analyses[1])
            }
            plainFallback = partial
            val durationMs = (out.durationSeconds * 1000).toLong()
            overlapMs = (plan.overlapSeconds * 1000).toLong()
            AnalysisLog.note("Jump test: ${plan.describe()}")
            leaveMs = if (plan.tier == AutomixPlanner.Tier.BEAT_MATCHED) {
                (plan.outgoingStartSeconds * 1000).toLong()
            } else {
                min((plan.outgoingStartSeconds * 1000).toLong(), durationMs - overlapMs - 200L)
            }
            AnalysisLog.note("Jump test: leave at $leaveMs ms, overlap $overlapMs ms")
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
        AnalysisLog.note("Jump test not run: $message")
        setStatus("Cannot run the test", message, false)
        stopButton.setText(org.fossify.commons.R.string.close)
    }

    // ---- The script ----

    private fun begin() {
        val c = controller ?: return
        baseStarted = AutomixLive.started
        baseFinished = AutomixLive.finished
        baseCancelled = AutomixLive.cancelled
        val items = listOf(first, second).toMediaItemsFast()

        fun round(name: String, target: Long, what: String): Round {
            val to = max(target, 0L)
            return Round(
                name,
                listOf(
                    Step("Playing song 1 for 3 s", "Listen: just the song playing normally.", timeoutMs = 20_000, enter = {
                        c.setMediaItems(items, 0, 0L)
                        c.prepare()
                        c.play()
                    }, done = { it >= 3000 && c.isPlaying }),
                    Step("Jumping to ${clock(to)} ($what)", "The test moved the seek bar for you.", enter = {
                        AutomixLive.lastCancel = ""
                        startedBefore = AutomixLive.started
                        finishedBefore = AutomixLive.finished
                        cancelledBefore = AutomixLive.cancelled
                        AnalysisLog.note("Jump test: $name, jumping to $to ms")
                        c.seekTo(to)
                    }, done = { it >= 1200 }),
                    Step("Waiting for the blend", "A blend should start now or soon. Listen closely.", timeoutMs = 25_000, done = { AutomixLive.started > startedBefore }),
                    Step("TRANSITION NOW", "Song 1 should fade out while song 2 fades in. No hard cut.", mix = true, timeoutMs = 40_000, done = {
                        AutomixLive.finished > finishedBefore || AutomixLive.cancelled > cancelledBefore
                    }),
                    Step("Song 2 playing alone", "Transition is over. Song 2 should be at full volume.", done = { it >= 2000 }),
                ),
            ) {
                when {
                    AutomixLive.started <= startedBefore -> "no blend started: ${lastWhy()}"
                    AutomixLive.cancelled > cancelledBefore -> "the blend was cancelled: ${AutomixLive.lastCancel.ifEmpty { lastWhy() }}"
                    AutomixLive.finished <= finishedBefore -> "the blend did not finish"
                    c.currentMediaItem?.mediaId != secondId -> "song 2 is not the one playing"
                    else -> null
                }
            }
        }

        rounds = listOf(
            round("Round 1: just before the blend", leaveMs - 4000L, "4 s before the blend"),
            round("Round 2: onto the start point", leaveMs, "the start of the blend"),
            round("Round 3: middle of the blend", leaveMs + overlapMs / 2, "the middle of the blend"),
            round("Round 4: near the end of the blend", max(leaveMs + overlapMs / 2, leaveMs + overlapMs - 2500L), "near the end of the blend"),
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
        AnalysisLog.note("Jump test: ${rounds[roundIndex].name} / ${step.text}")
    }

    private fun tick() {
        val c = controller ?: return
        val step = rounds[roundIndex].steps[stepIndex]
        val elapsed = SystemClock.uptimeMillis() - stepStartedAt

        val fading = AutomixLive.phase == "fading"
        val onFirst = c.currentMediaItem?.mediaId != secondId
        bar1.progress = ((if (fading) AutomixLive.outgoing else if (onFirst) 1f else 0f) * 100).toInt()
        bar2.progress = ((if (fading) AutomixLive.incoming else if (onFirst) 0f else 1f) * 100).toInt()
        val duration = c.duration
        position.text = "Now at ${clock(c.currentPosition)}" + (if (duration > 0) " of ${clock(duration)}" else "") +
            "  \u00B7  blend window ${clock(leaveMs)}\u2013${clock(leaveMs + overlapMs)}"

        if (step.done(elapsed)) {
            nextStep()
        } else if (step.timeoutMs > 0 && elapsed > step.timeoutMs) {
            failure = failure ?: "\"${step.text}\" did not happen in time (${lastWhy()})"
            endRound()
        }
    }

    private fun nextStep() {
        stepIndex++
        if (stepIndex >= rounds[roundIndex].steps.size) endRound() else startStep()
    }

    private fun endRound() {
        val round = rounds[roundIndex]
        val reason = failure ?: round.verdict()
        val line = "${round.name}: " + (if (reason == null) "Pass" else "FAIL ($reason)")
        results += line
        AnalysisLog.note("Jump test result, $line")
        AnalysisLog.decision("Jump test result, $line")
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
            appendLine("JUMP TEST")
            appendLine("Song 1: ${first.title}")
            appendLine("Song 2: ${second.title}")
            appendLine("Blend window ${clock(leaveMs)}-${clock(leaveMs + overlapMs)}" + (if (plainFallback) " (song 1 only analysed in part)" else ""))
            appendLine()
            results.forEach { appendLine(it) }
            appendLine()
            append("Blends started ${AutomixLive.started - baseStarted}, finished ${AutomixLive.finished - baseFinished}, cancelled ${AutomixLive.cancelled - baseCancelled}")
        }
        AnalysisLog.note(summary)
        val allPassed = results.all { it.endsWith("Pass") }
        setStatus(if (allPassed) "Test finished: all passed" else "Test finished: something failed", "Results and logs were copied. Paste them to Claude.", false)
        roundLabel.text = ""
        stepsBox.removeAllViews()
        results.forEach { stepsBox.addView(label(14f).apply { text = it }) }
        stopButton.setText(org.fossify.commons.R.string.close)
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Automix jump test", summary + "\n\n" + AutomixDebug.report(app)))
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
        const val ANALYSIS_MAX_SECONDS = 600.0
    }
}
