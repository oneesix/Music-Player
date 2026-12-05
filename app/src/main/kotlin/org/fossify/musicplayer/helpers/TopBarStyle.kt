package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getBottomNavigationBackgroundColor
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ViewTopBarBinding
import org.fossify.musicplayer.extensions.config
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class TopSetting(
    val key: String,
    @StringRes val label: Int,
    val min: Int,
    val max: Int,
    val def: Int,
    val unit: String,
    @StringRes val group: Int,
    val isSwitch: Boolean = false,
)

object TopBarStyle {
    const val KEY_CIRCLE = "circle"
    const val KEY_PILL_HEIGHT = "pill_height"
    const val KEY_PILL_WIDTH = "pill_width"
    const val KEY_GAP = "gap"
    const val KEY_MARGIN = "margin"
    const val KEY_SHOW_PILL = "show_pill"
    const val KEY_CIRCLE_RADIUS = "circle_radius"
    const val KEY_PILL_RADIUS = "pill_radius"
    const val KEY_OPACITY = "opacity"
    const val KEY_OUTLINE_WIDTH = "outline_width"
    const val KEY_OUTLINE_STRENGTH = "outline_strength"
    const val KEY_SHADOW_SIZE = "shadow_size"
    const val KEY_SHADOW_STRENGTH = "shadow_strength"
    const val KEY_BG_ENABLED = "bg_enabled"
    const val KEY_BG_OPACITY = "bg_opacity"
    const val KEY_BOTTOM_PADDING = "bottom_padding"
    const val KEY_CONTENT_RADIUS = "content_radius"
    const val KEY_BORDER_WIDTH = "container_border_width"
    const val KEY_BORDER_STRENGTH = "container_border_strength"
    const val KEY_TOP_OFFSET = "top_offset"
    const val KEY_ICON_SIZE = "icon_size"
    const val KEY_COUNT_SIZE = "count_size"
    const val KEY_TITLE_SIZE = "title_size"
    const val KEY_TEXT_POSITION = "text_position"
    const val KEY_BOLD = "bold"

    const val UNIT_TENTHS_DP = "x0.1dp"
    const val CUSTOM_SORT_ICON_ID = "top_sort"

    val settings = listOf(
        TopSetting(KEY_CIRCLE, R.string.tb_circle_size, 36, 64, 48, "dp", R.string.bb_group_size),
        TopSetting(KEY_PILL_HEIGHT, R.string.tb_pill_height, 32, 64, 48, "dp", R.string.bb_group_size),
        TopSetting(KEY_PILL_WIDTH, R.string.tb_pill_width, 120, 400, 300, "dp", R.string.bb_group_size),
        TopSetting(KEY_GAP, R.string.tb_gap, 2, 20, 8, "dp", R.string.bb_group_spacing),
        TopSetting(KEY_MARGIN, R.string.bb_side_margin, 4, 28, 12, "dp", R.string.bb_group_spacing),
        TopSetting(KEY_SHOW_PILL, R.string.tb_show_pill, 0, 1, 1, "", R.string.bb_group_style, isSwitch = true),
        TopSetting(KEY_CIRCLE_RADIUS, R.string.tb_circle_radius, 0, 32, 24, "dp", R.string.bb_group_style),
        TopSetting(KEY_PILL_RADIUS, R.string.tb_pill_radius, 0, 32, 24, "dp", R.string.bb_group_style),
        TopSetting(KEY_OPACITY, R.string.bb_opacity, 50, 100, 92, "%", R.string.bb_group_style),
        TopSetting(KEY_OUTLINE_WIDTH, R.string.bb_outline_width, 0, 10, 10, UNIT_TENTHS_DP, R.string.bb_group_style),
        TopSetting(KEY_OUTLINE_STRENGTH, R.string.bb_outline_strength, 0, 100, 25, "%", R.string.bb_group_style),
        TopSetting(KEY_SHADOW_SIZE, R.string.bb_shadow_size, 0, 30, 8, "dp", R.string.bb_group_style),
        TopSetting(KEY_SHADOW_STRENGTH, R.string.bb_shadow_strength, 0, 60, 14, "%", R.string.bb_group_style),
        TopSetting(KEY_BG_ENABLED, R.string.tb_bg_enabled, 0, 1, 1, "", R.string.tb_group_background, isSwitch = true),
        TopSetting(KEY_BG_OPACITY, R.string.tb_bg_opacity, 0, 100, 100, "%", R.string.tb_group_background),
        TopSetting(KEY_BOTTOM_PADDING, R.string.tb_bottom_padding, 0, 30, 12, "dp", R.string.tb_group_background),
        TopSetting(KEY_CONTENT_RADIUS, R.string.tb_content_radius, 0, 40, 28, "dp", R.string.tb_group_background),
        TopSetting(KEY_BORDER_WIDTH, R.string.tb_border_width, 0, 10, 10, UNIT_TENTHS_DP, R.string.tb_group_background),
        TopSetting(KEY_BORDER_STRENGTH, R.string.tb_border_strength, 0, 100, 25, "%", R.string.tb_group_background),
        TopSetting(KEY_TOP_OFFSET, R.string.tb_top_offset, 0, 40, 8, "dp", R.string.bb_group_position),
        TopSetting(KEY_ICON_SIZE, R.string.bb_icon_size, 12, 32, 22, "dp", R.string.bb_group_icons),
        TopSetting(KEY_COUNT_SIZE, R.string.tb_count_size, 10, 20, 14, "sp", R.string.bb_group_icons),
        TopSetting(KEY_TITLE_SIZE, R.string.bb_title_size, 11, 22, 15, "sp", R.string.tb_group_title),
        TopSetting(KEY_TEXT_POSITION, R.string.tb_text_position, 0, 100, 50, "%", R.string.tb_group_title),
        TopSetting(KEY_BOLD, R.string.tb_bold, 0, 1, 1, "", R.string.tb_group_title, isSwitch = true),
    )

    val sortIconRes = listOf(R.drawable.ic_top_sort, R.drawable.ic_top_arrows, R.drawable.ic_top_filter)
    val sortIconLabels = listOf(R.string.tb_icon_sort, R.string.tb_icon_arrows, R.string.tb_icon_filter)

    fun format(context: Context, setting: TopSetting, value: Int): String {
        return when {
            setting.isSwitch -> context.getString(if (value == 1) R.string.tb_on else R.string.tb_off)
            setting.unit == UNIT_TENTHS_DP -> String.format(Locale.US, "%.1f dp", value / 10f)
            else -> "$value${setting.unit}"
        }
    }

    fun sortIcon(context: Context, color: Int): Drawable {
        BarIcons.load(context, CUSTOM_SORT_ICON_ID, color)?.let { return it }
        val index = context.config.topSortIcon.coerceIn(0, sortIconRes.lastIndex)
        return context.resources.getColoredDrawableWithColor(sortIconRes[index], color)
    }
}

/**
 * All sizes are in pixels, already converted from the saved dp values.
 */
class TopStyle(
    val circle: Int,
    val pillHeight: Int,
    val pillWidth: Int,
    val gap: Int,
    val margin: Int,
    val showPill: Boolean,
    val circleRadius: Float,
    val pillRadius: Float,
    val opacity: Float,
    val outlineWidth: Int,
    val outlineAlpha: Int,
    val shadowSize: Float,
    val shadowAlpha: Int,
    val bgEnabled: Boolean,
    val bgOpacity: Float,
    val bottomPadding: Int,
    val contentRadius: Int,
    val borderWidth: Int,
    val borderAlpha: Int,
    val topOffset: Int,
    val iconSize: Int,
    val countSizeSp: Float,
    val titleSizeSp: Float,
    val textPosition: Float,
    val bold: Boolean,
) {
    val barHeight: Int
        get() = max(circle, if (showPill) pillHeight else circle)

    fun fillDrawable(context: Context, radius: Float): GradientDrawable {
        val textColor = context.getProperTextColor()
        val fill = ColorUtils.setAlphaComponent(
            context.getBottomNavigationBackgroundColor(),
            (opacity * 255).roundToInt().coerceIn(0, 255)
        )
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            if (outlineWidth > 0) {
                setStroke(
                    outlineWidth,
                    ColorUtils.setAlphaComponent(textColor, (outlineAlpha * 2.55f).roundToInt().coerceIn(0, 255))
                )
            }
        }
    }

    fun applyShadow(view: View) {
        view.elevation = shadowSize
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val color = Color.argb((shadowAlpha * 2.55f).roundToInt().coerceIn(0, 255), 0, 0, 0)
            view.outlineAmbientShadowColor = color
            view.outlineSpotShadowColor = color
        }
    }

    fun stripColor(context: Context): Int {
        if (!bgEnabled) {
            return Color.TRANSPARENT
        }
        val base = ColorUtils.blendARGB(context.getProperBackgroundColor(), context.getProperTextColor(), 0.07f)
        return ColorUtils.setAlphaComponent(base, (bgOpacity * 255).roundToInt().coerceIn(0, 255))
    }

    fun borderColor(context: Context): Int {
        return ColorUtils.setAlphaComponent(
            context.getProperTextColor(),
            (borderAlpha * 2.55f).roundToInt().coerceIn(0, 255)
        )
    }

    companion object {
        fun from(context: Context): TopStyle {
            val config = context.config
            val density = context.resources.displayMetrics.density

            fun value(key: String): Int {
                val setting = TopBarStyle.settings.first { it.key == key }
                return config.getTopValue(key, setting.def)
            }

            fun px(key: String) = (value(key) * density).roundToInt()

            fun tenthsPx(key: String): Int {
                val tenths = value(key)
                var result = (tenths * density / 10f).roundToInt()
                if (tenths > 0 && result < 1) {
                    result = 1
                }
                return result
            }

            return TopStyle(
                circle = px(TopBarStyle.KEY_CIRCLE),
                pillHeight = px(TopBarStyle.KEY_PILL_HEIGHT),
                pillWidth = px(TopBarStyle.KEY_PILL_WIDTH),
                gap = px(TopBarStyle.KEY_GAP),
                margin = px(TopBarStyle.KEY_MARGIN),
                showPill = value(TopBarStyle.KEY_SHOW_PILL) == 1,
                circleRadius = value(TopBarStyle.KEY_CIRCLE_RADIUS) * density,
                pillRadius = value(TopBarStyle.KEY_PILL_RADIUS) * density,
                opacity = value(TopBarStyle.KEY_OPACITY) / 100f,
                outlineWidth = tenthsPx(TopBarStyle.KEY_OUTLINE_WIDTH),
                outlineAlpha = value(TopBarStyle.KEY_OUTLINE_STRENGTH),
                shadowSize = value(TopBarStyle.KEY_SHADOW_SIZE) * density,
                shadowAlpha = value(TopBarStyle.KEY_SHADOW_STRENGTH),
                bgEnabled = value(TopBarStyle.KEY_BG_ENABLED) == 1,
                bgOpacity = value(TopBarStyle.KEY_BG_OPACITY) / 100f,
                bottomPadding = px(TopBarStyle.KEY_BOTTOM_PADDING),
                contentRadius = px(TopBarStyle.KEY_CONTENT_RADIUS),
                borderWidth = tenthsPx(TopBarStyle.KEY_BORDER_WIDTH),
                borderAlpha = value(TopBarStyle.KEY_BORDER_STRENGTH),
                topOffset = px(TopBarStyle.KEY_TOP_OFFSET),
                iconSize = px(TopBarStyle.KEY_ICON_SIZE),
                countSizeSp = value(TopBarStyle.KEY_COUNT_SIZE).toFloat(),
                titleSizeSp = value(TopBarStyle.KEY_TITLE_SIZE).toFloat(),
                textPosition = value(TopBarStyle.KEY_TEXT_POSITION) / 100f,
                bold = value(TopBarStyle.KEY_BOLD) == 1,
            )
        }
    }
}

fun ViewTopBarBinding.applyTopStyle(style: TopStyle) {
    val context = root.context
    val textColor = context.getProperTextColor()
    root.tag = style

    val circlePadding = max(0, (style.circle - style.iconSize) / 2)
    topBack.layoutParams = LinearLayout.LayoutParams(style.circle, style.circle).apply {
        marginEnd = style.gap
    }
    topBack.background = style.fillDrawable(context, style.circleRadius)
    style.applyShadow(topBack)
    topBack.scaleType = ImageView.ScaleType.FIT_CENTER
    topBack.setPadding(circlePadding, circlePadding, circlePadding, circlePadding)
    topBack.setImageDrawable(BarIcons.icon(context, BarIcons.BACK, textColor))

    topSort.layoutParams = LinearLayout.LayoutParams(style.circle, style.circle).apply {
        marginStart = style.gap
    }
    topSort.background = style.fillDrawable(context, style.circleRadius)
    style.applyShadow(topSort)
    topSort.scaleType = ImageView.ScaleType.FIT_CENTER
    topSort.setPadding(circlePadding, circlePadding, circlePadding, circlePadding)
    topSort.setImageDrawable(TopBarStyle.sortIcon(context, textColor))

    topCount.layoutParams = LinearLayout.LayoutParams(style.circle, style.circle).apply {
        marginStart = style.gap
    }
    topCount.background = style.fillDrawable(context, style.circleRadius)
    style.applyShadow(topCount)
    topCount.setTextColor(textColor)
    topCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.countSizeSp)
    topCount.applyAppFont(true)

    val available = context.resources.displayMetrics.widthPixels - 2 * style.margin - 2 * style.circle - 2 * style.gap
    val titleWidth = if (style.showPill) min(style.pillWidth, max(available, 0)) else ViewGroup.LayoutParams.MATCH_PARENT
    val titleHeight = if (style.showPill) style.pillHeight else style.circle
    topTitle.layoutParams = FrameLayout.LayoutParams(titleWidth, titleHeight, Gravity.CENTER)
    topTitleHolder.minimumHeight = style.barHeight
    topTitle.setTextColor(textColor)
    topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.titleSizeSp)
    topTitle.applyAppFont(style.bold)
    if (style.showPill) {
        topTitle.background = style.fillDrawable(context, style.pillRadius)
        style.applyShadow(topTitle)
    } else {
        topTitle.background = null
        topTitle.elevation = 0f
    }

    topSearch.layoutParams = FrameLayout.LayoutParams(titleWidth, titleHeight, Gravity.CENTER)
    topSearch.setTextColor(textColor)
    topSearch.setHintTextColor(ColorUtils.setAlphaComponent(textColor, 150))
    topSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.titleSizeSp)
    topSearch.applyAppFont(style.bold)
    val searchPadding = ((if (style.showPill) 16 else 4) * context.resources.displayMetrics.density).roundToInt()
    topSearch.setPadding(searchPadding, 0, searchPadding, 0)
    topSearch.gravity = Gravity.CENTER_VERTICAL or when {
        style.textPosition < 0.34f -> Gravity.START
        style.textPosition > 0.66f -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }
    if (style.showPill) {
        topSearch.background = style.fillDrawable(context, style.pillRadius)
        style.applyShadow(topSearch)
    } else {
        topSearch.background = null
        topSearch.elevation = 0f
    }

    positionTitle(style)
}

/**
 * Shows the search field in the place of the title (search mode) or the title again.
 */
fun ViewTopBarBinding.setSearchMode(on: Boolean) {
    topTitle.visibility = if (on) View.GONE else View.VISIBLE
    topSearch.visibility = if (on) View.VISIBLE else View.GONE
}

/**
 * Moves the title text between the start (0) and the end (100) of its space.
 */
fun ViewTopBarBinding.positionTitle(style: TopStyle) {
    topTitle.post { applyTitlePadding(style) }
}

/** Sets the title padding for the text it has right now. */
private fun ViewTopBarBinding.applyTitlePadding(style: TopStyle) {
    val density = root.resources.displayMetrics.density
    val base = ((if (style.showPill) 16 else 4) * density).roundToInt()
    val textWidth = topTitle.paint.measureText(topTitle.text.toString())
    val free = max(0f, topTitle.width - 2f * base - textWidth)
    topTitle.setPadding(base + (free * style.textPosition).roundToInt(), 0, base, 0)
}

/**
 * Only changes the texts. The title and its padding change together, so a new (long) title does not
 * show for one frame with the spacing of the old one. [keepCountVisible] keeps the count bubble while the count is not known yet.
 */
fun ViewTopBarBinding.setTopBarTexts(title: String, count: Int?, canSort: Boolean, keepCountVisible: Boolean = false) {
    /* the number of items is part of the middle text now, like "Tracks · 209" */
    val shown = if (count != null) "$title \u00B7 $count" else title
    var titleChanged = false
    if (topTitle.text.toString() != shown) {
        topTitle.text = shown
        titleChanged = true
    }

    topCount.visibility = View.GONE
    topSort.visibility = if (canSort) View.VISIBLE else View.INVISIBLE

    if (titleChanged) {
        (root.tag as? TopStyle)?.let { applyTitlePadding(it) }
    }
}
