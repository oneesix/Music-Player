package org.fossify.musicplayer.helpers

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import java.util.Locale

class AikuSlider(
    val key: String,
    @StringRes val label: Int,
    val min: Int,
    val max: Int,
    val def: Int,
    val unit: String,
    @StringRes val group: Int,
)

class AikuChoice(
    val key: String,
    @StringRes val label: Int,
    val def: Int,
    val options: List<Int>,
)

class AikuPreset(@StringRes val label: Int, val center: Int, val edge: Int)

/**
 * Settings of the Aiku buddy. Everything is stored as an Int under "aiku_<key>".
 * Eye factors are stored in percent (100 = 1.0x).
 */
object AikuStyle {
    const val KEY_ENABLED = "enabled"
    const val KEY_FOLLOW = "follow"
    const val KEY_BOUNCE = "bounce"
    const val KEY_SIZE = "size"
    const val KEY_SHAPE = "shape"
    const val KEY_EYES = "eyes"
    const val KEY_EYE_SIZE = "eye_size"
    const val KEY_EYE_WEIGHT = "eye_weight"
    const val KEY_EYE_HEIGHT = "eye_height"
    const val KEY_EYE_RADIUS = "eye_radius"
    const val KEY_CENTER_COLOR = "center_color"
    const val KEY_EDGE_COLOR = "edge_color"
    const val KEY_EYE_COLOR = "eye_color"
    const val KEY_CENTER_SIZE = "center_size"
    const val KEY_BUBBLE_POS = "bubble_pos"
    const val KEY_BUBBLE_X = "bubble_x"
    const val KEY_BUBBLE_Y = "bubble_y"
    const val KEY_BUBBLE_STYLE = "bubble_style"
    const val KEY_BUBBLE_TEXT = "bubble_text"
    const val KEY_DEPTH = "depth"
    const val KEY_CENTER_SHADE = "center_shade"
    const val KEY_IDLE = "idle"
    const val KEY_IDLE_EVERY = "idle_every"

    /** Set once the removed shapes (old numbers 4 to 6) have been moved back to Cube. Not a setting. */
    const val KEY_SHAPE_FIX = "shape_fix"

    /** The title color the player last used with ColorfulX, so the settings preview can show the same colors. */
    const val KEY_CX_TITLE = "cx_title_color"

    const val UNIT_HUNDREDTHS = "x0.01"

    const val DEF_CENTER_COLOR = 0xFFF0408F.toInt()
    const val DEF_EDGE_COLOR = 0xFFFCA56B.toInt()
    const val DEF_EYE_COLOR = 0xFFFFFFFF.toInt()

    /** Path data in a 100 x 100 box. The order is the saved value of the shape setting. */
    val shapePaths = listOf(
        "M30 6 H70 A24 24 0 0 1 94 30 V70 A24 24 0 0 1 70 94 H30 A24 24 0 0 1 6 70 V30 A24 24 0 0 1 30 6 Z",
        "M34 17 H66 A33 33 0 0 1 66 83 H34 A33 33 0 0 1 34 17 Z",
        "M59.53 8.50 L81.18 21.00 Q90.70 26.50 90.70 37.50 L90.70 62.50 Q90.70 73.50 81.18 79.00 L59.53 91.50 Q50.00 97.00 40.47 91.50 L18.82 79.00 Q9.30 73.50 9.30 62.50 L9.30 37.50 Q9.30 26.50 18.82 21.00 L40.47 8.50 Q50.00 3.00 59.53 8.50 Z",
        "M50 0 A50 50 0 1 1 49.99 0 Z",
        // Circle (smaller, the same area as the hexagon) and Hex flat, as in the original Watcher
        "M50 7 A43 43 0 1 1 49.99 7 Z",
        "M91.50 59.53 L79.00 81.18 Q73.50 90.70 62.50 90.70 L37.50 90.70 Q26.50 90.70 21.00 81.18 L8.50 59.53 Q3.00 50.00 8.50 40.47 L21.00 18.82 Q26.50 9.30 37.50 9.30 L62.50 9.30 Q73.50 9.30 79.00 18.82 L91.50 40.47 Q97.00 50.00 91.50 59.53 Z",
    )

    /** Width, height and corner of one eye in the 100 box. The order is the saved value of the eyes setting. */
    val eyeBases = listOf(
        floatArrayOf(9f, 15f, 4.5f),
        floatArrayOf(11f, 11f, 5.5f),
        floatArrayOf(12f, 12f, 3.5f),
    )

    val choices = listOf(
        AikuChoice(KEY_SHAPE, R.string.ai_shape, 0, listOf(R.string.ai_shape_cube, R.string.ai_shape_pill, R.string.ai_shape_hexagon, R.string.ai_shape_ball, R.string.ai_shape_circle, R.string.ai_shape_hex_flat)),
        AikuChoice(KEY_EYES, R.string.ai_eyes, 0, listOf(R.string.ai_eyes_slant, R.string.ai_eyes_dots, R.string.ai_eyes_squares)),
        AikuChoice(KEY_BUBBLE_POS, R.string.ai_bubble_pos, 2, listOf(R.string.ai_pos_bottom_right, R.string.ai_pos_bottom_left, R.string.ai_pos_top_right, R.string.ai_pos_top_left)),
        AikuChoice(KEY_BUBBLE_STYLE, R.string.ai_bubble_style, 0, listOf(R.string.ai_style_match, R.string.ai_style_random)),
    )

    fun choice(key: String) = choices.first { it.key == key }

    val presets = listOf(
        AikuPreset(R.string.ai_preset_sunset, 0xFFF0408F.toInt(), 0xFFFCA56B.toInt()),
        AikuPreset(R.string.ai_preset_orchid, 0xFF8E3DE8.toInt(), 0xFFF090B8.toInt()),
        AikuPreset(R.string.ai_preset_ocean, 0xFF3A60E8.toInt(), 0xFF78DCF0.toInt()),
    )

    val sliders = listOf(
        AikuSlider(KEY_FOLLOW, R.string.ai_follow, 0, 100, 60, "%", R.string.ai_group_motion),
        AikuSlider(KEY_BOUNCE, R.string.ai_bounce, 0, 100, 30, "%", R.string.ai_group_motion),
        AikuSlider(KEY_SIZE, R.string.ai_size, 0, 140, 0, "dp", R.string.ai_group_motion),
        AikuSlider(KEY_IDLE_EVERY, R.string.ai_idle_every, 5, 30, 5, "s", R.string.ai_group_motion),
        AikuSlider(KEY_EYE_SIZE, R.string.ai_eye_size, 50, 200, 100, UNIT_HUNDREDTHS, R.string.ai_group_eyes),
        AikuSlider(KEY_EYE_WEIGHT, R.string.ai_eye_weight, 50, 200, 100, UNIT_HUNDREDTHS, R.string.ai_group_eyes),
        AikuSlider(KEY_EYE_HEIGHT, R.string.ai_eye_height, 50, 200, 100, UNIT_HUNDREDTHS, R.string.ai_group_eyes),
        AikuSlider(KEY_EYE_RADIUS, R.string.ai_eye_radius, 0, 100, 100, "%", R.string.ai_group_eyes),
        AikuSlider(KEY_CENTER_SIZE, R.string.ai_center_size, 0, 70, 20, "%", R.string.ai_group_body),
        AikuSlider(KEY_DEPTH, R.string.ai_depth, 0, 100, 60, "%", R.string.ai_group_body),
        AikuSlider(KEY_CENTER_SHADE, R.string.ai_center_shade, -100, 100, 0, "%", R.string.ai_group_body),
        AikuSlider(KEY_BUBBLE_X, R.string.ai_nudge_x, -60, 60, 0, "dp", R.string.ai_group_bubble),
        AikuSlider(KEY_BUBBLE_Y, R.string.ai_nudge_y, -60, 60, 0, "dp", R.string.ai_group_bubble),
        AikuSlider(KEY_BUBBLE_TEXT, R.string.ai_text_size, 10, 28, 13, "sp", R.string.ai_group_bubble),
    )

    /**
     * The body as the glass engine needs it, as fractions of Aiku's square box. The glass is a rounded
     * rectangle ([radius] 0 with a [path] is a free shape, which has no lens), in the same order as [shapePaths].
     */
    class GlassShape(val x: Float, val y: Float, val w: Float, val h: Float, val radius: Float, val path: String? = null)

    val glassShapes = listOf(
        GlassShape(0.06f, 0.06f, 0.88f, 0.88f, 0.24f),
        GlassShape(0.01f, 0.17f, 0.98f, 0.66f, 0.33f),
        GlassShape(0f, 0f, 1f, 1f, 0f, shapePaths[2]),
        GlassShape(0f, 0f, 1f, 1f, 0.5f),
        GlassShape(0.07f, 0.07f, 0.86f, 0.86f, 0.5f),
        GlassShape(0f, 0f, 1f, 1f, 0f, shapePaths[5]),
    )

    val colorKeys = listOf(KEY_CENTER_COLOR, KEY_EDGE_COLOR, KEY_EYE_COLOR)

    val allKeys: List<String> =
        listOf(KEY_ENABLED, KEY_IDLE) + sliders.map { it.key } + choices.map { it.key } + colorKeys

    fun slider(key: String) = sliders.first { it.key == key }

    /** The player has its own copy of every setting, saved under "aiku_player_<key>". */
    fun key(key: String, player: Boolean) = if (player) "player_$key" else key

    fun format(context: Context, slider: AikuSlider, value: Int): String {
        return when {
            slider.key == KEY_SIZE && value == 0 -> context.getString(R.string.ai_auto)
            slider.unit == UNIT_HUNDREDTHS -> String.format(Locale.US, "%.2fx", value / 100f)
            else -> "$value${slider.unit}"
        }
    }

    fun defaultColor(key: String) = when (key) {
        KEY_CENTER_COLOR -> DEF_CENTER_COLOR
        KEY_EDGE_COLOR -> DEF_EDGE_COLOR
        else -> DEF_EYE_COLOR
    }
}

/** A read of all Aiku settings, taken at one moment. */
class AikuConfig(
    val enabled: Boolean,
    val follow: Int,
    val bounce: Int,
    val sizeDp: Int,
    val shape: Int,
    val eyes: Int,
    val eyeScale: Float,
    val eyeWidth: Float,
    val eyeHeight: Float,
    val eyeRound: Float,
    val centerColor: Int,
    val edgeColor: Int,
    val eyeColor: Int,
    /** The eyes are cut out of the body, so the player background shows through (ColorfulX in the player). */
    val eyeClear: Boolean,
    val centerSize: Float,
    val bubblePos: Int,
    val bubbleX: Int,
    val bubbleY: Int,
    val bubbleMatchBody: Boolean,
    val bubbleTextSp: Float,
    /** How far the centre colour slides toward where the eyes look, 0..1. */
    val depth: Float,
    /** Aiku's own liquid glass is on: the colours are see-through by these amounts. */
    val glassOn: Boolean,
    val centerOpacity: Float,
    val edgeOpacity: Float,
    /** While nothing touches the screen, it glances somewhere on its own every [idleEverySec] seconds. */
    val idle: Boolean,
    val idleEverySec: Int,
) {
    companion object {
        /**
         * [player] reads the separate set of values of Aiku in the player (off until it is turned on).
         * With ColorfulX on in the player, [titleColor] is the base: the edge is that color, the center is
         * that color made darker or lighter by the shade slider, and the eyes are see-through.
         */
        fun from(context: Context, player: Boolean = false, titleColor: Int? = null): AikuConfig {
            val config = context.config
            val base = if (player && titleColor != null && config.colorfulXEnabled) titleColor or 0xFF000000.toInt() else null
            fun slider(key: String) = config.getAikuValue(AikuStyle.key(key, player), AikuStyle.slider(key).def)
            fun choice(key: String) = config.getAikuValue(AikuStyle.key(key, player), AikuStyle.choice(key).def)
            fun color(key: String) = config.getAikuValue(AikuStyle.key(key, player), AikuStyle.defaultColor(key))
            return AikuConfig(
                enabled = config.getAikuValue(AikuStyle.key(AikuStyle.KEY_ENABLED, player), if (player) 0 else 1) == 1,
                follow = slider(AikuStyle.KEY_FOLLOW),
                bounce = slider(AikuStyle.KEY_BOUNCE),
                sizeDp = slider(AikuStyle.KEY_SIZE),
                shape = choice(AikuStyle.KEY_SHAPE).coerceIn(0, AikuStyle.shapePaths.lastIndex),
                eyes = choice(AikuStyle.KEY_EYES).coerceIn(0, AikuStyle.eyeBases.lastIndex),
                eyeScale = slider(AikuStyle.KEY_EYE_SIZE) / 100f,
                eyeWidth = slider(AikuStyle.KEY_EYE_WEIGHT) / 100f,
                eyeHeight = slider(AikuStyle.KEY_EYE_HEIGHT) / 100f,
                eyeRound = slider(AikuStyle.KEY_EYE_RADIUS) / 100f,
                centerColor = if (base != null) shade(base, slider(AikuStyle.KEY_CENTER_SHADE)) else color(AikuStyle.KEY_CENTER_COLOR),
                edgeColor = base ?: color(AikuStyle.KEY_EDGE_COLOR),
                eyeColor = color(AikuStyle.KEY_EYE_COLOR),
                eyeClear = base != null,
                centerSize = slider(AikuStyle.KEY_CENTER_SIZE) / 100f,
                bubblePos = choice(AikuStyle.KEY_BUBBLE_POS).coerceIn(0, 3),
                bubbleX = slider(AikuStyle.KEY_BUBBLE_X),
                bubbleY = slider(AikuStyle.KEY_BUBBLE_Y),
                bubbleMatchBody = choice(AikuStyle.KEY_BUBBLE_STYLE) == 0,
                bubbleTextSp = slider(AikuStyle.KEY_BUBBLE_TEXT).toFloat(),
                depth = slider(AikuStyle.KEY_DEPTH) / 100f,
                glassOn = !player && LiquidGlass.supported && config.getAikuGlassValue(LiquidGlass.KEY_ENABLED, 0) == 1,
                centerOpacity = config.getAikuGlassValue(AikuGlass.KEY_CENTER_OPACITY, AikuGlass.setting(AikuGlass.KEY_CENTER_OPACITY).def) / 100f,
                edgeOpacity = config.getAikuGlassValue(AikuGlass.KEY_EDGE_OPACITY, AikuGlass.setting(AikuGlass.KEY_EDGE_OPACITY).def) / 100f,
                idle = config.getAikuValue(AikuStyle.key(AikuStyle.KEY_IDLE, player), 0) == 1,
                idleEverySec = slider(AikuStyle.KEY_IDLE_EVERY).coerceIn(5, 30),
            )
        }

        /** [amount] is -100..100: toward black or toward white, at most halfway. */
        private fun shade(base: Int, amount: Int): Int {
            val target = if (amount >= 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
            return ColorUtils.blendARGB(base, target, Math.abs(amount.coerceIn(-100, 100)) / 200f)
        }
    }
}
