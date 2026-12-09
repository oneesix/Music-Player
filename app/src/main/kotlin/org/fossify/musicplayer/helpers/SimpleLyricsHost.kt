package org.fossify.musicplayer.helpers

import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.musicplayer.helpers.spica.SmoothClock
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.toTrack
import kotlin.math.max

/**
 * Stage 2 lyrics view: a plain RecyclerView of LRC lines, no Compose and no animation.
 * The active line uses the primary color, the others the text color at reduced opacity.
 * Uses the app font and the existing "Lyrics text size" and "Space between lines" settings.
 * The activity feeds it the player position; the view only does work when the active line changes.
 */
class SimpleLyricsHost(
    private val activity: ComponentActivity,
    private val textColor: () -> Int,
    private val primaryColor: () -> Int,
    private val onSeek: (Long) -> Unit,
    private val livePlayer: () -> Player? = { null }
) : LyricsHost {
    private val clock = SmoothClock()
    private val nextLine = Runnable { syncIndex() }
    private val density = activity.resources.displayMetrics.density
    private var lines: List<LrcLine> = emptyList()
    private var activeIndex = -1
    private var lastPositionMs = 0L
    private var isPlaying = false
    private var speed = 1f
    private var wordMode = false
    private var glow = 0f
    private var lift = 1f
    private var inactivePercent = 20
    private var pendingItem: MediaItem? = null
    private var loadedId: String? = null
    private var sizeSp = BASE_SIZE_SP
    private var gapDp = BASE_GAP_DP
    private var typeface: Typeface = Typeface.DEFAULT_BOLD
    private var shownText = 0
    private var shownPrimary = 0
    private var followPausedUntil = 0L
    private var userScrolling = false
    private var needsCenter = false
    private var padTop = 0
    private var padBottom = 0

    private val lm = LinearLayoutManager(activity)
    private val lineAdapter = LineAdapter()

    // Lets the first and last line reach the middle of the visible area.
    private val spacer = object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val pos = parent.getChildAdapterPosition(view)
            val half = ((parent.height - parent.paddingTop - parent.paddingBottom) / 2 - sizeSp * density)
                .toInt().coerceAtLeast(0)
            if (pos == 0) outRect.top = half
            if (pos == state.itemCount - 1) outRect.bottom = half
        }
    }

    private val list = RecyclerView(activity).apply {
        layoutManager = lm
        adapter = lineAdapter
        itemAnimator = null
        clipToPadding = false
        clipChildren = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addItemDecoration(spacer)
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    userScrolling = true
                    followPausedUntil = Long.MAX_VALUE
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE && userScrolling) {
                    userScrolling = false
                    followPausedUntil = SystemClock.uptimeMillis() + FOLLOW_RESUME_MS
                }
            }
        })
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                padBottom = 0
                needsCenter = true
                post { centerActive() }
            }
        }
    }

    private val empty = TextView(activity).apply {
        setText(R.string.lyw_none)
        textSize = 18f
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    override val view: FrameLayout = FrameLayout(activity).apply {
        addView(list, FrameLayout.LayoutParams(-1, -1))
        addView(empty, FrameLayout.LayoutParams(-1, -1))
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                loadIfNeeded()
                syncIndex()
            }

            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    init {
        refreshSettings()
    }

    /** Re-reads the size and gap settings and the app font. Call from onResume. */
    override fun refreshSettings() {
        val size = BASE_SIZE_SP * value("lya_size") / 100f
        val gap = BASE_GAP_DP * value("lya_gap") / 100f
        val face = activity.appTypeface()
        val word = value("lya_word") == 1
        val newGlow = value("lya_wglow") / 100f
        val newLift = value("lya_wlift") / 100f
        val inactive = value("lya_inactive")
        if (word != wordMode || newGlow != glow || newLift != lift || inactive != inactivePercent) {
            wordMode = word
            glow = newGlow
            lift = newLift
            inactivePercent = inactive
            lineAdapter.notifyDataSetChanged()
        }
        if (size != sizeSp || gap != gapDp || face != typeface) {
            sizeSp = size
            gapDp = gap
            typeface = face
            lineAdapter.notifyDataSetChanged()
            list.invalidateItemDecorations()
            needsCenter = true
            list.post { centerActive() }
        }
    }

    override fun setTrack(item: MediaItem?) {
        pendingItem = item
        loadIfNeeded()
    }

    /** Called with the player position about every 150 ms. */
    override fun onSample(positionMs: Long) {
        lastPositionMs = positionMs
        if (!view.isShown) return
        loadIfNeeded()
        syncIndex()
    }

    override fun setPlaying(isPlaying: Boolean, playbackSpeed: Float) {
        this.isPlaying = isPlaying
        speed = playbackSpeed
        lm.findViewByPosition(activeIndex)?.invalidate()
    }

    private fun running() = livePlayer()?.isPlaying ?: isPlaying

    /** Read every frame by the word sweep: the live player position, smoothed. */
    private fun now(): Long {
        val sample = livePlayer()?.currentPosition ?: lastPositionMs
        return clock.time(sample, running(), speed)
    }

    /** Switches lines on time instead of waiting for the next 150 ms sample. */
    private fun scheduleNextLine(position: Long) {
        list.removeCallbacks(nextLine)
        val next = lines.getOrNull(activeIndex + 1) ?: return
        if (!running()) return
        val wait = ((next.timeMs - position) / speed).toLong()
        if (wait in 0..NEXT_LINE_WINDOW_MS) list.postDelayed(nextLine, wait + 8)
    }

    /** Space (px) the top and bottom bars cover. The bottom value only grows, so a hiding bar doesn't shift the lines. */
    override fun setSafeArea(top: Int, bottom: Int) {
        val newBottom = max(bottom, padBottom)
        if (top == padTop && newBottom == padBottom) return
        padTop = top
        padBottom = newBottom
        list.setPadding(0, padTop, 0, padBottom)
        list.invalidateItemDecorations()
        needsCenter = true
        list.post { centerActive() }
    }

    private fun value(key: String): Int {
        val setting = LyricsAnimStyle.settings.first { it.key == key }
        return activity.config.getPlayerValue(setting.key, setting.def)
    }

    private fun syncIndex() {
        if (!view.isShown) return
        val text = textColor()
        val primary = primaryColor()
        empty.setTextColor(text)
        if (lines.isEmpty()) return
        if (text != shownText || primary != shownPrimary) {
            shownText = text
            shownPrimary = primary
            lineAdapter.notifyItemRangeChanged(0, lines.size, PAYLOAD_COLOR)
        }
        val position = now()
        var index = LrcParser.indexAt(lines, position)
        // The smoothed clock may step back a few ms: don't flicker to the previous line.
        if (index == activeIndex - 1 && lines[activeIndex].timeMs - position < BACK_TOLERANCE_MS) index = activeIndex
        if (index != activeIndex) {
            val old = activeIndex
            activeIndex = index
            if (old >= 0) lineAdapter.notifyItemChanged(old, PAYLOAD_COLOR)
            if (index >= 0) lineAdapter.notifyItemChanged(index, PAYLOAD_COLOR)
            needsCenter = true
        }
        if (needsCenter) centerActive()
        if (wordMode) lm.findViewByPosition(activeIndex)?.invalidate()
        scheduleNextLine(position)
    }

    /** Jumps (no animation) so the active line sits in the middle of the area between the bars. */
    private fun centerActive() {
        if (!needsCenter || lines.isEmpty() || list.height == 0 || !view.isShown) return
        if (SystemClock.uptimeMillis() < followPausedUntil) return
        val index = max(activeIndex, 0)
        val center = list.paddingTop + (list.height - list.paddingTop - list.paddingBottom) / 2
        val child = lm.findViewByPosition(index)
        needsCenter = false
        if (child != null) {
            val dy = child.top + child.height / 2 - center
            if (dy != 0) list.scrollBy(0, dy)
        } else {
            lm.scrollToPositionWithOffset(index, center - list.paddingTop)
            list.post {
                lm.findViewByPosition(index)?.let { list.scrollBy(0, it.top + it.height / 2 - center) }
            }
        }
    }

    // Reading tags can copy a whole file, so lyrics are only loaded once the lyrics window is showing.
    private fun loadIfNeeded() {
        if (!view.isShown) return
        val item = pendingItem
        val id = item?.mediaId.orEmpty()
        if (item == null || id == loadedId) return
        val track = item.toTrack() ?: return
        loadedId = id
        show(emptyList())
        empty.visibility = View.GONE
        ensureBackgroundThread {
            val text = LyricsReader.readEmbedded(activity, track)
            val parsed = if (text != null) TimedLyrics.parse(text) else emptyList()
            activity.runOnUiThread {
                if (loadedId == id) {
                    show(parsed)
                    empty.visibility = if (parsed.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun show(parsed: List<LrcLine>) {
        lines = parsed
        activeIndex = LrcParser.indexAt(parsed, now())
        lineAdapter.notifyDataSetChanged()
        list.invalidateItemDecorations()
        needsCenter = true
        list.post { centerActive() }
    }

    private fun colorFor(position: Int): Int =
        if (position == activeIndex) {
            shownPrimary
        } else {
            withAlpha(shownText, if (wordMode) inactivePercent * 255 / 100 else INACTIVE_ALPHA)
        }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    private class LineHolder(val text: KaraokeTextView) : RecyclerView.ViewHolder(text)

    private inner class LineAdapter : RecyclerView.Adapter<LineHolder>() {
        override fun getItemCount() = lines.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineHolder {
            val tv = KaraokeTextView(activity).apply {
                nowMs = { now() }
                playing = { running() }
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                gravity = Gravity.START
            }
            val holder = LineHolder(tv)
            tv.setOnClickListener {
                val pos = holder.layoutPosition
                if (pos in lines.indices) {
                    followPausedUntil = 0L
                    val target = lines[pos].timeMs
                    clock.expectSeek(target)
                    onSeek(target)
                    needsCenter = true
                    syncIndex()
                }
            }
            return holder
        }

        override fun onBindViewHolder(holder: LineHolder, position: Int) = bind(holder, position, true)

        override fun onBindViewHolder(holder: LineHolder, position: Int, payloads: MutableList<Any>) =
            bind(holder, position, payloads.isEmpty())

        private fun bind(holder: LineHolder, position: Int, full: Boolean) {
            val tv = holder.text
            if (full) {
                tv.text = lines[position].text
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
                tv.setTypeface(typeface, Typeface.BOLD)
                val side = (SIDE_DP * density).toInt()
                val vertical = (gapDp / 2f * density).toInt()
                tv.setPadding(side, vertical, side, vertical)
            }
            tv.setTextColor(colorFor(position))
            tv.glow = glow
            tv.lift = lift
            val words = if (wordMode && position == activeIndex) lines[position].words else emptyList()
            tv.setKaraoke(words, shownPrimary, withAlpha(shownPrimary, DIM_ALPHA))
        }
    }

    private companion object {
        const val BASE_SIZE_SP = 26f
        const val BASE_GAP_DP = 12f
        const val SIDE_DP = 28
        const val INACTIVE_ALPHA = 0x73
        const val FOLLOW_RESUME_MS = 3000L
        const val DIM_ALPHA = 0x1F
        const val NEXT_LINE_WINDOW_MS = 250L
        const val BACK_TOLERANCE_MS = 150L
        const val PAYLOAD_COLOR = "color"
    }
}
