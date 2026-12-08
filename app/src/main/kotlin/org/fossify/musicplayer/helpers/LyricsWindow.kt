package org.fossify.musicplayer.helpers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Outline
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityTrackBinding
import org.fossify.musicplayer.extensions.config
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** The lyrics window: the player's own views move into a top bar, the bottom bar stays. */
class LyricsWindow(
    private val activity: ComponentActivity,
    private val binding: ActivityTrackBinding,
    private val textColor: () -> Int,
    private val restyle: () -> Unit
) {
    private var progress = 0f
    private var opened = false
    private var hidden = 0f
    private var swallow = false
    private var routed: View? = null
    private var animator: ValueAnimator? = null
    private var hideAnimator: ValueAnimator? = null
    private var content: LyricsFadeLayout? = null
    private var lyricsView: View? = null

    /** Called with the space (px) the top and bottom bars cover, so lyrics can be padded to match. */
    var onSafeArea: ((top: Int, bottom: Int) -> Unit)? = null
    private val saved = HashMap<View, FloatArray>()
    private val density = activity.resources.displayMetrics.density
    private val hide = Runnable { animateHidden(1f) }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = close()
    }

    private fun value(key: String): Int {
        val setting = LyricsWindowStyle.settings.first { it.key == "lyw_$key" }
        return activity.config.getPlayerValue(setting.key, setting.def)
    }

    private fun px(key: String) = value(key) * density

    fun toggle() = if (opened) close() else open()

    private fun open() {
        val container = container()
        container.visibility = View.VISIBLE
        (container.getChildAt(0) as? TextView)?.takeIf { lyricsView == null }?.setTextColor(textColor())
        opened = true
        back.isEnabled = true
        (binding.activityTrackHolder.parent as? View)?.scrollTo(0, 0)
        binding.activityTrackAlbumCard.setOnClickListener { close() }
        run(1f)
        restartTimer()
    }

    private fun container(): LyricsFadeLayout {
        content?.let { return it }
        activity.onBackPressedDispatcher.addCallback(activity, back)
        val container = LyricsFadeLayout(activity)
        val params = ConstraintLayout.LayoutParams(0, 0).apply {
            topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        }
        container.alpha = 0f
        binding.activityTrackHolder.addView(container, 0, params)
        content = container
        setLyricsView(lyricsView)
        return container
    }

    /** Puts your own lyrics view in the window. Pass null to show "No lyrics". */
    fun setLyricsView(view: View?) {
        lyricsView = view
        val container = content ?: return
        container.removeAllViews()
        val shown = view ?: TextView(activity).apply {
            setText(R.string.lyw_none)
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(textColor())
        }
        lyricsView = shown.takeIf { view != null }
        (shown.parent as? ViewGroup)?.removeView(shown)
        container.addView(shown, FrameLayout.LayoutParams(-1, -1))
        resume()
    }

    private fun close() {
        opened = false
        back.isEnabled = false
        binding.root.removeCallbacks(hide)
        binding.activityTrackAlbumCard.setOnClickListener(null)
        binding.activityTrackAlbumCard.isClickable = false
        animateHidden(0f)
        run(0f)
    }

    private fun spring(t: Float, opening: Boolean): Float {
        if (t >= 1f) return 1f
        val time = t * 0.6f
        if (!opening) {
            val w = sqrt(280f)
            return 1f - (1f + w * time) * exp(-w * time)
        }
        val w = sqrt(230f)
        val z = 0.82f
        val wd = w * sqrt(1f - z * z)
        return 1f - exp(-z * w * time) * (cos(wd * time) + z * w / wd * sin(wd * time))
    }

    private fun run(target: Float) {
        animator?.cancel()
        val from = progress
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 60000L / value("speed")
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = from + (target - from) * spring(it.animatedFraction, target == 1f)
                apply()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled) return
                    progress = target
                    if (target == 0f) {
                        content?.visibility = View.GONE
                        suspend()
                        restyle()
                    } else {
                        apply()
                    }
                }
            })
            start()
        }
    }

    private fun animateHidden(target: Float) {
        hideAnimator?.cancel()
        hideAnimator = ValueAnimator.ofFloat(hidden, target).apply {
            duration = 420L
            addUpdateListener {
                hidden = it.animatedValue as Float
                apply()
            }
            start()
        }
    }

    private fun restartTimer() {
        binding.root.removeCallbacks(hide)
        if (opened && value("keep") == 0) {
            binding.root.postDelayed(hide, value("wait") * 1000L)
        }
    }

    /** Returns true when the touch only brought the hidden bottom bar back. */
    fun onTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            swallow = opened && hidden > 0.5f
            if (swallow) animateHidden(0f)
            routed = if (opened && !swallow) routeTarget(event) else null
        }
        val ended = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
        if (ended) {
            restartTimer()
        } else {
            binding.root.removeCallbacks(hide)
        }
        routed?.let { target ->
            sendTo(target, event)
            if (ended) routed = null
            return true
        }
        return swallow
    }

    /**
     * Like, more and the progress bar are moved far away from their parents. Android only sends a touch to a child
     * that is inside its parent's bounds, so these views would never get it. The window gives it to them directly.
     */
    private fun routeTarget(event: MotionEvent): View? {
        val location = IntArray(2)
        return listOf(binding.activityTrackLike, binding.activityTrackMore, binding.activityTrackProgressbar)
            .firstOrNull { view ->
                if (!saved.containsKey(view) || view.visibility != View.VISIBLE || !view.isEnabled ||
                    view.alpha < 0.1f || view.width == 0
                ) {
                    return@firstOrNull false
                }
                view.getLocationOnScreen(location)
                event.rawX >= location[0] && event.rawX <= location[0] + view.width * view.scaleX &&
                    event.rawY >= location[1] && event.rawY <= location[1] + view.height * view.scaleY
            }
    }

    private fun sendTo(target: View, event: MotionEvent) {
        val location = IntArray(2)
        target.getLocationOnScreen(location)
        val copy = MotionEvent.obtain(event)
        copy.setLocation((event.rawX - location[0]) / target.scaleX, (event.rawY - location[1]) / target.scaleY)
        target.dispatchTouchEvent(copy)
        copy.recycle()
    }

    /** Puts every moved view back where the player had it. */
    fun suspend() {
        saved.forEach { (view, s) ->
            view.translationX = s[0]
            view.translationY = s[1]
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = s[2]
            if (s[3] == 1f) view.visibility = View.VISIBLE
        }
        saved.clear()
    }

    fun resume() {
        if (progress > 0f) binding.root.post { apply() }
    }

    private fun keep(view: View) {
        saved.getOrPut(view) { floatArrayOf(view.translationX, view.translationY, view.alpha, 0f) }
        var parent = view.parent
        while (parent is ViewGroup && parent !== binding.root) {
            parent.clipChildren = false
            parent.clipToPadding = false
            parent = parent.parent
        }
    }

    private fun position(view: View): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        var current = view
        while (current !== binding.activityTrackHolder) {
            val base = saved[current]
            x += current.left + (base?.get(0) ?: current.translationX)
            y += current.top + (base?.get(1) ?: current.translationY)
            current = current.parent as? View ?: break
        }
        return x to y
    }

    private fun move(view: View, x: Float, y: Float, scale: Float) {
        keep(view)
        val base = saved.getValue(view)
        val (startX, startY) = position(view)
        view.pivotX = 0f
        view.pivotY = 0f
        view.translationX = base[0] + (x - startX) * progress
        view.translationY = base[1] + (y - startY) * progress
        view.scaleX = 1f + (scale - 1f) * progress
        view.scaleY = view.scaleX
    }

    private fun fade(view: View, shown: Boolean) {
        keep(view)
        val base = saved.getValue(view)
        view.alpha = if (shown) base[2] else base[2] * (1f - progress).coerceIn(0f, 1f)
        if (!shown && progress == 1f && view.visibility == View.VISIBLE) {
            base[3] = 1f
            view.visibility = View.INVISIBLE
        } else if (progress < 1f && base[3] == 1f) {
            view.visibility = View.VISIBLE
        }
    }

    private fun apply() {
        val holder = binding.activityTrackHolder
        if (holder.width == 0 || progress == 0f && !opened) return

        val location = IntArray(2)
        holder.getLocationInWindow(location)
        val inset = ViewCompat.getRootWindowInsets(holder)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val top = max(0, inset - location[1]) + px("top_space")
        val side = px("side")
        val art = px("art")

        var buttonHeight = 0f

        binding.apply {
            val card = activityTrackAlbumCard
            if (art > 0f && card.width > 0) {
                val scale = art / card.width
                move(card, side, top - px("u_cover"), scale)
                val start = PlayerStyle.values(activity)["album_radius"] * density
                val radius = start + (px("radius") / scale - start) * progress
                card.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, max(0f, radius))
                    }
                }
                card.clipToOutline = true
                card.invalidateOutline()
            } else {
                fade(card, false)
            }

            var right = holder.width - side
            val spacing = (position(activityTrackMore).first - position(activityTrackLike).first - activityTrackLike.width)
                .coerceAtLeast(0f)
            listOf(activityTrackMore to "more", activityTrackLike to "like").forEach { (view, name) ->
                val shown = value(name) == 1 && view.width > 0
                if (shown) {
                    right -= view.width
                    buttonHeight = max(buttonHeight, view.height.toFloat())
                    move(view, right, top + (max(art, view.height.toFloat()) - view.height) / 2 - px("u_$name"), 1f)
                    right -= spacing
                }
                fade(view, shown)
            }

            val textX = side + if (art > 0f) art + px("gap") else 0f
            val available = max(0f, right - textX)
            var textY = top
            listOf(activityTrackTitle to "title", activityTrackArtist to "artist").forEach { (view, name) ->
                val size = value(name) * activity.resources.displayMetrics.scaledDensity
                val scale = size / view.textSize
                val textWidth = view.layout?.getLineWidth(0) ?: 0f
                val textLeft = view.paddingLeft + (view.layout?.getLineLeft(0) ?: 0f) - view.scrollX
                val centering = if (value("center") == 1) max(0f, (available - textWidth * scale) / 2) else 0f
                move(view, textX + centering - textLeft * scale, textY - px("u_$name"), scale)
                textY += size * 1.35f
            }

            val away = 320 * density * hidden * progress
            listOf(
                "u_seek" to listOf(activityTrackProgressbar, activityTrackMixOverlay),
                "u_time" to listOf<View>(
                    activityTrackProgressCurrent, activityTrackProgressMax, activityTrackSpeed,
                    activityTrackSpeedIcon, activityTrackSpeedClickArea, activityTrackMixLabel
                ),
                "u_controls" to listOf(activityTrackControlsRow),
                "u_volume" to listOf(activityTrackVolumeRow),
                "u_left" to listOf(activityTrackPillNav),
                "u_right" to listOf(activityTrackPillMode)
            ).forEach { (key, views) ->
                views.forEach { view ->
                    keep(view)
                    val base = saved.getValue(view)
                    view.translationY = base[1] - px(key) * progress + away
                    view.alpha = base[2] * (1f - hidden * progress)
                }
            }

            fade(activityTrackLyrics, false)
            fade(activityTrackAppbar, false)
            fade(activityTrackTopShadow, false)
            fade(nextTrackHolder, false)
        }
        updateEdges(top + max(art, buttonHeight) + 12 * density)
    }

    private fun updateEdges(headerBottom: Float) {
        val container = content ?: return
        val seek = binding.activityTrackProgressbar
        val seekTop = position(seek).second - px("u_seek")
        val topEnd = headerBottom + px("top_pos")
        val bottomStart = seekTop - 16 * density - px("bottom_pos")
        container.alpha = progress.coerceIn(0f, 1f)
        container.setEdges(
            edge("top", topEnd, value("top_strength") / 100f),
            edge("bottom", bottomStart, value("bottom_strength") / 100f * (1f - hidden))
        )
        onSafeArea?.invoke(
            headerBottom.toInt(),
            max(0f, (container.height - seekTop + 16 * density) * (1f - hidden)).toInt()
        )
    }

    // For the bottom bar the soft edge ends where the bar starts.
    private fun edge(bar: String, end: Float, strength: Float) = LyricsFadeLayout.Edge(
        end, px("${bar}_fade"), strength, value("${bar}_haze") == 1, max(1f, px("${bar}_blur"))
    )
}
