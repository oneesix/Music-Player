package org.fossify.musicplayer.views

import android.os.Build
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.CompositingStrategy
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
    var holderRadiusPx by mutableIntStateOf(0)
    var backdropColor by mutableIntStateOf(0)

    /**
     * True when a page above covers the whole screen, so the layer [layer] (-1 is the library) cannot be seen.
     * Drawing it (and blurring it) is a waste of GPU time. It is only decided when nothing of the layer can
     * show: no top margin, no round corners, no shrinking and a page that is fully open and not closing.
     */
    fun isCovered(layer: Int): Boolean {
        val s = style ?: return false
        if (topMarginPx != 0 || holderRadiusPx != 0 || s.keepCorners || s.backSize < 0.999f) {
            return false
        }
        for (i in (layer + 1) until entries.size) {
            val e = entries[i]
            if (!e.closing && e.progress.value >= 0.999f) {
                return true
            }
        }
        return false
    }
}

/** The spring of a page: the same one for sliding in and out, like SPICaMusic. */
private fun pageSpring(s: WindowAnimStyle) = spring<Float>(
    dampingRatio = s.pageDamping,
    stiffness = s.pageStiffness,
    visibilityThreshold = WindowAnim.SPRING_THRESHOLD,
)

/** The window behind another one: it shrinks, shifts left and blurs while [p] goes from 0 to 1. */
private fun GraphicsLayerScope.applyBack(s: WindowAnimStyle, p: Float, frontScale: Float, frontShift: Float) {
    val q = p.coerceIn(0f, 1f)
    // While the window moves or blurs, keep its content in one texture. The page (a real View list) is then
    // drawn once and not again on every frame; only the texture is moved and blurred, like the player does.
    if (q > 0f || kotlin.math.abs(frontScale - 1f) > 0.001f || kotlin.math.abs(frontShift) > 0.5f) {
        compositingStrategy = CompositingStrategy.Offscreen
    }
    val scale = frontScale * (1f - (1f - s.backSize) * q)
    scaleX = scale
    scaleY = scale
    translationX = frontShift - s.backShift * size.width * q
    if (q > 0f && s.backSize < 1f) {
        clip = true
        shape = RoundedCornerShape(s.radiusPx * q)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && s.backBlurPx > 0f) {
        // Like SPICaMusic: the blur follows the slide on every frame.
        val r = s.backBlurPx * q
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
                    if (model.isCovered(-1)) {
                        alpha = 0f
                        return@graphicsLayer
                    }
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
        val ready = if (s.pageWaitMs > 0L) {
            withTimeoutOrNull(s.pageWaitMs) { snapshotFlow { entry.ready }.first { it } } != null
        } else {
            true
        }
        if (entry.closing) {
            return@LaunchedEffect
        }

        val waited = SystemClock.uptimeMillis() - startedAt
        entry.progress.animateTo(1f, pageSpring(s))
        WindowAnimLog.add(
            "PAGE OPEN ${entry.page.javaClass.simpleName} '${entry.page.title}' | waited ${waited}ms for the list " +
                "(${if (ready) "ready" else "timeout"}) | spring ${s.pageStiffness}/${s.pageDamping} done"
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

        entry.progress.animateTo(0f, pageSpring(s))
        model.entries.remove(entry)
        WindowAnimLog.add("PAGE CLOSE ${entry.page.javaClass.simpleName} '${entry.page.title}' | spring ${s.pageStiffness}/${s.pageDamping} done")
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(top = with(density) { model.topMarginPx.toDp() })
            .graphicsLayer {
                val s = model.style ?: return@graphicsLayer
                if (model.isCovered(index)) {
                    alpha = 0f
                    return@graphicsLayer
                }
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
                    shape = RoundedCornerShape(s.cornerPx(full))
                    shadowElevation = s.shadowPx * (1f - full)
                }
            }
    ) {
        AndroidView(factory = { entry.holder }, modifier = Modifier.fillMaxSize())
    }
}
