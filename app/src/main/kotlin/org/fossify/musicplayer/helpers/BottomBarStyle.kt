package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getBottomNavigationBackgroundColor
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ViewBottomBarsBinding
import org.fossify.musicplayer.extensions.config
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val NAV_HOME = 0
const val NAV_LIBRARY = 1
const val NAV_SEARCH = 2

const val BAR_GROUP_TAG = "bar_group"

class BarSetting(
    val key: String,
    @StringRes val label: Int,
    val min: Int,
    val max: Int,
    val def: Int,
    val unit: String,
    @StringRes val group: Int,
)

class BarIcon(
    val id: String,
    @StringRes val label: Int,
    @DrawableRes val defaultRes: Int,
)

object BottomBarStyle {
    const val KEY_HEIGHT = "height"
    const val KEY_PILL_WIDTH = "pill_width"
    const val KEY_MINI_HEIGHT = "mini_height"
    const val KEY_PADDING = "padding"
    const val KEY_GAP = "gap"
    const val KEY_MARGIN = "margin"
    const val KEY_RADIUS = "radius"
    const val KEY_OPACITY = "opacity"
    const val KEY_OUTLINE_WIDTH = "outline_width"
    const val KEY_OUTLINE_STRENGTH = "outline_strength"
    const val KEY_SHADOW_SIZE = "shadow_size"
    const val KEY_SHADOW_STRENGTH = "shadow_strength"
    const val KEY_ALBUM_POSITION = "album_position"
    const val KEY_ALBUM_RADIUS = "album_radius"
    const val KEY_BOTTOM_OFFSET = "bottom_offset"
    const val KEY_ICON_SIZE = "icon_size"
    const val KEY_TITLE_SIZE = "title_size"
    const val KEY_ARTIST_SIZE = "artist_size"
    const val KEY_TEXT_PADDING = "text_padding"

    val settings = listOf(
        BarSetting(KEY_HEIGHT, R.string.bb_bar_height, 40, 72, 52, "dp", R.string.bb_group_size),
        BarSetting(KEY_PILL_WIDTH, R.string.bb_pill_width, 150, 280, 190, "dp", R.string.bb_group_size),
        BarSetting(KEY_MINI_HEIGHT, R.string.bb_mini_height, 52, 100, 68, "dp", R.string.bb_group_size),
        BarSetting(KEY_PADDING, R.string.bb_padding, 4, 20, 10, "dp", R.string.bb_group_spacing),
        BarSetting(KEY_GAP, R.string.bb_gap, 4, 20, 8, "dp", R.string.bb_group_spacing),
        BarSetting(KEY_MARGIN, R.string.bb_side_margin, 6, 28, 14, "dp", R.string.bb_group_spacing),
        BarSetting(KEY_RADIUS, R.string.bb_radius, 8, 40, 26, "dp", R.string.bb_group_style),
        BarSetting(KEY_OPACITY, R.string.bb_opacity, 50, 100, 92, "%", R.string.bb_group_style),
        BarSetting(KEY_OUTLINE_WIDTH, R.string.bb_outline_width, 0, 10, 10, "dp", R.string.bb_group_style),
        BarSetting(KEY_OUTLINE_STRENGTH, R.string.bb_outline_strength, 0, 100, 25, "%", R.string.bb_group_style),
        BarSetting(KEY_SHADOW_SIZE, R.string.bb_shadow_size, 0, 40, 10, "dp", R.string.bb_group_style),
        BarSetting(KEY_SHADOW_STRENGTH, R.string.bb_shadow_strength, 0, 60, 14, "%", R.string.bb_group_style),
        BarSetting(KEY_ALBUM_POSITION, R.string.bb_album_position, 0, 100, 0, "%", R.string.bb_group_album),
        BarSetting(KEY_ALBUM_RADIUS, R.string.bb_album_radius, 0, 30, 10, "dp", R.string.bb_group_album),
        BarSetting(KEY_TITLE_SIZE, R.string.bb_title_size, 10, 24, 16, "sp", R.string.bb_group_text),
        BarSetting(KEY_ARTIST_SIZE, R.string.bb_artist_size, 8, 20, 13, "sp", R.string.bb_group_text),
        BarSetting(KEY_TEXT_PADDING, R.string.bb_text_padding, 0, 30, 10, "dp", R.string.bb_group_text),
        BarSetting(KEY_BOTTOM_OFFSET, R.string.bb_bottom_offset, 0, 60, 0, "dp", R.string.bb_group_position),
        BarSetting(KEY_ICON_SIZE, R.string.bb_icon_size, 16, 36, 24, "dp", R.string.bb_group_icons),
    )

    fun format(setting: BarSetting, value: Int): String {
        return if (setting.key == KEY_OUTLINE_WIDTH) {
            String.format(Locale.US, "%.1f dp", value / 10f)
        } else {
            "$value${setting.unit}"
        }
    }
}

object BarIcons {
    const val BACK = "back"
    const val MORE = "more"
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SEARCH = "search"
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val NEXT = "next"

    val all = listOf(
        BarIcon(BACK, R.string.bb_icon_back, R.drawable.ic_bar_back),
        BarIcon(MORE, R.string.bb_icon_more, R.drawable.ic_bar_more),
        BarIcon(HOME, R.string.bb_icon_home, R.drawable.ic_bar_home),
        BarIcon(LIBRARY, R.string.bb_icon_library, R.drawable.ic_bar_library),
        BarIcon(SEARCH, R.string.bb_icon_search, R.drawable.ic_bar_search),
        BarIcon(PLAY, R.string.bb_icon_play, R.drawable.ic_bar_play),
        BarIcon(PAUSE, R.string.bb_icon_pause, R.drawable.ic_bar_pause),
        BarIcon(NEXT, R.string.bb_icon_next, R.drawable.ic_bar_next),
    )

    enum class SaveResult { OK, NOT_SQUARE, FAILED }

    private const val MAX_ICON_SIZE = 256

    private fun file(context: Context, id: String) =
        File(File(context.filesDir, "bottom_bar_icons"), "$id.png")

    fun load(context: Context, id: String, color: Int = context.getProperTextColor()): Drawable? {
        val file = file(context, id)
        if (!file.exists()) return null
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return null
        val drawable = BitmapDrawable(context.resources, bitmap)
        if (context.config.tintCustomIcons) {
            drawable.setTint(color)
        }
        return drawable
    }

    fun icon(context: Context, id: String, color: Int): Drawable {
        load(context, id, color)?.let { return it }
        val res = all.first { it.id == id }.defaultRes
        return context.resources.getColoredDrawableWithColor(res, color)
    }

    fun reset(context: Context, id: String) {
        file(context, id).delete()
    }

    fun save(context: Context, id: String, uri: Uri): SaveResult {
        return try {
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return SaveResult.FAILED

            if (bitmap.width != bitmap.height) {
                return SaveResult.NOT_SQUARE
            }

            val size = min(bitmap.width, MAX_ICON_SIZE)
            val scaled = if (size != bitmap.width) {
                Bitmap.createScaledBitmap(bitmap, size, size, true)
            } else {
                bitmap
            }

            val target = file(context, id)
            target.parentFile?.mkdirs()
            FileOutputStream(target).use {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            SaveResult.OK
        } catch (e: Exception) {
            SaveResult.FAILED
        }
    }
}

/**
 * All sizes are in pixels, already converted from the saved dp values.
 */
class BarStyle(
    val height: Int,
    val pillWidth: Int,
    val miniHeight: Int,
    val padding: Int,
    val gap: Int,
    val margin: Int,
    val radius: Float,
    val opacity: Float,
    val outlineWidth: Int,
    val outlineAlpha: Int,
    val shadowSize: Float,
    val shadowAlpha: Int,
    val albumPosition: Float,
    val albumRadius: Int,
    val bottomOffset: Int,
    val iconSize: Int,
    val titleSizeSp: Float,
    val artistSizeSp: Float,
    val textPadding: Int,
) {
    fun backgroundDrawable(context: Context): GradientDrawable {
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

    fun highlightDrawable(color: Int, cornerRadius: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            this.cornerRadius = cornerRadius
            setColor(ColorUtils.setAlphaComponent(color, 36))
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

    companion object {
        fun from(context: Context): BarStyle {
            val config = context.config
            val density = context.resources.displayMetrics.density

            fun value(key: String): Int {
                val setting = BottomBarStyle.settings.first { it.key == key }
                return config.getBarValue(key, setting.def)
            }

            fun px(key: String) = (value(key) * density).roundToInt()

            val outlineTenths = value(BottomBarStyle.KEY_OUTLINE_WIDTH)
            var outlinePx = (outlineTenths * density / 10f).roundToInt()
            if (outlineTenths > 0 && outlinePx < 1) {
                outlinePx = 1
            }

            return BarStyle(
                height = px(BottomBarStyle.KEY_HEIGHT),
                pillWidth = px(BottomBarStyle.KEY_PILL_WIDTH),
                miniHeight = px(BottomBarStyle.KEY_MINI_HEIGHT),
                padding = px(BottomBarStyle.KEY_PADDING),
                gap = px(BottomBarStyle.KEY_GAP),
                margin = px(BottomBarStyle.KEY_MARGIN),
                radius = value(BottomBarStyle.KEY_RADIUS) * density,
                opacity = value(BottomBarStyle.KEY_OPACITY) / 100f,
                outlineWidth = outlinePx,
                outlineAlpha = value(BottomBarStyle.KEY_OUTLINE_STRENGTH),
                shadowSize = value(BottomBarStyle.KEY_SHADOW_SIZE) * density,
                shadowAlpha = value(BottomBarStyle.KEY_SHADOW_STRENGTH),
                albumPosition = value(BottomBarStyle.KEY_ALBUM_POSITION) / 100f,
                albumRadius = px(BottomBarStyle.KEY_ALBUM_RADIUS),
                bottomOffset = px(BottomBarStyle.KEY_BOTTOM_OFFSET),
                iconSize = px(BottomBarStyle.KEY_ICON_SIZE),
                titleSizeSp = value(BottomBarStyle.KEY_TITLE_SIZE).toFloat(),
                artistSizeSp = value(BottomBarStyle.KEY_ARTIST_SIZE).toFloat(),
                textPadding = px(BottomBarStyle.KEY_TEXT_PADDING),
            )
        }
    }
}

fun ViewBottomBarsBinding.applyBarStyle(style: BarStyle, selectedNav: Int?) {
    val context = root.context
    val textColor = context.getProperTextColor()

    (root.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
        it.marginStart = style.margin
        it.marginEnd = style.margin
        it.bottomMargin = style.bottomOffset + style.gap
        root.layoutParams = it
    }

    /* Aiku takes the place of the back button; unless the size is set, it is as big as the 3 dots button */
    barAiku.applyAiku(style.height, style.gap)

    val pillPadding = style.padding / 2
    val itemWidth = (style.pillWidth - 2 * pillPadding) / 3
    val itemHeight = style.height - 2 * pillPadding
    val icons = listOf(
        Triple(barMore, BarIcons.MORE, -1),
        Triple(navHome, BarIcons.HOME, NAV_HOME),
        Triple(navLibrary, BarIcons.LIBRARY, NAV_LIBRARY),
        Triple(navSearch, BarIcons.SEARCH, NAV_SEARCH),
    ).associateBy { it.second }

    /* Take the bar apart, then build it again in the saved order. A space pushes the buttons next to it apart. */
    groupViews().forEach { (it as ViewGroup).removeAllViews() }
    barsTopRow.removeAllViews()

    var afterButton = false
    BarLayout.parse(context.config.barLayout).forEach { unit ->
        val first = unit.items.first()
        if (first == BarLayout.SPACE) {
            barsTopRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            afterButton = false
            return@forEach
        }

        val before = if (afterButton) style.gap else 0
        afterButton = true

        if (first == BarLayout.AIKU) {
            val size = barAiku.layoutParams
            barAiku.layoutParams = LinearLayout.LayoutParams(size.width, size.height).apply { marginStart = before }
            barsTopRow.addView(barAiku)
            return@forEach
        }

        val count = unit.items.size
        val groupWidth = if (count == 1) style.height else itemWidth * count + 2 * pillPadding
        val width = if (count == 1) style.height - 2 * pillPadding else itemWidth
        val paddingH = max(0, (width - style.iconSize) / 2)
        val paddingV = max(0, (itemHeight - style.iconSize) / 2)

        val group = LinearLayout(context).apply {
            tag = BAR_GROUP_TAG
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(groupWidth, style.height).apply { marginStart = before }
            background = style.backgroundDrawable(context)
            setPadding(pillPadding, pillPadding, pillPadding, pillPadding)
        }
        style.applyShadow(group)

        unit.items.forEach { id ->
            val (view, iconId, nav) = icons.getValue(id)
            val selected = nav >= 0 && nav == selectedNav
            view.layoutParams = LinearLayout.LayoutParams(width, itemHeight)
            view.scaleType = ImageView.ScaleType.FIT_CENTER
            view.setPadding(paddingH, paddingV, paddingH, paddingV)
            view.setImageDrawable(BarIcons.icon(context, iconId, textColor))
            view.alpha = if (nav < 0 || selected) 1f else 0.6f
            view.background = if (selected) {
                style.highlightDrawable(textColor, max(0f, style.radius - pillPadding))
            } else {
                null
            }
            group.addView(view)
        }
        barsTopRow.addView(group)
    }

    currentTrackBar.root.applyStyle(style)
}

/** Only moves the selection of the 3 nav buttons. The rest of the bar stays as [applyBarStyle] made it. */
fun ViewBottomBarsBinding.setSelectedNav(style: BarStyle, selectedNav: Int?) {
    val textColor = root.context.getProperTextColor()
    val pillPadding = style.padding / 2
    listOf(navHome to NAV_HOME, navLibrary to NAV_LIBRARY, navSearch to NAV_SEARCH).forEach { (view, nav) ->
        val selected = nav == selectedNav
        view.alpha = if (selected) 1f else 0.6f
        view.background = if (selected) {
            style.highlightDrawable(textColor, max(0f, style.radius - pillPadding))
        } else {
            null
        }
    }
}

/**
 * Small themed popup menu that opens above [anchor]. It does not depend on the
 * app theme's popup styles, so the text always uses the app's text color.
 */
fun Context.showBarMenu(anchor: View, items: List<Pair<String, () -> Unit>>, checkedIndex: Int = -1) {
    val ctx = this
    val density = resources.displayMetrics.density
    val textColor = getProperTextColor()
    val padding = (6 * density).toInt()

    val container = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20 * density
            setColor(getProperBackgroundColor())
            setStroke(max(1, density.roundToInt()), ColorUtils.setAlphaComponent(textColor, 50))
        }
    }

    val popup = PopupWindow(container, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
    popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    popup.elevation = 12 * density

    items.forEachIndexed { index, (title, action) ->
        val item = TextView(ctx).apply {
            text = title
            setTextColor(textColor)
            textSize = 16f
            minWidth = (200 * density).toInt()
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            applyAppFont(index == checkedIndex)
            setOnClickListener {
                popup.dismiss()
                action()
            }
        }
        container.addView(item)
    }

    container.measure(
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    popup.showAsDropDown(anchor, 0, -(anchor.height + container.measuredHeight))
}

/** The rounded containers that hold the buttons of the bottom bar (one for every single button or group). */
fun ViewBottomBarsBinding.groupViews(): List<View> {
    return (0 until barsTopRow.childCount).map { barsTopRow.getChildAt(it) }.filter { it.tag == BAR_GROUP_TAG }
}
