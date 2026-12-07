package org.fossify.musicplayer.dialogs

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixAnalysis
import org.fossify.musicplayer.automix.AutomixAnalysisStore
import org.fossify.musicplayer.automix.AutomixAnalyzer
import org.fossify.musicplayer.automix.AutomixDebug
import org.fossify.musicplayer.automix.AutomixPlanner
import org.fossify.musicplayer.automix.GridTrust
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.models.Track

/**
 * Pick 2 to 6 songs from the library, run the test, and see how Automix would hand over from each
 * song to the next. The results and the full log are copied to the clipboard when it finishes.
 */
class AutomixTestDialog(private val activity: Activity) {

    private class Outcome(val analysis: AutomixAnalysis?, val error: String?)

    private val app = activity.applicationContext
    private val songs = ArrayList<Track>()
    private var running = false

    @Volatile
    private var cancelled = false

    private val textColor = activity.getProperTextColor()
    private val density = activity.resources.displayMetrics.density

    private val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val addButton = Button(activity).apply {
        setText(R.string.automix_test_add)
        setOnClickListener { addSong() }
    }
    private val runButton = Button(activity).apply {
        setText(R.string.automix_test_run)
        setOnClickListener { run() }
    }
    private val crossfadeButton = Button(activity).apply {
        setText(R.string.automix_crossfade_test)
        setOnClickListener {
            if (!running && songs.size == 2) AutomixCrossfadeTestDialog(activity, songs[0], songs[1])
        }
    }
    private val jumpButton = Button(activity).apply {
        setText(R.string.automix_jump_test)
        setOnClickListener {
            if (!running && songs.size == 2) AutomixJumpTestDialog(activity, songs[0], songs[1])
        }
    }
    private val progress = label()
    private val result = label().apply { setTextIsSelectable(true) }

    init {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * density).toInt()
            setPadding(pad, (8 * density).toInt(), pad, (8 * density).toInt())
            addView(label().apply { setText(R.string.automix_test_intro) })
            addView(listBox)
            addView(addButton)
            addView(runButton)
            addView(crossfadeButton)
            addView(label(12f).apply { setText(R.string.automix_crossfade_hint) })
            addView(jumpButton)
            addView(label(12f).apply { setText(R.string.automix_jump_hint) })
            addView(progress)
            addView(result)
        }
        refresh()
        activity.getAlertDialogBuilder().apply {
            activity.setupDialogStuff(ScrollView(activity).apply { addView(root) }, this, R.string.automix_test) { dialog ->
                dialog.setOnDismissListener { cancelled = true }
            }
        }
    }

    private fun label(sizeSp: Float = 14f) = TextView(activity).apply {
        setTextColor(textColor)
        textSize = sizeSp
        val pad = (6 * density).toInt()
        setPadding(0, pad, 0, pad)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

    private fun refresh() {
        listBox.removeAllViews()
        songs.forEachIndexed { index, track ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = label().apply {
                text = "${index + 1}. ${track.title} \u2013 ${track.artist} (${clock(track.duration)})"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val remove = label(18f).apply {
                text = "\u2715"
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding((12 * density).toInt(), paddingTop, (4 * density).toInt(), paddingBottom)
                setOnClickListener {
                    if (!running) {
                        songs.removeAt(index)
                        refresh()
                    }
                }
            }
            row.addView(name)
            row.addView(remove)
            listBox.addView(row)
        }
        addButton.isEnabled = !running && songs.size < MAX_SONGS
        runButton.isEnabled = !running && songs.size >= 2
        crossfadeButton.isEnabled = !running && songs.size == 2
        jumpButton.isEnabled = !running && songs.size == 2
    }

    private fun addSong() {
        ensureBackgroundThread {
            val tracks = activity.audioHelper.getAllTracks()
            activity.runOnUiThread {
                if (!activity.isFinishing) {
                    AutomixTrackPickerDialog(activity, tracks) { track ->
                        songs.add(track)
                        refresh()
                    }
                }
            }
        }
    }

    private fun run() {
        if (running || songs.size < 2) return
        running = true
        result.text = ""
        refresh()
        val chosen = ArrayList(songs)
        val threads = AutomixAnalyzer.threadsFor(app.config.automixPerformance)
        Thread {
            AnalysisLog.clear()
            val outcomes = chosen.mapIndexed { index, track ->
                setProgress(activity.getString(R.string.automix_test_progress, index + 1, chosen.size))
                analyse(track, threads)
            }
            setProgress(activity.getString(R.string.automix_test_planning))
            val summary = summarise(chosen, outcomes)
            AnalysisLog.note(summary)
            val report = AutomixDebug.report(app)
            activity.runOnUiThread {
                if (cancelled) return@runOnUiThread
                running = false
                progress.text = ""
                result.text = summary
                runButton.setText(R.string.automix_test_run_again)
                refresh()
                copy(report)
            }
        }.start()
    }

    private fun setProgress(text: String) {
        activity.runOnUiThread { if (!cancelled) progress.text = text }
    }

    private fun analyse(track: Track, threads: Int): Outcome {
        val uri = track.getUri()
        return try {
            val size = AutomixAnalysisStore.fileSize(app, uri)
            val saved = if (size > 0) AutomixAnalysisStore.load(app, uri, size) else null
            if (saved != null) {
                AnalysisLog.note("Using the saved analysis of ${track.title}")
                Outcome(saved, null)
            } else {
                val result = AutomixAnalyzer.computeAndStore(app, uri, size, threads, MAX_SECONDS) { cancelled }
                if (!result.fresh) AnalysisLog.note("Another analysis just finished ${track.title}; using it")
                Outcome(result.analysis, null)
            }
        } catch (e: Throwable) {
            AnalysisLog.warn("Analysis failed for ${track.title}", e)
            Outcome(null, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun summarise(chosen: List<Track>, outcomes: List<Outcome>): String = buildString {
        appendLine("SONGS")
        chosen.forEachIndexed { index, track ->
            append("${index + 1}. ${track.title}: ")
            val analysis = outcomes[index].analysis
            if (analysis == null) {
                appendLine("failed (${outcomes[index].error})")
            } else {
                val trust = GridTrust.check(analysis)
                val bpm = analysis.features?.bpm?.takeIf { it > 0 }?.let { "%.1f".format(it) } ?: "-"
                append("${clock(analysis.durationSeconds.toInt())}, $bpm BPM, key ${analysis.features?.key.orEmpty()}, ")
                append("${analysis.grid?.beats?.size ?: 0} beats, grid ")
                appendLine((if (trust.trusted) "trusted" else "NOT trusted") + " (${trust.reason})")
            }
        }
        appendLine()
        appendLine("HANDOVERS")
        for (index in 0 until chosen.size - 1) {
            append("${index + 1} -> ${index + 2}: ")
            val from = outcomes[index].analysis
            val to = outcomes[index + 1].analysis
            appendLine(
                if (from == null || to == null) "cannot plan, a song failed to analyse"
                else AutomixPlanner.plan(from, to).describe()
            )
        }
    }.trim()

    private fun copy(report: String) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Automix test", report))
        activity.toast(R.string.automix_test_copied)
    }

    private companion object {
        const val MAX_SONGS = 6
        const val MAX_SECONDS = 600.0
    }
}
