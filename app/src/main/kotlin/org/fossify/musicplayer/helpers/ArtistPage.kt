package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config

/** Settings of the artist page (Settings - Appearance - Artist page). Stored as "artistpage_<key>". */
object ArtistPage {
    const val KEY_ANIM = "anim"
    const val KEY_PRESS = "press"
    const val KEY_DELAY_MS = "delay_ms"
    const val KEY_ENTER_MS = "enter_ms"
    const val KEY_STAGGER_MS = "stagger_ms"
    const val KEY_RISE = "rise"
    const val KEY_CORNERS = "corners"

    val settings = listOf(
        GlassSetting(KEY_ANIM, R.string.ap_anim, 0, 1, 1, "", R.string.ap_group_anim, GlassSetting.SWITCH),
        GlassSetting(KEY_PRESS, R.string.ap_press, 0, 1, 1, "", R.string.ap_group_anim, GlassSetting.SWITCH),
        GlassSetting(KEY_DELAY_MS, R.string.ap_delay, 0, 600, 150, "ms", R.string.ap_group_anim),
        GlassSetting(KEY_ENTER_MS, R.string.ap_enter, 0, 1200, 420, "ms", R.string.ap_group_anim),
        GlassSetting(KEY_STAGGER_MS, R.string.ap_stagger, 0, 100, 28, "ms", R.string.ap_group_anim),
        GlassSetting(KEY_RISE, R.string.ap_rise, 0, 60, 22, "dp", R.string.ap_group_anim),
        GlassSetting(KEY_CORNERS, R.string.ap_corners, 0, 26, 10, "dp", R.string.ap_group_look),
    )

    fun setting(key: String) = settings.first { it.key == key }
}

class ArtistPageStyle(
    val animate: Boolean,
    val press: Boolean,
    val delayMs: Int,
    val enterMs: Int,
    val staggerMs: Int,
    val riseDp: Int,
    val cornersDp: Int,
) {
    /** How long the entrance of the first items lasts, with a little extra. */
    val totalMs: Long
        get() = delayMs + enterMs + staggerMs * 12L + 150L

    companion object {
        val DEFAULT = ArtistPageStyle(true, true, 150, 420, 28, 22, 10)

        fun from(context: Context): ArtistPageStyle {
            val config = context.config
            fun int(key: String) = config.getArtistPageValue(key, ArtistPage.setting(key).def)
            return ArtistPageStyle(
                animate = int(ArtistPage.KEY_ANIM) == 1,
                press = int(ArtistPage.KEY_PRESS) == 1,
                delayMs = int(ArtistPage.KEY_DELAY_MS),
                enterMs = int(ArtistPage.KEY_ENTER_MS),
                staggerMs = int(ArtistPage.KEY_STAGGER_MS),
                riseDp = int(ArtistPage.KEY_RISE),
                cornersDp = int(ArtistPage.KEY_CORNERS),
            )
        }
    }
}
