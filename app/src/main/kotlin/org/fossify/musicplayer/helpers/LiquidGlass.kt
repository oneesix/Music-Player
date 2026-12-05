package org.fossify.musicplayer.helpers

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.TileMode
import org.fossify.commons.extensions.getBottomNavigationBackgroundColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import java.util.Locale

class GlassSetting(
    val key: String,
    @StringRes val label: Int,
    val min: Int,
    val max: Int,
    val def: Int,
    val unit: String,
    @StringRes val group: Int,
    val type: Int = SLIDER,
    val choices: List<Int> = emptyList(),
    val scale: Float = 1f,
) {
    companion object {
        const val SLIDER = 0
        const val SWITCH = 1
        const val CHOICE = 2
        const val COLOR = 3
    }
}

object LiquidGlass {
    const val KEY_ENABLED = "enabled"
    const val KEY_TOP = "top"
    const val KEY_STRIP = "strip"
    const val KEY_BOTTOM = "bottom"
    const val KEY_BLUR = "blur"
    const val KEY_BLUR_EDGE = "blur_edge"
    const val KEY_VIBRANCY = "vibrancy"
    const val KEY_SATURATION = "saturation"
    const val KEY_BRIGHTNESS = "brightness"
    const val KEY_CONTRAST = "contrast"
    const val KEY_BACKDROP_OPACITY = "backdrop_opacity"
    const val KEY_TINT = "tint"
    const val KEY_TINT_COLOR = "tint_color"
    const val KEY_REFRACTION_HEIGHT = "refraction_height"
    const val KEY_REFRACTION_AMOUNT = "refraction_amount"
    const val KEY_DEPTH = "depth"
    const val KEY_CHROMATIC = "chromatic"
    const val KEY_HL_STYLE = "hl_style"
    const val KEY_HL_WIDTH = "hl_width"
    const val KEY_HL_BLUR = "hl_blur"
    const val KEY_HL_OPACITY = "hl_opacity"
    const val KEY_HL_ANGLE = "hl_angle"
    const val KEY_HL_FALLOFF = "hl_falloff"
    const val KEY_OL_WIDTH = "ol_width"
    const val KEY_OL_OPACITY = "ol_opacity"
    const val KEY_OL_ANGLE = "ol_angle"
    const val KEY_OL_FALLOFF = "ol_falloff"
    const val KEY_OL_COLOR = "ol_color"
    const val KEY_SH_RADIUS = "sh_radius"
    const val KEY_SH_OFFSET = "sh_offset"
    const val KEY_SH_OPACITY = "sh_opacity"
    const val KEY_SH_COLOR = "sh_color"
    const val KEY_IN_RADIUS = "in_radius"
    const val KEY_IN_OFFSET = "in_offset"
    const val KEY_IN_OPACITY = "in_opacity"
    const val KEY_IN_COLOR = "in_color"

    /** Blur needs RenderEffect (Android 12). The lens needs RuntimeShader (Android 13), the library skips it on 12. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private const val BLACK = 0xFF000000.toInt()
    private val SW = GlassSetting.SWITCH
    private val CH = GlassSetting.CHOICE
    private val CO = GlassSetting.COLOR

    val settings = listOf(
        GlassSetting(KEY_ENABLED, R.string.lg_enable, 0, 1, 0, "", R.string.lg_group_general, SW),

        GlassSetting(KEY_TOP, R.string.lg_top, 0, 1, 1, "", R.string.lg_group_apply, SW),
        GlassSetting(KEY_STRIP, R.string.lg_strip, 0, 1, 1, "", R.string.lg_group_apply, SW),
        GlassSetting(KEY_BOTTOM, R.string.lg_bottom, 0, 1, 1, "", R.string.lg_group_apply, SW),

        GlassSetting(KEY_BLUR, R.string.lg_blur, 0, 40, 8, "dp", R.string.lg_group_backdrop),
        GlassSetting(
            KEY_BLUR_EDGE, R.string.lg_blur_edge, 0, 3, 0, "", R.string.lg_group_backdrop, CH,
            listOf(R.string.lg_edge_clamp, R.string.lg_edge_mirror, R.string.lg_edge_repeated, R.string.lg_edge_decal)
        ),
        GlassSetting(KEY_VIBRANCY, R.string.lg_vibrancy, 0, 1, 1, "", R.string.lg_group_backdrop, SW),
        GlassSetting(KEY_SATURATION, R.string.lg_saturation, 0, 300, 100, "%", R.string.lg_group_backdrop),
        GlassSetting(KEY_BRIGHTNESS, R.string.lg_brightness, -50, 50, 0, "%", R.string.lg_group_backdrop),
        GlassSetting(KEY_CONTRAST, R.string.lg_contrast, 50, 150, 100, "%", R.string.lg_group_backdrop),
        GlassSetting(KEY_BACKDROP_OPACITY, R.string.lg_backdrop_opacity, 0, 100, 100, "%", R.string.lg_group_backdrop),
        GlassSetting(KEY_TINT, R.string.lg_tint, 0, 80, 25, "%", R.string.lg_group_backdrop),
        GlassSetting(KEY_TINT_COLOR, R.string.lg_tint_color, 0, 0, 0, "", R.string.lg_group_backdrop, CO),

        GlassSetting(KEY_REFRACTION_HEIGHT, R.string.lg_refraction_height, 0, 48, 24, "dp", R.string.lg_group_lens),
        GlassSetting(KEY_REFRACTION_AMOUNT, R.string.lg_refraction_amount, 0, 48, 24, "dp", R.string.lg_group_lens),
        GlassSetting(KEY_DEPTH, R.string.lg_depth, 0, 1, 0, "", R.string.lg_group_lens, SW),
        GlassSetting(KEY_CHROMATIC, R.string.lg_chromatic, 0, 1, 0, "", R.string.lg_group_lens, SW),

        GlassSetting(
            KEY_HL_STYLE, R.string.lg_hl_style, 0, 3, 0, "", R.string.lg_group_highlight, CH,
            listOf(R.string.lg_hl_default, R.string.lg_hl_ambient, R.string.lg_hl_plain, R.string.lg_hl_none)
        ),
        GlassSetting(KEY_HL_WIDTH, R.string.lg_hl_width, 0, 60, 10, "dp", R.string.lg_group_highlight, scale = 0.05f),
        GlassSetting(KEY_HL_BLUR, R.string.lg_hl_blur, 0, 40, 5, "dp", R.string.lg_group_highlight, scale = 0.05f),
        GlassSetting(KEY_HL_OPACITY, R.string.lg_opacity, 0, 100, 100, "%", R.string.lg_group_highlight),
        GlassSetting(KEY_HL_ANGLE, R.string.lg_hl_angle, 0, 360, 45, "\u00B0", R.string.lg_group_highlight),
        GlassSetting(KEY_HL_FALLOFF, R.string.lg_hl_falloff, 2, 30, 10, "x", R.string.lg_group_highlight, scale = 0.1f),

        GlassSetting(KEY_OL_WIDTH, R.string.lg_width, 0, 60, 10, "dp", R.string.lg_group_outline, scale = 0.1f),
        GlassSetting(KEY_OL_OPACITY, R.string.lg_opacity, 0, 100, 60, "%", R.string.lg_group_outline),
        GlassSetting(KEY_OL_ANGLE, R.string.lg_angle, 0, 360, 45, "\u00B0", R.string.lg_group_outline),
        GlassSetting(KEY_OL_FALLOFF, R.string.lg_falloff, 2, 30, 30, "x", R.string.lg_group_outline, scale = 0.1f),
        GlassSetting(KEY_OL_COLOR, R.string.lg_color, 0, 0, BLACK, "", R.string.lg_group_outline, CO),

        GlassSetting(KEY_SH_RADIUS, R.string.lg_radius, 0, 48, 24, "dp", R.string.lg_group_shadow),
        GlassSetting(KEY_SH_OFFSET, R.string.lg_offset_y, 0, 24, 4, "dp", R.string.lg_group_shadow),
        GlassSetting(KEY_SH_OPACITY, R.string.lg_opacity, 0, 100, 100, "%", R.string.lg_group_shadow),
        GlassSetting(KEY_SH_COLOR, R.string.lg_color, 0, 0, BLACK, "", R.string.lg_group_shadow, CO),

        GlassSetting(KEY_IN_RADIUS, R.string.lg_radius, 0, 48, 24, "dp", R.string.lg_group_inner_shadow),
        GlassSetting(KEY_IN_OFFSET, R.string.lg_offset_y, 0, 48, 24, "dp", R.string.lg_group_inner_shadow),
        GlassSetting(KEY_IN_OPACITY, R.string.lg_opacity, 0, 100, 100, "%", R.string.lg_group_inner_shadow),
        GlassSetting(KEY_IN_COLOR, R.string.lg_color, 0, 0, BLACK, "", R.string.lg_group_inner_shadow, CO),
    )

    fun setting(key: String) = settings.first { it.key == key }

    fun format(context: Context, setting: GlassSetting, value: Int): String {
        return when (setting.type) {
            GlassSetting.SWITCH -> context.getString(if (value == 1) R.string.tb_on else R.string.tb_off)
            GlassSetting.CHOICE -> context.getString(setting.choices[value.coerceIn(0, setting.choices.lastIndex)])
            GlassSetting.COLOR -> if (value == 0) {
                context.getString(R.string.lg_auto)
            } else {
                String.format(Locale.US, "#%06X", value and 0xFFFFFF)
            }
            else -> if (setting.scale != 1f) {
                String.format(Locale.US, "%.2f %s", value * setting.scale, setting.unit)
            } else {
                "$value${setting.unit}"
            }
        }
    }
}

/**
 * All values are read once from the saved settings. Sizes are in dp and are converted when drawing.
 */
data class GlassStyle(
    val enabled: Boolean,
    val top: Boolean,
    val strip: Boolean,
    val bottom: Boolean,
    val blurDp: Float,
    val blurEdge: TileMode,
    val vibrancy: Boolean,
    val saturation: Float,
    val brightness: Float,
    val contrast: Float,
    val backdropOpacity: Float,
    val tint: Float,
    val surfaceColor: Int,
    val refractionHeightDp: Float,
    val refractionAmountDp: Float,
    val depth: Boolean,
    val chromatic: Boolean,
    val highlightStyle: Int,
    val highlightWidthDp: Float,
    val highlightBlurDp: Float,
    val highlightAlpha: Float,
    val highlightAngle: Float,
    val highlightFalloff: Float,
    val outlineWidthDp: Float,
    val outlineAlpha: Float,
    val outlineAngle: Float,
    val outlineFalloff: Float,
    val outlineColor: Int,
    val shadowRadiusDp: Float,
    val shadowOffsetDp: Float,
    val shadowAlpha: Float,
    val shadowColor: Int,
    val innerRadiusDp: Float,
    val innerOffsetDp: Float,
    val innerAlpha: Float,
    val innerColor: Int,
) {
    val active: Boolean get() = enabled && LiquidGlass.supported
    val extendsContent: Boolean get() = active && strip

    companion object {
        /** [aiku] reads the separate set of values that belongs to Aiku's own glass. */
        fun from(context: Context, aiku: Boolean = false): GlassStyle {
            val config = context.config
            fun int(key: String): Int {
                return if (aiku) {
                    config.getAikuGlassValue(key, AikuGlass.setting(key).def)
                } else {
                    config.getGlassValue(key, LiquidGlass.setting(key).def)
                }
            }

            fun flag(key: String) = int(key) == 1
            fun scaled(key: String) = int(key) * LiquidGlass.setting(key).scale
            fun percent(key: String) = int(key) / 100f

            val tintColor = int(LiquidGlass.KEY_TINT_COLOR)
            return GlassStyle(
                enabled = flag(LiquidGlass.KEY_ENABLED),
                top = flag(LiquidGlass.KEY_TOP),
                strip = flag(LiquidGlass.KEY_STRIP),
                bottom = flag(LiquidGlass.KEY_BOTTOM),
                blurDp = int(LiquidGlass.KEY_BLUR).toFloat(),
                blurEdge = when (int(LiquidGlass.KEY_BLUR_EDGE)) {
                    1 -> TileMode.Mirror
                    2 -> TileMode.Repeated
                    3 -> TileMode.Decal
                    else -> TileMode.Clamp
                },
                vibrancy = flag(LiquidGlass.KEY_VIBRANCY),
                saturation = percent(LiquidGlass.KEY_SATURATION),
                brightness = percent(LiquidGlass.KEY_BRIGHTNESS),
                contrast = percent(LiquidGlass.KEY_CONTRAST),
                backdropOpacity = percent(LiquidGlass.KEY_BACKDROP_OPACITY),
                tint = percent(LiquidGlass.KEY_TINT),
                surfaceColor = if (tintColor == 0) context.getBottomNavigationBackgroundColor() else tintColor or 0xFF000000.toInt(),
                refractionHeightDp = int(LiquidGlass.KEY_REFRACTION_HEIGHT).toFloat(),
                refractionAmountDp = int(LiquidGlass.KEY_REFRACTION_AMOUNT).toFloat(),
                depth = flag(LiquidGlass.KEY_DEPTH),
                chromatic = flag(LiquidGlass.KEY_CHROMATIC),
                highlightStyle = int(LiquidGlass.KEY_HL_STYLE),
                highlightWidthDp = scaled(LiquidGlass.KEY_HL_WIDTH),
                highlightBlurDp = scaled(LiquidGlass.KEY_HL_BLUR),
                highlightAlpha = percent(LiquidGlass.KEY_HL_OPACITY),
                highlightAngle = int(LiquidGlass.KEY_HL_ANGLE).toFloat(),
                highlightFalloff = scaled(LiquidGlass.KEY_HL_FALLOFF),
                outlineWidthDp = scaled(LiquidGlass.KEY_OL_WIDTH),
                outlineAlpha = percent(LiquidGlass.KEY_OL_OPACITY),
                outlineAngle = int(LiquidGlass.KEY_OL_ANGLE).toFloat(),
                outlineFalloff = scaled(LiquidGlass.KEY_OL_FALLOFF),
                outlineColor = int(LiquidGlass.KEY_OL_COLOR) or 0xFF000000.toInt(),
                shadowRadiusDp = int(LiquidGlass.KEY_SH_RADIUS).toFloat(),
                shadowOffsetDp = int(LiquidGlass.KEY_SH_OFFSET).toFloat(),
                shadowAlpha = percent(LiquidGlass.KEY_SH_OPACITY),
                shadowColor = int(LiquidGlass.KEY_SH_COLOR) or 0xFF000000.toInt(),
                innerRadiusDp = int(LiquidGlass.KEY_IN_RADIUS).toFloat(),
                innerOffsetDp = int(LiquidGlass.KEY_IN_OFFSET).toFloat(),
                innerAlpha = percent(LiquidGlass.KEY_IN_OPACITY),
                innerColor = int(LiquidGlass.KEY_IN_COLOR) or 0xFF000000.toInt(),
            )
        }
    }
}
