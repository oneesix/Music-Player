package org.fossify.musicplayer.helpers

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.leejlredstar.amll.compose.AmllHostStyle
import com.leejlredstar.amll.compose.AmllLyricDocument
import com.leejlredstar.amll.compose.AmllLyricViewport
import com.leejlredstar.amll.compose.LocalAmllHostStyle
import com.leejlredstar.amll.compose.calculateAmllLyricVisualParameters
import kotlinx.coroutines.delay
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.toTrack
import kotlin.math.abs
import kotlin.math.max

/**
 * Stage 3: the AMLL Compose renderer with blur, glow, spring and animated scrolling off.
 * Colors and font follow the player. The other lyrics animation settings are connected in later stages.
 */
class AmllLyricsHost(
    private val activity: ComponentActivity,
    private val textColor: () -> Int,
    private val primaryColor: () -> Int,
    private val onSeek: (Long) -> Unit
) : LyricsHost {
    private var document by mutableStateOf<AmllLyricDocument?>(null)
    private var loadState by mutableIntStateOf(STATE_LOADING)
    private var mediaId by mutableStateOf("")
    private var sampledMs by mutableLongStateOf(0L)
    private var seekGeneration by mutableLongStateOf(0L)
    private var playing by mutableStateOf(false)
    private var textArgb by mutableIntStateOf(textColor())
    private var primaryArgb by mutableIntStateOf(primaryColor())
    private var typeface by mutableStateOf(activity.appTypeface())
    private var padTop = 0
    private var padBottom = 0

    private var anchorMs = 0L
    private var anchorStamp = SystemClock.uptimeMillis()
    private var speed = 1f
    private var pendingItem: MediaItem? = null
    private var loadedId: String? = null

    override val view: ComposeView = ComposeView(activity).apply {
        setContent { Content(this) }
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) padBottom = 0
        }
    }

    override fun refreshSettings() {
        typeface = activity.appTypeface()
        syncColors()
    }

    override fun setTrack(item: MediaItem?) {
        pendingItem = item
        loadIfNeeded()
    }

    override fun setPlaying(isPlaying: Boolean, playbackSpeed: Float) {
        val now = SystemClock.uptimeMillis()
        anchorMs = predict(now)
        anchorStamp = now
        speed = playbackSpeed
        playing = isPlaying
    }

    override fun onSample(positionMs: Long) {
        val now = SystemClock.uptimeMillis()
        val drift = abs(positionMs - predict(now))
        if (drift > SEEK_DRIFT_MS) {
            jumpTo(positionMs)
        } else if (drift > RESYNC_DRIFT_MS || !playing) {
            anchorMs = positionMs
            anchorStamp = now
        }
        if (view.isShown) {
            syncColors()
            loadIfNeeded()
        }
    }

    /** The bottom value only grows, so a hiding bar doesn't shift the lines. */
    override fun setSafeArea(top: Int, bottom: Int) {
        val newBottom = max(bottom, padBottom)
        if (top == padTop && newBottom == padBottom) return
        padTop = top
        padBottom = newBottom
        view.setPadding(0, padTop, 0, padBottom)
    }

    private fun syncColors() {
        textArgb = textColor()
        primaryArgb = primaryColor()
    }

    private fun jumpTo(positionMs: Long) {
        anchorMs = positionMs
        anchorStamp = SystemClock.uptimeMillis()
        sampledMs = positionMs
        seekGeneration++
    }

    private fun predict(now: Long) = if (playing) anchorMs + ((now - anchorStamp) * speed).toLong() else anchorMs

    // Reading tags can copy a whole file, so lyrics are only loaded once the lyrics window has been opened.
    private fun loadIfNeeded() {
        if (!view.isShown) return
        val item = pendingItem
        val id = item?.mediaId.orEmpty()
        if (item == null || id == loadedId) return
        val track = item.toTrack() ?: return
        loadedId = id
        mediaId = id
        document = null
        loadState = STATE_LOADING
        ensureBackgroundThread {
            val doc = LyricsReader.readEmbedded(activity, track)
                ?.takeIf { LrcParser.looksLikeLrc(it) }
                ?.let(LyricsReader::toDocument)
            activity.runOnUiThread {
                if (loadedId == id) {
                    sampledMs = predict(SystemClock.uptimeMillis())
                    seekGeneration++
                    document = doc
                    loadState = if (doc == null) STATE_NONE else STATE_READY
                }
            }
        }
    }

    @Composable
    private fun Content(host: ComposeView) {
        val position = remember { mutableLongStateOf(0L) }
        // Line-timed lyrics don't need an update every frame; nothing is updated while hidden.
        LaunchedEffect(Unit) {
            while (true) {
                if (host.isShown) position.longValue = predict(SystemClock.uptimeMillis())
                delay(if (playing && host.isShown) PLAYING_POLL_MS else IDLE_POLL_MS)
            }
        }
        val doc = document
        if (doc == null) {
            if (loadState == STATE_NONE) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BasicText(
                        stringResource(R.string.lyw_none),
                        style = TextStyle(color = Color(textArgb), fontSize = 18.sp, textAlign = TextAlign.Center)
                    )
                }
            }
            return
        }
        val face = typeface
        val font = remember(face) { FontFamily(face) }
        val style = AmllHostStyle(
            activeColor = Color(primaryArgb),
            inactiveColor = Color(textArgb),
            subLineColor = Color(textArgb),
            dotColor = Color(textArgb),
            fontFamily = font,
            blur = false,
            glow = false
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // reducedMotion = true turns off spring, animated scrolling and transitions.
            val params = remember(maxWidth, maxHeight) {
                calculateAmllLyricVisualParameters(maxWidth.value, maxHeight.value, true)
            }
            CompositionLocalProvider(LocalAmllHostStyle provides style) {
                AmllLyricViewport(
                    document = doc,
                    mediaId = mediaId,
                    sampledPositionMs = sampledMs,
                    positionState = position,
                    isPlaying = playing,
                    parameters = params,
                    androidPresentation = true,
                    onSeek = { _, ms ->
                        jumpTo(ms)
                        onSeek(ms)
                    },
                    onInteraction = {},
                    modifier = Modifier.fillMaxSize(),
                    seekGeneration = seekGeneration
                )
            }
        }
    }

    private companion object {
        const val STATE_LOADING = 0
        const val STATE_NONE = 1
        const val STATE_READY = 2
        const val SEEK_DRIFT_MS = 700L
        const val RESYNC_DRIFT_MS = 120L
        const val IDLE_POLL_MS = 100L
        const val PLAYING_POLL_MS = 50L
    }
}
