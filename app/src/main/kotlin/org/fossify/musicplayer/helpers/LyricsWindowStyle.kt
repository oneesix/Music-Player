package org.fossify.musicplayer.helpers

import org.fossify.musicplayer.R

object LyricsWindowStyle {
    val settings = listOf(
        BarSetting("lyw_top_haze", R.string.lyw_haze, 0, 1, 0, "onoff", R.string.lyw_group_top),
        BarSetting("lyw_top_blur", R.string.lyw_blur, 2, 40, 18, " dp", R.string.lyw_group_top),
        BarSetting("lyw_top_strength", R.string.lyw_strength, 0, 100, 100, "%", R.string.lyw_group_top),
        BarSetting("lyw_top_pos", R.string.lyw_top_pos, -60, 140, 16, " dp", R.string.lyw_group_top),
        BarSetting("lyw_top_fade", R.string.lyw_fade, 0, 160, 60, " dp", R.string.lyw_group_top),
        BarSetting("lyw_top_space", R.string.lyw_top_space, 0, 90, 28, " dp", R.string.lyw_group_top),
        BarSetting("lyw_side", R.string.lyw_side, 8, 60, 36, " dp", R.string.lyw_group_top),
        BarSetting("lyw_art", R.string.lyw_art, 0, 100, 60, " dp", R.string.lyw_group_top),
        BarSetting("lyw_radius", R.string.lyw_radius, 0, 50, 10, " dp", R.string.lyw_group_top),
        BarSetting("lyw_gap", R.string.lyw_gap, 0, 40, 18, " dp", R.string.lyw_group_top),
        BarSetting("lyw_title", R.string.lyw_title, 12, 28, 17, " sp", R.string.lyw_group_top),
        BarSetting("lyw_artist", R.string.lyw_artist, 10, 22, 14, " sp", R.string.lyw_group_top),
        BarSetting("lyw_center", R.string.lyw_center, 0, 1, 0, "onoff", R.string.lyw_group_top),
        BarSetting("lyw_u_cover", R.string.lyw_u_cover, -40, 60, 0, " dp", R.string.lyw_group_top),
        BarSetting("lyw_u_title", R.string.lyw_u_title, -40, 40, 0, " dp", R.string.lyw_group_top),
        BarSetting("lyw_u_artist", R.string.lyw_u_artist, -40, 40, 0, " dp", R.string.lyw_group_top),
        BarSetting("lyw_u_like", R.string.lyw_u_like, -40, 60, 0, " dp", R.string.lyw_group_top),
        BarSetting("lyw_u_more", R.string.lyw_u_more, -40, 60, 0, " dp", R.string.lyw_group_top),
        BarSetting("lyw_like", R.string.lyw_like, 0, 1, 1, "onoff", R.string.lyw_group_btn),
        BarSetting("lyw_more", R.string.lyw_more, 0, 1, 1, "onoff", R.string.lyw_group_btn),
        BarSetting("lyw_bottom_haze", R.string.lyw_haze, 0, 1, 0, "onoff", R.string.lyw_group_bot),
        BarSetting("lyw_bottom_blur", R.string.lyw_blur, 2, 40, 18, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_bottom_strength", R.string.lyw_strength, 0, 100, 100, "%", R.string.lyw_group_bot),
        BarSetting("lyw_bottom_pos", R.string.lyw_bottom_pos, -100, 140, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_bottom_fade", R.string.lyw_fade, 0, 160, 60, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_keep", R.string.lyw_keep, 0, 1, 0, "onoff", R.string.lyw_group_bot),
        BarSetting("lyw_wait", R.string.lyw_wait, 1, 15, 4, " s", R.string.lyw_group_bot),
        BarSetting("lyw_u_seek", R.string.lyw_u_seek, -80, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_u_time", R.string.lyw_u_time, -80, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_u_controls", R.string.lyw_u_controls, -40, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_u_volume", R.string.lyw_u_volume, -40, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_u_left", R.string.lyw_u_left, -14, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_u_right", R.string.lyw_u_right, -14, 60, 0, " dp", R.string.lyw_group_bot),
        BarSetting("lyw_speed", R.string.lyw_speed, 40, 200, 100, "%", R.string.lyw_group_anim)
    )
}
