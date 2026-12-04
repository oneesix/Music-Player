package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.commons.extensions.getBottomNavigationBackgroundColor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config

/** Settings of the Haze blur behind the bottom bar. Stored as "haze_bottom_<key>". */
object HazeBlur {
    const val KEY_ENABLED = "enabled"
    const val KEY_BLUR = "blur"
    const val KEY_TINT = "tint"
    const val KEY_NOISE = "noise"
    const val KEY_HEIGHT = "height"
    const val KEY_PROGRESSIVE = "progressive"
    const val KEY_START = "start"
    const val KEY_END = "end"

    val settings = listOf(
        GlassSetting(KEY_ENABLED, R.string.hz_enabled, 0, 1, 0, "", R.string.hz_group_bottom, GlassSetting.SWITCH),
        GlassSetting(KEY_BLUR, R.string.hz_blur, 0, 60, 20, "dp", R.string.hz_group_bottom),
        GlassSetting(KEY_TINT, R.string.hz_tint, 0, 100, 55, "%", R.string.hz_group_bottom),
        GlassSetting(KEY_NOISE, R.string.hz_noise, 0, 40, 10, "%", R.string.hz_group_bottom),
        GlassSetting(KEY_HEIGHT, R.string.hz_height, -40, 150, 0, "dp", R.string.hz_group_bottom),
        GlassSetting(KEY_PROGRESSIVE, R.string.hz_progressive, 0, 1, 0, "", R.string.hz_group_progressive, GlassSetting.SWITCH),
        GlassSetting(KEY_START, R.string.hz_start, 0, 100, 40, "%", R.string.hz_group_progressive),
        GlassSetting(KEY_END, R.string.hz_end, 0, 100, 100, "%", R.string.hz_group_progressive),
    )

    /** The same settings for the haze blur behind the top bar. Stored as "haze_top_<key>". */
    val topSettings = listOf(
        GlassSetting(KEY_ENABLED, R.string.hz_enabled_top, 0, 1, 0, "", R.string.hz_group_top, GlassSetting.SWITCH),
        GlassSetting(KEY_BLUR, R.string.hz_blur, 0, 60, 20, "dp", R.string.hz_group_top),
        GlassSetting(KEY_TINT, R.string.hz_tint, 0, 100, 55, "%", R.string.hz_group_top),
        GlassSetting(KEY_NOISE, R.string.hz_noise, 0, 40, 10, "%", R.string.hz_group_top),
        GlassSetting(KEY_HEIGHT, R.string.hz_height, -40, 150, 0, "dp", R.string.hz_group_top),
        GlassSetting(KEY_PROGRESSIVE, R.string.hz_progressive, 0, 1, 1, "", R.string.hz_group_progressive_top, GlassSetting.SWITCH),
        GlassSetting(KEY_START, R.string.hz_start, 0, 100, 40, "%", R.string.hz_group_progressive_top),
        GlassSetting(KEY_END, R.string.hz_end, 0, 100, 100, "%", R.string.hz_group_progressive_top),
    )

    fun setting(key: String) = settings.first { it.key == key }

    fun topSetting(key: String) = topSettings.first { it.key == key }
}

data class HazeBottomStyle(
    val enabled: Boolean,
    val blurDp: Float,
    val tint: Float,
    val noise: Float,
    val heightOffsetDp: Float,
    val progressive: Boolean,
    /** Percent of the area height, counted from the bottom: the blur is full strength up to here. */
    val startPercent: Int,
    /** Percent of the area height, counted from the bottom: the blur is gone from here up. */
    val endPercent: Int,
    val tintColor: Int,
    val backgroundColor: Int,
    val textColor: Int,
    /** True for the top haze: the percents are then counted from the top edge. */
    val fromTop: Boolean = false,
) {
    companion object {
        fun from(context: Context): HazeBottomStyle {
            val config = context.config
            fun int(key: String) = config.getHazeValue(key, HazeBlur.setting(key).def)

            return HazeBottomStyle(
                enabled = int(HazeBlur.KEY_ENABLED) == 1,
                blurDp = int(HazeBlur.KEY_BLUR).toFloat(),
                tint = int(HazeBlur.KEY_TINT) / 100f,
                noise = int(HazeBlur.KEY_NOISE) / 100f,
                heightOffsetDp = int(HazeBlur.KEY_HEIGHT).toFloat(),
                progressive = int(HazeBlur.KEY_PROGRESSIVE) == 1,
                startPercent = int(HazeBlur.KEY_START),
                endPercent = int(HazeBlur.KEY_END),
                tintColor = context.getBottomNavigationBackgroundColor(),
                backgroundColor = context.getProperBackgroundColor(),
                textColor = context.getProperTextColor(),
            )
        }

        fun fromTop(context: Context): HazeBottomStyle {
            val config = context.config
            fun int(key: String) = config.getHazeTopValue(key, HazeBlur.topSetting(key).def)

            return HazeBottomStyle(
                enabled = int(HazeBlur.KEY_ENABLED) == 1,
                blurDp = int(HazeBlur.KEY_BLUR).toFloat(),
                tint = int(HazeBlur.KEY_TINT) / 100f,
                noise = int(HazeBlur.KEY_NOISE) / 100f,
                heightOffsetDp = int(HazeBlur.KEY_HEIGHT).toFloat(),
                progressive = int(HazeBlur.KEY_PROGRESSIVE) == 1,
                startPercent = int(HazeBlur.KEY_START),
                endPercent = int(HazeBlur.KEY_END),
                tintColor = context.getBottomNavigationBackgroundColor(),
                backgroundColor = context.getProperBackgroundColor(),
                textColor = context.getProperTextColor(),
                fromTop = true,
            )
        }
    }
}
