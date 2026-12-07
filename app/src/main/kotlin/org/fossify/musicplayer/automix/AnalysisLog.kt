package org.fossify.musicplayer.automix

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Where the analysis code reports what happened. Everything is also kept in memory (the latest
 * lines only) so a failed run can be copied out of the app and read.
 */
object AnalysisLog {
    private const val TAG = "Automix"
    private const val MAX_LINES = 300

    private const val MAX_DECISIONS = 200
    private const val MAX_SEEN = 60

    private val lines = ArrayDeque<String>()

    // The permanent handover log: one line per decision. It is separate from [lines] so the test
    // screens clearing the step log, or busy blend lines pushing it out, never lose it. All of it is
    // guarded by the same lock as [lines] (the clock is shared).
    private val decisions = ArrayDeque<String>()
    private val seenOnce = LinkedHashSet<String>()
    private var decisionFile: File? = null
    private var unsaved = 0
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun warn(message: String, error: Throwable? = null) {
        Log.w(TAG, message, error)
        note(message + (error?.let { " | ${it.javaClass.simpleName}: ${it.message}" } ?: ""))
    }

    fun note(message: String) {
        synchronized(lines) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast("${clock.format(Date())} $message")
        }
    }

    fun clear() = synchronized(lines) { lines.clear() }

    /** Keeps the handover log in [file] too, so it survives the app being closed. Call once. */
    fun attachDecisionFile(file: File) {
        synchronized(lines) {
            if (decisionFile != null) return
            decisionFile = file
            runCatching {
                file.parentFile?.mkdirs()
                if (file.isFile) file.readLines().takeLast(MAX_DECISIONS).forEach { decisions.addLast(it) }
            }
            val marker = "${clock.format(Date())} ---- new run ----"
            if (decisions.size >= MAX_DECISIONS) decisions.removeFirst()
            decisions.addLast(marker)
            persist(marker)
        }
    }

    /**
     * One handover decision. With an [onceKey] the line is written only the first time that key is
     * seen (until [resetDecisionDedupe]), so a check that runs every few hundred milliseconds does
     * not repeat itself.
     */
    fun decision(message: String, onceKey: String? = null) {
        synchronized(lines) {
            if (onceKey != null) {
                if (!seenOnce.add(onceKey)) return
                if (seenOnce.size > MAX_SEEN) seenOnce.remove(seenOnce.first())
            }
            val line = "${clock.format(Date())} $message"
            if (decisions.size >= MAX_DECISIONS) decisions.removeFirst()
            decisions.addLast(line)
            persist(line)
        }
        Log.i(TAG, message)
    }

    /** Lets the once-only decision lines be written again, for example after a seek. */
    fun resetDecisionDedupe() = synchronized(lines) { seenOnce.clear() }

    fun dumpDecisions(): String = synchronized(lines) { decisions.joinToString("\n") }

    private fun persist(line: String) {
        val file = decisionFile ?: return
        runCatching {
            unsaved++
            if (unsaved >= MAX_DECISIONS / 2) {
                file.writeText(decisions.joinToString("\n") + "\n")
                unsaved = 0
            } else {
                file.appendText(line + "\n")
            }
        }
    }

    fun dump(): String = synchronized(lines) { lines.joinToString("\n") }
}
