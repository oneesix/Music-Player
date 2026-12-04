package org.fossify.musicplayer.helpers

import android.widget.TextView
import org.fossify.musicplayer.extensions.config

/**
 * Colors "second text" (artist, album, track counts). With the separate color switched on it uses
 * the chosen color at full strength, otherwise it keeps the faded look with [fadeAlpha].
 */
fun TextView.applySecondText(mainColor: Int, fadeAlpha: Float) {
    val cfg = context.config
    if (cfg.useSecondTextColor) {
        setTextColor(cfg.secondTextColor)
        alpha = 1f
    } else {
        setTextColor(mainColor)
        alpha = fadeAlpha
    }
}
