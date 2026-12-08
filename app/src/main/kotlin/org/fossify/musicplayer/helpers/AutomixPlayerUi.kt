package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.views.AutomixBarOverlay
import kotlin.math.max

/**
 * What the full-screen player shows while Automix blends two songs: the mark on the progress bar,
 * its pulse, "Mixing" in the middle, and the cover dissolving into the next cover. It only reads
 * [AutomixLive]; the playback service does the work.
 */
class AutomixPlayerUi(
    private val context: Context,
    private val overlay: AutomixBarOverlay,
    private val label: View,
    private val speedViews: List<View>,
    private val speedShown: () -> Boolean,
    private val baseImage: ImageView,
    private val blendImage: ImageView,
    private val progressBar: SeekBar,
    private val currentMediaId: () -> String?,
    private val loadNextCover: ((Drawable) -> Unit) -> Unit,
    private val onNextCoverReady: (Drawable, Float) -> Unit,
    private val onColorBlendCancelled: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var labelShown = false

    // The cover layer on top of the real cover during a blend.
    private var holdsOld = false
    private var nextReady = false
    private var loadKey = ""
    private var colorBlendStarted = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            tick()
            if (running) handler.postDelayed(this, TICK_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(tickRunnable)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tickRunnable)
        overlay.setState(0f, 0f, 0f, false)
        setLabel(false)
        hideBlend()
    }

    /** Called just before the real cover is replaced: the old cover goes on top, fading out. */
    fun beforeCoverChange() {
        val config = context.config
        if (!config.automixEnabled || !config.automixArtTransition) return
        if (!AutomixLive.ramping || !AutomixLive.swapped || holdsOld) return
        val old = baseImage.drawable ?: return
        blendImage.setImageDrawable(old.constantState?.newDrawable()?.mutate() ?: old)
        blendImage.visibility = View.VISIBLE
        holdsOld = true
        nextReady = false
    }

    private fun tick() {
        val config = context.config
        val live = AutomixLive
        val enabled = config.automixEnabled
        val indicatorOn = enabled && config.automixMiniArtTransition
        val artOn = enabled && config.automixArtTransition
        val mixing = enabled && live.ramping

        // The mark, the pulse and the label.
        val seconds = max(progressBar.max, 1)
        var markStart = 0f
        var markEnd = 0f
        if (indicatorOn && live.markMediaId.isNotEmpty() && live.markMediaId == currentMediaId()) {
            markStart = (live.markStartMs / 1000f / seconds).coerceIn(0f, 1f)
            markEnd = (live.markEndMs / 1000f / seconds).coerceIn(0f, 1f)
        }
        overlay.setState(markStart, markEnd, progressBar.progress.toFloat() / seconds, indicatorOn && mixing)
        setLabel(indicatorOn && mixing)

        // The covers.
        if (!artOn || !mixing) {
            hideBlend()
            return
        }
        val p = live.rampProgress.toDouble().coerceIn(0.0, 1.0)
        val whole = config.automixArtStyle == AUTOMIX_ART_WHOLE
        if (!live.swapped && whole) ensureNextCover(live.fromId + ">" + live.toId)
        // Whole blend: the new cover's share is smooth(p) all the way. Before the song switches it
        // is the layer on top; after, the old cover is the layer on top with the remaining share,
        // so the picture never jumps at the switch.
        val alpha = when {
            live.swapped && holdsOld -> if (whole) 1.0 - smooth(p) else 1.0 - smooth(((p - 0.5) / 0.5).coerceIn(0.0, 1.0))
            whole && nextReady -> smooth(p)
            else -> -1.0
        }
        if (alpha >= 0.0) {
            blendImage.visibility = View.VISIBLE
            blendImage.alpha = alpha.toFloat()
        }
    }

    private fun smooth(x: Double) = x * x * (3 - 2 * x)

    private fun ensureNextCover(key: String) {
        if (loadKey == key) return
        loadKey = key
        nextReady = false
        loadNextCover { drawable ->
            if (loadKey == key && !holdsOld) {
                blendImage.setImageDrawable(drawable)
                blendImage.alpha = 0f
                nextReady = true
                // The background colors start fading to the next cover now and end with the dissolve.
                colorBlendStarted = true
                val seconds = max(AutomixLive.rampMs * (1f - AutomixLive.rampProgress) / 1000f, MIN_COLOR_SECONDS)
                onNextCoverReady(drawable, seconds)
            }
        }
    }

    private fun hideBlend() {
        // The blend ended before the song switched (a skip, a seek): put the real colors back.
        if (colorBlendStarted && !holdsOld) onColorBlendCancelled()
        colorBlendStarted = false
        if (blendImage.visibility != View.GONE) {
            blendImage.visibility = View.GONE
            blendImage.setImageDrawable(null)
        }
        holdsOld = false
        nextReady = false
        loadKey = ""
    }

    private fun setLabel(show: Boolean) {
        if (show == labelShown) return
        labelShown = show
        label.visibility = if (show) View.VISIBLE else View.GONE
        // When "Show speed" is off these stay GONE. INVISIBLE would still take space and push the player up.
        speedViews.forEach {
            it.visibility = when {
                !speedShown() -> View.GONE
                show -> View.INVISIBLE
                else -> View.VISIBLE
            }
        }
    }

    private companion object {
        const val TICK_MS = 60L
        const val MIN_COLOR_SECONDS = 0.3f
    }
}
