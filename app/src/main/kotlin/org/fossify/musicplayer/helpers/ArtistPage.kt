package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config

/** Settings of the artist page (Settings - Appearance - Artist page). Stored as "artistpage_<key>". */
object ArtistPage {
    const val KEY_ANIM = "anim"
    const val KEY_PRESS = "press"
    const val KEY_CORNERS = "corners"

    val settings = listOf(
        GlassSetting(KEY_ANIM, R.string.ap_anim, 0, 1, 1, "", R.string.ap_group_anim, GlassSetting.SWITCH),
        GlassSetting(KEY_PRESS, R.string.ap_press, 0, 1, 1, "", R.string.ap_group_anim, GlassSetting.SWITCH),
        GlassSetting(KEY_CORNERS, R.string.ap_corners, 0, 26, 10, "dp", R.string.ap_group_look),
    )

    fun setting(key: String) = settings.first { it.key == key }
}

class ArtistPageStyle(
    val animate: Boolean,
    val press: Boolean,
    val cornersDp: Int,
    /** The next numbers are the Window animation settings (the same ones as SPICaMusic uses). */
    val staggerMs: Int,
    val riseDp: Int,
    val entranceStiffness: Float,
    val entranceDamping: Float,
    val pressScale: Float,
    val pressStiffness: Float,
    val pressDamping: Float,
) {
    /** How long the entrance of the first items lasts, with a little extra. */
    val totalMs: Long
        get() = staggerMs * 10L + SpringCurve(entranceStiffness, entranceDamping, 0.01f).durationMs + 150L

    companion object {
        val DEFAULT = ArtistPageStyle(true, true, 10, 55, 28, 380f, 0.75f, 0.95f, 1100f, 0.5f)

        fun from(context: Context): ArtistPageStyle {
            val config = context.config
            WindowAnim.migrate(config)
            fun int(key: String) = config.getArtistPageValue(key, ArtistPage.setting(key).def)
            fun wa(key: String) = config.getWindowAnimValue(key, WindowAnim.setting(key).def)
            return ArtistPageStyle(
                animate = int(ArtistPage.KEY_ANIM) == 1,
                press = int(ArtistPage.KEY_PRESS) == 1,
                cornersDp = int(ArtistPage.KEY_CORNERS),
                staggerMs = wa(WindowAnim.KEY_ENTRANCE_STAGGER),
                riseDp = wa(WindowAnim.KEY_ENTRANCE_RISE),
                entranceStiffness = wa(WindowAnim.KEY_ENTRANCE_STIFFNESS).toFloat(),
                entranceDamping = wa(WindowAnim.KEY_ENTRANCE_DAMPING) / 100f,
                pressScale = wa(WindowAnim.KEY_PRESS_SCALE) / 100f,
                pressStiffness = wa(WindowAnim.KEY_PRESS_STIFFNESS).toFloat(),
                pressDamping = wa(WindowAnim.KEY_PRESS_DAMPING) / 100f,
            )
        }
    }
}
