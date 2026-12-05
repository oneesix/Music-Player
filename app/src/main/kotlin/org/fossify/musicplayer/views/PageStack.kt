package org.fossify.musicplayer.views

import android.os.Build
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.fossify.musicplayer.helpers.WindowAnim
import org.fossify.musicplayer.helpers.WindowAnimLog
import org.fossify.musicplayer.helpers.WindowAnimStyle
import android.view.View

/*
 * The window animation below follows the idea of SPICaMusic_Android (navkit), MIT License,
 * Copyright (c) 2024 杨为智: every window is drawn with graphicsLayer, so the slide, the shrink and
 * the blur of the window behind are changed while drawing, without layout and without recomposition.
 * The pages themselves are still the same Views, shown with AndroidView.
 */

/** One opened page (album, artist...). [holder] is the View that Compose draws. */
class PageEntry(val page: SubPageView, val holder: FrameLayout) {
    val progress = Animatable(0f)
    var ready by mutableStateOf(false)
    var closing by mutableStateOf(false)
}

class PageStackModel {
    val entries = mutableStateListOf<PageEntry>()

    /** The animation settings, or null when the window animation is off. */
    var style by mutableStateOf<WindowAnimStyle?>(null)
    var topMarginPx by mutableIntStateOf(0)
    var backdropColor by mutableIntStateOf(0)
}

private fun easingOf(c: FloatArray) = CubicBezierEasing(c[0].coerceIn(0f, 1f), c[1], c[2].coerceIn(0f, 1f), c[3])

/** The window behind another one: it shrinks, shifts left and blurs while [p] goes from 0 to 1. */
private fun GraphicsLayerScope.applyBack(s: WindowAnimStyle, p: Float, frontScale: Float, frontShift: Float) {
    val q = p.coerceIn(0f, 1f)
    val scale = frontScale * (1f - (1f - s.backSize) * q)
    scaleX = scale
    scaleY = scale
    translationX = frontShift - s.backShift * size.width * q
    if (q > 0f) {
        clip = true
        shape = RoundedCornerShape(s.radiusPx * q)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && s.blurOn && s.backBlurPx > 0f) {
        // The blur only changes in steps, so it is not rebuilt on every single frame.
        val r = Math.round(q * 16f) / 16f * s.backBlurPx
        renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
    }
}

@Composable
fun PageStack(model: PageStackModel, host: View) {
    Box(Modifier.fillMaxSize().background(Color(model.backdropColor))) {
        // The library, behind all the pages.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = model.style
                    val p = model.entries.firstOrNull()?.progress?.value ?: 0f
                    if (s != null && p > 0f) {
                        applyBack(s, p, 1f, 0f)
                    }
                }
        ) {
            AndroidView(factory = { host }, modifier = Modifier.fillMaxSize())
        }

        model.entries.forEachIndexed { index, entry ->
            key(entry) {
                PageLayer(model, entry, index)
            }
        }
    }
}

@Composable
private fun PageLayer(model: PageStackModel, entry: PageEntry, index: Int) {
    val density = LocalDensity.current

    // Open: wait a moment for the list of the page, then slide in.
    LaunchedEffect(entry) {
        val s = model.style
        if (s == null) {
            entry.progress.snapTo(1f)
            return@LaunchedEffect
        }

        val startedAt = SystemClock.uptimeMillis()
        val ready = withTimeoutOrNull(WindowAnim.PAGE_WAIT_MS) { snapshotFlow { entry.ready }.first { it } } != null
        if (entry.closing) {
            return@LaunchedEffect
        }

        val waited = SystemClock.uptimeMillis() - startedAt
        entry.progress.animateTo(1f, tween(s.openMs.toInt(), easing = easingOf(s.openCurve)))
        WindowAnimLog.add(
            "PAGE OPEN ${entry.page.javaClass.simpleName} '${entry.page.title}' | waited ${waited}ms for the list " +
                "(${if (ready) "ready" else "timeout"}) | slide ${s.openMs}ms done"
        )
    }

    // Close: slide out, then the page is removed.
    LaunchedEffect(entry.closing) {
        if (!entry.closing) {
            return@LaunchedEffect
        }

        val s = model.style
        if (s == null) {
            model.entries.remove(entry)
            return@LaunchedEffect
        }

        entry.progress.animateTo(0f, tween(s.closeMs.toInt(), easing = easingOf(s.closeCurve)))
        model.entries.remove(entry)
        WindowAnimLog.add("PAGE CLOSE ${entry.page.javaClass.simpleName} '${entry.page.title}' | slide ${s.closeMs}ms done")
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(top = with(density) { model.topMarginPx.toDp() })
            .graphicsLayer {
                val s = model.style ?: return@graphicsLayer
                val p = entry.progress.value
                val q = p.coerceAtLeast(0f)
                val full = p.coerceIn(0f, 1f)

                // This window sliding in or out.
                val frontScale = s.startSize + (1f - s.startSize) * q
                val frontShift = (1f - p) * size.width

                // The window behind this one, when another page is open over it.
                val above = model.entries.getOrNull(index + 1)?.progress?.value ?: 0f
                applyBack(s, above, frontScale, frontShift)

                if (full < 1f || s.keepCorners) {
                    clip = true
                    val radius = if (s.keepCorners) s.radiusPx else s.radiusPx * (1f - full)
                    shape = RoundedCornerShape(radius)
                    shadowElevation = s.shadowPx * (1f - full)
                }
            }
    ) {
        AndroidView(factory = { entry.holder }, modifier = Modifier.fillMaxSize())
    }
}
