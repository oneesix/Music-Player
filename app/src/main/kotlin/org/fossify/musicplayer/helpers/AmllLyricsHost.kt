package org.fossify.musicplayer.helpers

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.leejlredstar.amll.compose.AmllLyricDocument
import com.leejlredstar.amll.compose.AmllLyricViewport
import com.leejlredstar.amll.compose.AmllLyricVisualParameters
import com.leejlredstar.amll.compose.calculateAmllLyricVisualParameters
import kotlinx.coroutines.delay
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.toTrack
import kotlin.math.abs

/** Master switch for the AMLL lyrics renderer. Off in stage 0; stage 3 turns it back on. */
const val AMLL_LYRICS_ENABLED = false

/**
 * Shows embedded lyrics with the AMLL Compose renderer inside the lyrics window.
 * The activity feeds it the player position (about every 150 ms); between samples it extrapolates per frame.
 */
class AmllLyricsHost(
    private val activity: ComponentActivity,
    private val textColor: () -> Int,
    private val onSeek: (Long) -> Unit
) {
    private class Values(
        val size: Int, val gap: Int, val inactive: Int, val bgOpacity: Int, val blur: Int,
        val spring: Boolean, val scroll: Boolean, val speed: Int, val postBg: Boolean
    ) {
        fun apply(p: AmllLyricVisualParameters): AmllLyricVisualParameters {
            val s = size / 100f
            return p.copy(
                baseFontSizeSp = p.baseFontSizeSp * s,
                subLineFontSizeSp = p.subLineFontSizeSp * s,
                backgroundLineFontSizeSp = p.backgroundLineFontSizeSp * s,
                lineVerticalPaddingDp = p.lineVerticalPaddingDp * s,
                lineCornerRadiusDp = p.lineCornerRadiusDp * s,
                lineGapDp = p.lineGapDp * s * gap / 100f,
                inactiveLineOpacity = inactive / 100f,
                backgroundLineOpacity = bgOpacity / 100f,
                blurDistanceScale = p.blurDistanceScale * blur / 100f,
                springEnabled = spring,
                animatedScrollEnabled = scroll,
                transitionDurationMs = (p.transitionDurationMs * 100f / speed).toInt()
            )
        }
    }

    private var document by mutableStateOf<AmllLyricDocument?>(null)
    private var loadState by mutableIntStateOf(STATE_LOADING)
    private var mediaId by mutableStateOf("")
    private var sampledMs by mutableLongStateOf(0L)
    private var seekGeneration by mutableLongStateOf(0L)
    private var playing by mutableStateOf(false)
    private var values by mutableStateOf(readValues())

    private var anchorMs = 0L
    private var anchorStamp = SystemClock.uptimeMillis()
    private var speed = 1f
    private var pendingItem: MediaItem? = null
    private var loadedId: String? = null

    val view: ComposeView = ComposeView(activity).apply {
        setContent { Content(this) }
        addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) = loadIfNeeded()
            override fun onViewDetachedFromWindow(v: android.view.View) {}
        })
    }

    fun refreshSettings() {
        values = readValues()
    }

    fun setTrack(item: MediaItem?) {
        pendingItem = item
        loadIfNeeded()
    }

    fun setPlaying(isPlaying: Boolean, playbackSpeed: Float) {
        val now = SystemClock.uptimeMillis()
        anchorMs = predict(now)
        anchorStamp = now
        speed = playbackSpeed
        playing = isPlaying
    }

    fun onSample(positionMs: Long) {
        val now = SystemClock.uptimeMillis()
        val drift = abs(positionMs - predict(now))
        if (drift > SEEK_DRIFT_MS) {
            sampledMs = positionMs
            seekGeneration++
        }
        if (drift > RESYNC_DRIFT_MS || !playing) {
            anchorMs = positionMs
            anchorStamp = now
        }
    }

    private fun predict(now: Long) = if (playing) anchorMs + ((now - anchorStamp) * speed).toLong() else anchorMs

    private fun readValues(): Values {
        fun int(name: String) = LyricsAnimStyle.settings.first { it.key == name }.let { activity.config.getPlayerValue(it.key, it.def) }
        return Values(
            int("lya_size"), int("lya_gap"), int("lya_inactive"), int("lya_bg_opacity"), int("lya_blur"),
            int("lya_spring") == 1, int("lya_scroll") == 1, int("lya_speed").coerceAtLeast(1), int("lya_postbg") == 1
        )
    }

    // Reading tags can copy a whole file, so lyrics are only loaded once the lyrics window has been opened.
    private fun loadIfNeeded() {
        if (!view.isAttachedToWindow) return
        val item = pendingItem
        val id = item?.mediaId.orEmpty()
        if (item == null || id == loadedId) return
        val track = item.toTrack() ?: return
        loadedId = id
        mediaId = id
        document = null
        loadState = STATE_LOADING
        sampledMs = 0L
        seekGeneration++
        ensureBackgroundThread {
            val doc = LyricsReader.readEmbedded(activity, track)?.let(LyricsReader::toDocument)
            activity.runOnUiThread {
                if (loadedId == id) {
                    document = doc
                    loadState = if (doc == null) STATE_NONE else STATE_READY
                }
            }
        }
    }

    @Composable
    private fun Content(host: ComposeView) {
        val position = remember { mutableLongStateOf(0L) }
        LaunchedEffect(Unit) {
            while (true) {
                position.longValue = predict(SystemClock.uptimeMillis())
                if (host.isShown && playing) withFrameNanos { } else delay(IDLE_POLL_MS)
            }
        }
        val doc = document
        if (doc == null) {
            if (loadState == STATE_NONE) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BasicText(
                        stringResource(R.string.lyw_none),
                        style = TextStyle(color = Color(textColor()), fontSize = 18.sp, textAlign = TextAlign.Center)
                    )
                }
            }
            return
        }
        val cfg = values
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val params = remember(maxWidth, maxHeight, cfg) {
                cfg.apply(calculateAmllLyricVisualParameters(maxWidth.value, maxHeight.value, false))
            }
            AmllLyricViewport(
                document = doc,
                mediaId = mediaId,
                sampledPositionMs = sampledMs,
                positionState = position,
                isPlaying = playing,
                parameters = params,
                androidPresentation = true,
                alwaysPostpositionBackground = cfg.postBg,
                onSeek = { _, ms -> onSeek(ms) },
                onInteraction = {},
                modifier = Modifier.fillMaxSize(),
                seekGeneration = seekGeneration
            )
        }
    }

    private companion object {
        const val STATE_LOADING = 0
        const val STATE_NONE = 1
        const val STATE_READY = 2
        const val SEEK_DRIFT_MS = 700L
        const val RESYNC_DRIFT_MS = 120L
        const val IDLE_POLL_MS = 100L
    }
}
