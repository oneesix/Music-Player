package org.fossify.musicplayer.automix

import android.util.Log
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

    private val lines = ArrayDeque<String>()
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

    fun dump(): String = synchronized(lines) { lines.joinToString("\n") }
}
