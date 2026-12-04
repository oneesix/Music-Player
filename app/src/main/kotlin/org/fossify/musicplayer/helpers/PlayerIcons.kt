package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.ImageView
import androidx.annotation.DrawableRes
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Custom PNG icons for the player screen. Works like [BarIcons] but is stored in its own folder.
 */
object PlayerIcons {
    const val LIKE = "like"
    const val LIKED = "liked"
    const val MORE = "more"
    const val LYRICS = "lyrics"
    const val QUEUE = "queue"
    const val SHUFFLE = "shuffle"
    const val REPEAT = "repeat"
    const val REPEAT_ONE = "repeat_one"
    const val PREVIOUS = "previous"
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val NEXT = "next"
    const val SPEED = "speed"
    const val VOLUME_LOW = "volume_low"
    const val VOLUME_HIGH = "volume_high"

    val all = listOf(
        BarIcon(LIKE, R.string.pl_ci_like, R.drawable.ic_player_star),
        BarIcon(LIKED, R.string.pl_ci_liked, R.drawable.ic_player_star_filled),
        BarIcon(MORE, R.string.pl_ci_more, R.drawable.ic_bar_more),
        BarIcon(LYRICS, R.string.pl_ci_lyrics, R.drawable.ic_player_lyrics),
        BarIcon(QUEUE, R.string.pl_ci_queue, R.drawable.ic_player_queue),
        BarIcon(SHUFFLE, R.string.pl_ci_shuffle, R.drawable.ic_shuffle_vector),
        BarIcon(REPEAT, R.string.pl_ci_repeat, R.drawable.ic_repeat_playlist_vector),
        BarIcon(REPEAT_ONE, R.string.pl_ci_repeat_one, R.drawable.ic_repeat_one_song_vector),
        BarIcon(PREVIOUS, R.string.pl_ci_previous, R.drawable.ic_previous_vector),
        BarIcon(PLAY, R.string.pl_ci_play, R.drawable.ic_bar_play),
        BarIcon(PAUSE, R.string.pl_ci_pause, R.drawable.ic_bar_pause),
        BarIcon(NEXT, R.string.pl_ci_next, R.drawable.ic_next_vector),
        BarIcon(SPEED, R.string.pl_ci_speed, R.drawable.ic_playback_speed_vector),
        BarIcon(VOLUME_LOW, R.string.pl_ci_volume_low, R.drawable.ic_player_volume_low),
        BarIcon(VOLUME_HIGH, R.string.pl_ci_volume_high, R.drawable.ic_player_volume_high),
    )

    private const val MAX_ICON_SIZE = 256

    private fun file(context: Context, id: String) =
        File(File(context.filesDir, "player_icons"), "$id.png")

    fun hasCustom(context: Context, id: String) = file(context, id).exists()

    fun reset(context: Context, id: String) {
        file(context, id).delete()
    }

    /**
     * Shows the custom icon for [id] when there is one, otherwise [defaultRes].
     */
    fun show(
        view: ImageView,
        id: String,
        color: Int,
        @DrawableRes defaultRes: Int = all.first { it.id == id }.defaultRes,
    ) {
        val context = view.context
        val target = file(context, id)
        val bitmap = if (target.exists()) BitmapFactory.decodeFile(target.path) else null
        if (bitmap != null) {
            view.setImageBitmap(bitmap)
            if (context.config.playerTintIcons) {
                view.applyColorFilter(color)
            } else {
                view.clearColorFilter()
            }
        } else {
            view.setImageResource(defaultRes)
            view.applyColorFilter(color)
        }
    }

    fun save(context: Context, id: String, uri: Uri): BarIcons.SaveResult {
        return try {
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return BarIcons.SaveResult.FAILED

            if (bitmap.width != bitmap.height) {
                return BarIcons.SaveResult.NOT_SQUARE
            }

            val size = min(bitmap.width, MAX_ICON_SIZE)
            val scaled = if (size != bitmap.width) {
                Bitmap.createScaledBitmap(bitmap, size, size, true)
            } else {
                bitmap
            }

            val target = file(context, id)
            target.parentFile?.mkdirs()
            FileOutputStream(target).use {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            BarIcons.SaveResult.OK
        } catch (e: Exception) {
            BarIcons.SaveResult.FAILED
        }
    }
}
