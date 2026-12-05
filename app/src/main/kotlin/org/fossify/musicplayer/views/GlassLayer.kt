package org.fossify.musicplayer.views

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.opacity
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.fossify.musicplayer.helpers.GlassStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** One glass shape, in pixels, relative to the glass layer. */
data class GlassRect(
    val id: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val topRadius: Float,
    val bottomRadius: Float,
    /** The top bar container: [bottomRadius] is then the radius of the content card that overlaps its lower edge. */
    val strip: Boolean = false,
    /** A free shape (in a 100 x 100 box, scaled to this rect) instead of a rounded rectangle. It has no lens. */
    val pathData: String? = null,
)

class GlassModel {
    var style by mutableStateOf<GlassStyle?>(null)
    var rects by mutableStateOf<List<GlassRect>>(emptyList())

    /** Aiku's own glass: its own style, and the one shape it is drawn in. */
    var aikuStyle by mutableStateOf<GlassStyle?>(null)
    var aikuRect by mutableStateOf<GlassRect?>(null)
}

/**
 * The screens (top strip, pager, sub pages) are normal Views. They are shown inside Compose with
 * [AndroidView], so the glass and the haze read the live content like in a Compose app:
 * no copying and no timer, the blur follows every change of the content.
 */
@Composable
fun LiveContent(host: View, glassModel: GlassModel, hazeModel: HazeModel, pageModel: PageStackModel) {
    val backdrop = rememberLayerBackdrop()
    val hazeState = rememberHazeState()
    // Record the content only for the effects that are on.
    val glassOn = glassModel.style != null || glassModel.aikuStyle != null
    val hazeOn = (hazeModel.style != null && hazeModel.heightPx > 0f) ||
        (hazeModel.topStyle != null && hazeModel.topHeightPx > 0f)
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (hazeOn) Modifier.hazeSource(hazeState) else Modifier)
                .then(if (glassOn) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            PageStack(pageModel, host)
        }
        // The haze goes first, so the glass is drawn above it and stays visible.
        HazeBottomEffect(hazeModel, hazeState)
        HazeTopEffect(hazeModel, hazeState)
        GlassContent(glassModel, backdrop)
    }
}

@Composable
fun GlassContent(model: GlassModel, backdrop: Backdrop) {
    val style = model.style
    val aikuStyle = model.aikuStyle
    val aikuRect = model.aikuRect
    Box(Modifier.fillMaxSize()) {
        if (style != null) {
            model.rects.forEach { rect ->
                key(rect.id) {
                    GlassShapeBox(rect, style, backdrop)
                }
            }
        }

        // Aiku has its own glass style, so it works even when the bars' liquid glass is off.
        if (aikuStyle != null && aikuRect != null) {
            key(aikuRect.id) {
                GlassShapeBox(aikuRect, aikuStyle, backdrop)
            }
        }
    }
}

@Composable
private fun GlassShapeBox(rect: GlassRect, style: GlassStyle, backdrop: Backdrop) {
    val density = LocalDensity.current
    val shape: Shape = when {
        rect.pathData != null -> PathShape(rect.pathData)
        rect.strip -> StripShape(rect.bottomRadius)
        else -> RoundedCornerShape(
            topStart = rect.topRadius,
            topEnd = rect.topRadius,
            bottomEnd = rect.bottomRadius,
            bottomStart = rect.bottomRadius
        )
    }
    Box(
        Modifier
            .offset { IntOffset(rect.x.roundToInt(), rect.y.roundToInt()) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = { glassEffects(style, rect) },
                highlight = { highlightOf(style) },
                shadow = { shadowOf(style) },
                innerShadow = { innerShadowOf(style) },
                onDrawSurface = { drawRect(Color(style.surfaceColor).copy(alpha = style.tint)) },
                onDrawFront = { drawGlassOutline(style, shape) }
            )
    )
}

/** A free shape given as path data in a 100 x 100 box, scaled to the size of the glass. */
private class PathShape(private val data: String) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = PathParser().parsePathString(data).toPath()
        path.transform(Matrix().apply { scale(size.width / 100f, size.height / 100f) })
        return Outline.Generic(path)
    }
}

// Order matters: color filter, then blur, then lens.
private fun BackdropEffectScope.glassEffects(style: GlassStyle, rect: GlassRect) {
    if (style.vibrancy) {
        vibrancy()
    }
    if (style.saturation != 1f || style.brightness != 0f || style.contrast != 1f) {
        colorControls(style.brightness, style.contrast, style.saturation)
    }
    if (style.backdropOpacity < 1f) {
        opacity(style.backdropOpacity)
    }
    blur(style.blurDp.dp.toPx(), style.blurEdge)

    if (rect.strip || rect.pathData != null) {
        // The lens only supports rounded rectangles.
        return
    }
    val maxHeight = min(min(rect.topRadius, rect.bottomRadius), min(rect.width, rect.height) / 2f)
    val maxAmount = min(rect.width, rect.height)
    lens(
        style.refractionHeightDp.dp.toPx().coerceAtMost(maxHeight),
        style.refractionAmountDp.dp.toPx().coerceAtMost(maxAmount),
        style.depth,
        style.chromatic
    )
}

private fun highlightOf(style: GlassStyle): Highlight? {
    val highlightStyle = when (style.highlightStyle) {
        0 -> HighlightStyle.Default(angle = style.highlightAngle, falloff = style.highlightFalloff)
        1 -> HighlightStyle.Ambient()
        2 -> HighlightStyle.Plain()
        else -> return null
    }
    return Highlight(
        width = style.highlightWidthDp.dp,
        blurRadius = style.highlightBlurDp.dp,
        alpha = style.highlightAlpha,
        style = highlightStyle
    )
}

private fun shadowOf(style: GlassStyle): Shadow? {
    if (style.shadowRadiusDp <= 0f || style.shadowAlpha <= 0f) {
        return null
    }
    return Shadow(
        radius = style.shadowRadiusDp.dp,
        offset = DpOffset(0.dp, style.shadowOffsetDp.dp),
        color = Color(style.shadowColor).copy(alpha = 0.1f),
        alpha = style.shadowAlpha
    )
}

private fun innerShadowOf(style: GlassStyle): InnerShadow? {
    if (style.innerRadiusDp <= 0f || style.innerAlpha <= 0f) {
        return null
    }
    return InnerShadow(
        radius = style.innerRadiusDp.dp,
        offset = DpOffset(0.dp, style.innerOffsetDp.dp),
        color = Color(style.innerColor).copy(alpha = 0.15f),
        alpha = style.innerAlpha
    )
}

/**
 * The container is a flat bar whose lower edge is cut by the rounded top corners of the content card,
 * so the glass looks like the solid container does.
 */
private class StripShape(private val cardRadius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val full = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
        val card = Path().apply {
            addRoundRect(
                RoundRect(
                    Rect(0f, size.height - cardRadius, size.width, size.height + cardRadius * 2f),
                    CornerRadius(cardRadius)
                )
            )
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, full, card))
    }
}

/** A thin outline inside the glass edge that is strongest along [GlassStyle.outlineAngle] and fades away from it. */
private fun DrawScope.drawGlassOutline(style: GlassStyle, shape: Shape) {
    if (style.outlineWidthDp <= 0f || style.outlineAlpha <= 0f) {
        return
    }

    val path = Path()
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rectangle -> path.addRect(outline.rect)
        is Outline.Rounded -> path.addRoundRect(outline.roundRect)
        is Outline.Generic -> path.addPath(outline.path)
    }

    val color = Color(style.outlineColor).copy(alpha = style.outlineAlpha)
    val fade = min(style.outlineFalloff * 0.3f, 0.5f)
    val radians = Math.toRadians(style.outlineAngle.toDouble())
    val dx = sin(radians).toFloat()
    val dy = -cos(radians).toFloat()
    val center = Offset(size.width / 2f, size.height / 2f)
    val reach = abs(dx) * center.x + abs(dy) * center.y
    val brush = Brush.linearGradient(
        0f to color,
        fade to Color.Transparent,
        (1f - fade) to Color.Transparent,
        1f to color,
        start = Offset(center.x - dx * reach, center.y - dy * reach),
        end = Offset(center.x + dx * reach, center.y + dy * reach)
    )
    // The stroke is centered on the edge, so double it and clip it to the inside.
    clipPath(path) {
        drawPath(path, brush, style = Stroke(width = style.outlineWidthDp.dp.toPx() * 2f))
    }
}
