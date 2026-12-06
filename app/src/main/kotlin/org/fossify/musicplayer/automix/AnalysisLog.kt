package org.fossify.musicplayer.automix

import android.util.Log

/** Where the analysis code reports things that went wrong but are not fatal. */
object AnalysisLog {
    private const val TAG = "Automix"

    fun warn(message: String, error: Throwable? = null) {
        Log.w(TAG, message, error)
    }
}
