package org.fossify.musicplayer.helpers

import android.view.View
import androidx.media3.common.MediaItem

/** What the player needs from a lyrics view, so the engine can be swapped. */
interface LyricsHost {
    val view: View
    fun refreshSettings()
    fun setTrack(item: MediaItem?)
    fun onSample(positionMs: Long)
    fun setSafeArea(top: Int, bottom: Int)
    fun setPlaying(isPlaying: Boolean, playbackSpeed: Float) {}
}
