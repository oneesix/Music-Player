package org.fossify.musicplayer.views

import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.fossify.musicplayer.helpers.HazeBottomStyle

class HazeModel {
    var style by mutableStateOf<HazeBottomStyle?>(null)

    /** Height of the haze area in pixels, from the bottom edge of the layer. */
    var heightPx by mutableFloatStateOf(0f)
    var tick by mutableIntStateOf(0)
}

private fun HazeEffectScope.applyHaze(style: HazeBottomStyle, heightPx: Float) {
    blurRadius = style.blurDp.dp
    tints = listOf(HazeTint(Color(style.tintColor).copy(alpha = style.tint)))
    noiseFactor = style.noise
    progressive = if (style.progressive) {
        // Start and end are counted from the bottom, Haze counts from the top of the area.
        val full = heightPx * (1f - style.startPercent / 100f)
        val none = heightPx * (1f - style.endPercent / 100f)
        HazeProgressive.verticalGradient(
            easing = LinearEasing,
            startY = none,
            startIntensity = 0f,
            endY = if (full > none) full else none + 1f,
            endIntensity = 1f
        )
    } else {
        null
    }
}

/**
 * The main screen is made of Views, so the blurred picture is made by drawing the content Views
 * into a Haze source. The source is almost invisible, the real Views stay visible and touchable.
 */
@Composable
fun HazeBottomContent(model: HazeModel, layer: View, sources: () -> List<View>) {
    val style = model.style ?: return
    val heightPx = model.heightPx
    if (heightPx <= 0f) {
        return
    }
    val hazeState = rememberHazeState()
    val density = LocalDensity.current
    val sourceHeightPx = heightPx + with(density) { style.blurDp.dp.toPx() } * 2f

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { sourceHeightPx.toDp() })
                .graphicsLayer { alpha = 0.01f }
                .clipToBounds()
                .hazeSource(hazeState)
                .drawBehind {
                    if (model.tick < 0) {
                        return@drawBehind
                    }
                    val canvas = drawContext.canvas.nativeCanvas
                    val layerLocation = IntArray(2)
                    layer.getLocationInWindow(layerLocation)
                    val location = IntArray(2)
                    canvas.save()
                    canvas.translate(0f, -(layer.height - size.height))
                    sources().forEach { view ->
                        if (!view.isShown || view.width == 0 || view.height == 0) {
                            return@forEach
                        }
                        view.getLocationInWindow(location)
                        canvas.save()
                        canvas.translate(
                            (location[0] - layerLocation[0]).toFloat(),
                            (location[1] - layerLocation[1]).toFloat()
                        )
                        // View.draw() ignores the view own scroll. Without this a ViewPager always shows its first page.
                        canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
                        view.draw(canvas)
                        canvas.restore()
                    }
                    canvas.restore()
                }
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { heightPx.toDp() })
                .hazeEffect(hazeState) { applyHaze(style, heightPx) }
        )
    }
}

/** A fake home screen list for the settings preview. It scrolls, so the blur can be seen working. */
@Composable
fun HazePreviewContent(model: HazeModel) {
    val hazeState = rememberHazeState()
    val density = LocalDensity.current
    val style = model.style
    val heightPx = model.heightPx
    val colors = listOf(
        Color(0xFFFF5F6D) to Color(0xFFFFC371),
        Color(0xFF36D1DC) to Color(0xFF5B86E5),
        Color(0xFFF7971E) to Color(0xFFFFD200),
        Color(0xFFA18CD1) to Color(0xFFFBC2EB),
        Color(0xFF11998E) to Color(0xFF38EF7D),
        Color(0xFFEE0979) to Color(0xFFFF6A00),
    )
    val background = Color(style?.backgroundColor ?: 0xFF000000.toInt()).copy(alpha = 1f)
    val textColor = Color(style?.textColor ?: 0xFF808080.toInt())

    Box(Modifier.fillMaxSize().background(background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().hazeSource(hazeState),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(colors.indices.toList() + colors.indices.toList() + colors.indices.toList()) { index ->
                val pair = colors[index]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(textColor.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .background(Brush.linearGradient(listOf(pair.first, pair.second)), RoundedCornerShape(8.dp))
                    )
                    Box(Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.6f)
                                .height(10.dp)
                                .background(textColor.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                        )
                        Box(
                            Modifier
                                .padding(top = 20.dp)
                                .fillMaxWidth(0.35f)
                                .height(8.dp)
                                .background(textColor.copy(alpha = 0.25f), RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
        if (style != null && style.enabled && heightPx > 0f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(with(density) { heightPx.toDp() })
                    .hazeEffect(hazeState) { applyHaze(style, heightPx) }
            )
        }
    }
}
