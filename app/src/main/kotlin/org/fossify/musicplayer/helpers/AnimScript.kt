package org.fossify.musicplayer.helpers

import android.content.Context

/**
 * The steps of the automatic animation test, saved in their own preferences file.
 * A step is "A3" (open artist 3 from the artist list), "L2" (open album 2 on an artist page) or "B" (back, close the top page).
 */
object AnimScript {
    /** The example from the chat: artist 1, its albums 1 and 2, artist 2 twice, and so on. */
    const val DEFAULT = "A1,L1,B,L2,B,B,A2,B,A2,L2,B,B"

    private const val PREFS = "anim_test"
    private const val KEY_STEPS = "steps"
    private const val KEY_PAUSE = "pause_ms"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun steps(context: Context): List<String> {
        val text = prefs(context).getString(KEY_STEPS, DEFAULT) ?: DEFAULT
        return text.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun save(context: Context, steps: List<String>) {
        prefs(context).edit().putString(KEY_STEPS, steps.joinToString(",")).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_STEPS).apply()
    }

    /** How long the test waits after each step, so list animations are finished before the next one. */
    fun pauseMs(context: Context): Int = prefs(context).getInt(KEY_PAUSE, 900)

    fun setPauseMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_PAUSE, value).apply()
    }

    fun label(step: String): String = when (step.firstOrNull()) {
        'A' -> "Open artist ${step.drop(1)}"
        'L' -> "Open album ${step.drop(1)}"
        'B' -> "Back (close)"
        else -> step
    }
}
