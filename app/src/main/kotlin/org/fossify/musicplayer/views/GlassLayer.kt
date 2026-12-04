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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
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
)

class GlassModel {
    var style by mutableStateOf<GlassStyle?>(null)
    var rects by mutableStateOf<List<GlassRect>>(emptyList())
    var tick by mutableIntStateOf(0)
}

/**
 * The app screens are normal Views, so the backdrop is made by drawing the content Views
 * (the pager and the sub pages) into the glass layer. [tick] makes it draw again after the content changed.
 */
class ViewBackdrop(
    private val glassView: View,
    private val sources: () -> List<View>,
    private val tick: () -> Int,
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        tick()
        val position = coordinates?.positionInRoot() ?: return
        val canvas = drawContext.canvas.nativeCanvas
        val glassLocation = IntArray(2)
        glassView.getLocationInWindow(glassLocation)
        val location = IntArray(2)

        canvas.save()
        canvas.translate(-position.x, -position.y)
        sources().forEach { view ->
            if (!view.isShown || view.width == 0 || view.height == 0) {
                return@forEach
            }
            view.getLocationInWindow(location)
            canvas.save()
            canvas.translate((location[0] - glassLocation[0]).toFloat(), (location[1] - glassLocation[1]).toFloat())
            // View.draw() ignores the view own scroll. Without this a ViewPager always shows its first page.
            canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
            view.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }
}

@Composable
fun GlassContent(model: GlassModel, backdrop: Backdrop) {
    val style = model.style ?: return
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        model.rects.forEach { rect ->
            key(rect.id) {
                val shape: Shape = if (rect.strip) {
                    StripShape(rect.bottomRadius)
                } else {
                    RoundedCornerShape(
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
        }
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

    if (rect.strip) {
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
