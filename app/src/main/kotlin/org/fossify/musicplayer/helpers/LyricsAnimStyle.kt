package org.fossify.musicplayer.helpers

import org.fossify.musicplayer.R

/** Lyrics animation settings (Settings > Appearance > Lyrics animation). Stored like the other player values. */
object LyricsAnimStyle {
    val settings = listOf(
        BarSetting("lya_amll", R.string.lya_amll, 0, 1, 0, "onoff", R.string.lya_group_engine),
        BarSetting("lya_word", R.string.lya_word, 0, 1, 0, "onoff", R.string.lya_group_word),
        BarSetting("lya_wglow", R.string.lya_wglow, 0, 300, 0, "%", R.string.lya_group_word),
        BarSetting("lya_wlift", R.string.lya_wlift, 0, 300, 100, "%", R.string.lya_group_word),
        BarSetting("lya_size", R.string.lya_size, 60, 160, 100, "%", R.string.lya_group_text),
        BarSetting("lya_gap", R.string.lya_gap, 0, 300, 100, "%", R.string.lya_group_text),
        BarSetting("lya_inactive", R.string.lya_inactive, 5, 100, 20, "%", R.string.lya_group_text),
        BarSetting("lya_bg_opacity", R.string.lya_bg_opacity, 10, 100, 88, "%", R.string.lya_group_text),
        BarSetting("lya_blur", R.string.lya_blur, 0, 200, 100, "%", R.string.lya_group_anim),
        BarSetting("lya_spring", R.string.lya_spring, 0, 1, 1, "onoff", R.string.lya_group_anim),
        BarSetting("lya_scroll", R.string.lya_scroll, 0, 1, 1, "onoff", R.string.lya_group_anim),
        BarSetting("lya_speed", R.string.lya_speed, 25, 300, 100, "%", R.string.lya_group_anim),
        BarSetting("lya_postbg", R.string.lya_postbg, 0, 1, 0, "onoff", R.string.lya_group_layout)
    )
}
