package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import java.util.Locale

class PlayerValues(private val values: Map<String, Int>) {
    operator fun get(key: String): Int = values[key] ?: 0
}

object PlayerStyle {
    const val UNIT_POS = "pos"
    const val UNIT_ONOFF = "onoff"
    const val KEY_ALBUM_OUTLINE_WIDTH = "album_outline_width"
    const val DEFAULT_ORDER = "0,1,2"

    const val ICON_SHUFFLE = 0
    const val ICON_QUEUE = 1
    const val ICON_REPEAT = 2

    val settings = listOf(
        BarSetting("album_size", R.string.pl_album_size, 160, 400, 320, " dp", R.string.pl_group_album),
        BarSetting("album_radius", R.string.pl_album_radius, 0, 60, 22, " dp", R.string.pl_group_album),
        BarSetting("album_outline_width", R.string.pl_album_outline_width, 0, 100, 0, " dp", R.string.pl_group_album),
        BarSetting("album_outline_strength", R.string.pl_album_outline_strength, 0, 100, 25, "%", R.string.pl_group_album),
        BarSetting("album_padding", R.string.pl_album_padding, 0, 40, 6, " dp", R.string.pl_group_album),
        BarSetting("album_shadow_size", R.string.pl_album_shadow_size, 0, 40, 14, " dp", R.string.pl_group_album),
        BarSetting("album_shadow_strength", R.string.pl_album_shadow_strength, 0, 100, 40, "%", R.string.pl_group_album),
        BarSetting("album_position", R.string.pl_album_position, 0, 2, 1, "pos", R.string.pl_group_album),
        BarSetting("title_size", R.string.pl_title_size, 14, 34, 24, " sp", R.string.pl_group_text),
        BarSetting("title_bold", R.string.pl_title_bold, 0, 1, 0, "onoff", R.string.pl_group_text),
        BarSetting("artist_size", R.string.pl_artist_size, 10, 30, 18, " sp", R.string.pl_group_text),
        BarSetting("lyrics_size", R.string.pl_lyrics_size, 12, 26, 16, " sp", R.string.pl_group_text),
        BarSetting("title_position", R.string.pl_title_position, 0, 2, 0, "pos", R.string.pl_group_text),
        BarSetting("artist_position", R.string.pl_artist_position, 0, 2, 0, "pos", R.string.pl_group_text),
        BarSetting("time_size", R.string.pl_time_size, 10, 24, 14, " sp", R.string.pl_group_time),
        BarSetting("time_current_x", R.string.pl_time_current_x, -100, 100, 0, " dp", R.string.pl_group_time),
        BarSetting("time_current_y", R.string.pl_time_current_y, -100, 100, 0, " dp", R.string.pl_group_time),
        BarSetting("time_total_x", R.string.pl_time_total_x, -100, 100, 0, " dp", R.string.pl_group_time),
        BarSetting("time_total_y", R.string.pl_time_total_y, -100, 100, 0, " dp", R.string.pl_group_time),
        BarSetting("mix_label_y", R.string.pl_mix_label_y, -100, 100, 0, " dp", R.string.pl_group_time),
        BarSetting("icon_like", R.string.pl_icon_like, 16, 40, 24, " dp", R.string.pl_group_icons),
        BarSetting("icon_controls", R.string.pl_icon_controls, 20, 56, 36, " dp", R.string.pl_group_icons),
        BarSetting("rows_gap", R.string.pl_rows_gap, 6, 60, 24, " dp", R.string.pl_group_icons),
        BarSetting("show_speed", R.string.pl_show_speed, 0, 1, 1, "onoff", R.string.pl_group_icons),
        BarSetting("show_next", R.string.pl_show_next, 0, 1, 0, "onoff", R.string.pl_group_icons),
        BarSetting("pill_width", R.string.pl_pill_width, 80, 220, 110, " dp", R.string.pl_group_pills),
        BarSetting("pill_height", R.string.pl_pill_height, 36, 80, 54, " dp", R.string.pl_group_pills),
        BarSetting("pill_radius", R.string.pl_pill_radius, 0, 40, 27, " dp", R.string.pl_group_pills),
        BarSetting("icon_bottom", R.string.pl_icon_bottom, 16, 40, 26, " dp", R.string.pl_group_pills),
        BarSetting("pill_divider", R.string.pl_pill_divider, 0, 1, 0, "onoff", R.string.pl_group_pills),
        BarSetting("pill_divider_gap", R.string.pl_pill_divider_gap, 0, 12, 4, " dp", R.string.pl_group_pills),
        BarSetting("pill_divider_radius", R.string.pl_pill_divider_radius, 0, 20, 8, " dp", R.string.pl_group_pills),
        BarSetting("pill_swap", R.string.pl_pill_swap, 0, 1, 0, "onoff", R.string.pl_group_pills),
        BarSetting("volume_icon_size", R.string.pl_volume_icon_size, 14, 40, 24, " dp", R.string.pl_group_volume),
        BarSetting("volume_gap", R.string.pl_volume_gap, 0, 40, 12, " dp", R.string.pl_group_volume),
        BarSetting("volume_bar_thickness", R.string.pl_volume_bar_thickness, 2, 16, 6, " dp", R.string.pl_group_volume),
        BarSetting("bar_thickness", R.string.pl_bar_thickness, 3, 16, 6, " dp", R.string.pl_group_bars),
        BarSetting("side_padding", R.string.pl_side_padding, 10, 40, 22, " dp", R.string.pl_group_padding),
        BarSetting("pad_top", R.string.pl_pad_top, 0, 60, 16, " dp", R.string.pl_group_padding),
        BarSetting("pad_bottom", R.string.pl_pad_bottom, 0, 60, 14, " dp", R.string.pl_group_padding),
        BarSetting("pad_title_top", R.string.pl_pad_title_top, 0, 50, 18, " dp", R.string.pl_group_padding),
        BarSetting("pad_text_sides", R.string.pl_pad_text_sides, 0, 40, 0, " dp", R.string.pl_group_padding),
        BarSetting("pad_lyrics_top", R.string.pl_pad_lyrics_top, 0, 50, 16, " dp", R.string.pl_group_padding),
        BarSetting("pad_lyrics_sides", R.string.pl_pad_lyrics_sides, 0, 40, 0, " dp", R.string.pl_group_padding),
        BarSetting("pad_progress_sides", R.string.pl_pad_progress_sides, 0, 40, 0, " dp", R.string.pl_group_padding),
        BarSetting("pad_controls_sides", R.string.pl_pad_controls_sides, 0, 60, 0, " dp", R.string.pl_group_padding),
        BarSetting("pad_volume_sides", R.string.pl_pad_volume_sides, 0, 40, 0, " dp", R.string.pl_group_padding),
        BarSetting("pad_bottom_sides", R.string.pl_pad_bottom_sides, 0, 40, 0, " dp", R.string.pl_group_padding),
        BarSetting("album_x", R.string.pl_album_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("album_y", R.string.pl_album_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("title_x", R.string.pl_title_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("title_y", R.string.pl_title_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("artist_x", R.string.pl_artist_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("artist_y", R.string.pl_artist_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("like_x", R.string.pl_like_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("like_y", R.string.pl_like_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("more_x", R.string.pl_more_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("more_y", R.string.pl_more_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("lyrics_x", R.string.pl_lyrics_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("lyrics_y", R.string.pl_lyrics_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("progress_x", R.string.pl_progress_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("progress_y", R.string.pl_progress_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("controls_x", R.string.pl_controls_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("controls_y", R.string.pl_controls_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("volume_x", R.string.pl_volume_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("volume_y", R.string.pl_volume_y, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("bottom_x", R.string.pl_bottom_x, -100, 100, 0, " dp", R.string.pl_group_position),
        BarSetting("bottom_y", R.string.pl_bottom_y, -100, 100, 0, " dp", R.string.pl_group_position),
    )

    fun values(context: Context): PlayerValues {
        val cfg = context.config
        return PlayerValues(settings.associate { it.key to cfg.getPlayerValue(it.key, it.def) })
    }

    fun order(context: Context): List<Int> {
        val parsed = context.config.playerIconOrder.split(",").mapNotNull { it.trim().toIntOrNull() }
        return if (parsed.sorted() == listOf(ICON_SHUFFLE, ICON_QUEUE, ICON_REPEAT)) {
            parsed
        } else {
            listOf(ICON_SHUFFLE, ICON_QUEUE, ICON_REPEAT)
        }
    }

    fun format(context: Context, setting: BarSetting, value: Int): String {
        return when {
            setting.unit == UNIT_POS -> context.getString(
                when (value) {
                    0 -> R.string.pl_left
                    2 -> R.string.pl_right
                    else -> R.string.pl_center
                }
            )

            setting.unit == UNIT_ONOFF -> context.getString(if (value == 0) R.string.pl_off else R.string.pl_on)
            setting.key == KEY_ALBUM_OUTLINE_WIDTH -> String.format(Locale.US, "%.1f dp", value / 10f)
            else -> "$value${setting.unit}"
        }
    }
}
