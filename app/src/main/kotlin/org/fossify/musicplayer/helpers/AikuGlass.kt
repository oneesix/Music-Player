package org.fossify.musicplayer.helpers

import org.fossify.musicplayer.R

/**
 * Liquid glass for the Aiku body. It is the same engine as Settings - Liquid glass, with its own saved
 * values ("aiku_glass_<key>"), so changing one never changes the other. The "apply to" switches are left
 * out, because the glass only applies to Aiku here. The surface tint starts at 0, since Aiku has its own colors.
 */
object AikuGlass {
    const val KEY_CENTER_OPACITY = "aiku_center_opacity"
    const val KEY_EDGE_OPACITY = "aiku_edge_opacity"

    private val hidden = setOf(LiquidGlass.KEY_TOP, LiquidGlass.KEY_STRIP, LiquidGlass.KEY_BOTTOM)

    val settings: List<GlassSetting> = buildList {
        val engine = LiquidGlass.settings.filter { it.key !in hidden }
        add(engine.first { it.key == LiquidGlass.KEY_ENABLED })
        add(GlassSetting(KEY_CENTER_OPACITY, R.string.ai_center_opacity, 0, 100, 45, "%", R.string.ai_group_glass_opacity))
        add(GlassSetting(KEY_EDGE_OPACITY, R.string.ai_edge_opacity, 0, 100, 85, "%", R.string.ai_group_glass_opacity))
        engine.filter { it.key != LiquidGlass.KEY_ENABLED }.forEach { setting ->
            if (setting.key == LiquidGlass.KEY_TINT) {
                add(
                    GlassSetting(
                        setting.key, setting.label, setting.min, setting.max, 0, setting.unit,
                        setting.group, setting.type, setting.choices, setting.scale
                    )
                )
            } else {
                add(setting)
            }
        }
    }

    /** The setting of Aiku's glass; the keys that are not shown (top, strip, bottom) fall back to the engine's. */
    fun setting(key: String): GlassSetting = settings.firstOrNull { it.key == key } ?: LiquidGlass.setting(key)
}
