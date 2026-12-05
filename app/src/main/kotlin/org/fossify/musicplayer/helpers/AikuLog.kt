package org.fossify.musicplayer.helpers

import android.content.Context
import android.util.Log
import java.io.File

/** Keeps the last crash or Aiku error as text, so it can be read in Settings - Feature - Aiku and sent for a fix. */
object AikuLog {
    private fun file(context: Context) = File(context.applicationContext.filesDir, "last_crash.txt")

    fun save(context: Context, throwable: Throwable) {
        try {
            file(context).writeText(Log.getStackTraceString(throwable))
        } catch (e: Exception) {
            // nothing more can be done here
        }
    }

    fun read(context: Context): String? {
        return try {
            file(context).takeIf { it.exists() }?.readText()?.take(6000)
        } catch (e: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (e: Exception) {
            // ignore
        }
    }
}
