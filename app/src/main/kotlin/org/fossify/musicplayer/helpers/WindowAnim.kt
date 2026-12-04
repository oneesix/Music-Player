package org.fossify.musicplayer.helpers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import java.lang.ref.WeakReference

/** Settings of the window animation (Settings - Appearance - Window animation). Stored as "wanim_<key>". */
object WindowAnim {
    const val KEY_ENABLED = "enabled"
    const val KEY_BLUR_ON = "blur_on"
    const val KEY_KEEP_CORNERS = "keep_corners"
    const val KEY_OPEN_MS = "open_ms"
    const val KEY_CLOSE_MS = "close_ms"
    const val KEY_POPUP_MS = "popup_ms"
    const val KEY_START_SIZE = "start_size"
    const val KEY_RADIUS = "radius"
    const val KEY_SHADOW = "shadow"
    const val KEY_BACK_SIZE = "back_size"
    const val KEY_BACK_SHIFT = "back_shift"
    const val KEY_BACK_BLUR = "back_blur"
    const val KEY_BACKDROP = "backdrop"
    const val KEY_POPUP_BLUR = "popup_blur"
    const val KEY_POPUP_DIM = "popup_dim"
    const val KEY_POPUP_SIZE = "popup_size"

    const val OPEN = "open"
    const val CLOSE = "close"

    const val BACKDROP_DIM = 0
    const val BACKDROP_THEME = 1
    const val BACKDROP_BLACK = 2

    const val CURVE_CUSTOM = 6

    class Curve(@StringRes val label: Int, val x1: Float, val y1: Float, val x2: Float, val y2: Float)

    val curves = listOf(
        Curve(R.string.wa_curve_emphasized, 0.05f, 0.7f, 0.1f, 1f),
        Curve(R.string.wa_curve_strong, 0.23f, 1f, 0.32f, 1f),
        Curve(R.string.wa_curve_standard, 0.4f, 0f, 0.2f, 1f),
        Curve(R.string.wa_curve_ease_in_out, 0.65f, 0f, 0.35f, 1f),
        Curve(R.string.wa_curve_overshoot, 0.34f, 1.56f, 0.64f, 1f),
        Curve(R.string.wa_curve_linear, 0f, 0f, 1f, 1f),
        Curve(R.string.wa_curve_custom, 0f, 0f, 1f, 1f),
    )

    val backdrops = listOf(
        BACKDROP_DIM to R.string.wa_backdrop_dim,
        BACKDROP_THEME to R.string.wa_backdrop_theme,
        BACKDROP_BLACK to R.string.wa_backdrop_black,
    )

    val settings = listOf(
        GlassSetting(KEY_ENABLED, R.string.wa_enabled, 0, 1, 1, "", R.string.wa_group_general, GlassSetting.SWITCH),
        GlassSetting(KEY_BLUR_ON, R.string.wa_blur_on, 0, 1, 1, "", R.string.wa_group_general, GlassSetting.SWITCH),
        GlassSetting(KEY_KEEP_CORNERS, R.string.wa_keep_corners, 0, 1, 0, "", R.string.wa_group_general, GlassSetting.SWITCH),
        GlassSetting(KEY_OPEN_MS, R.string.wa_open_ms, 100, 1500, 450, "ms", R.string.wa_group_timing),
        GlassSetting(KEY_CLOSE_MS, R.string.wa_close_ms, 100, 1500, 320, "ms", R.string.wa_group_timing),
        GlassSetting(KEY_POPUP_MS, R.string.wa_popup_ms, 100, 1500, 375, "ms", R.string.wa_group_timing),
        GlassSetting(KEY_START_SIZE, R.string.wa_start_size, 30, 100, 50, "%", R.string.wa_group_new),
        GlassSetting(KEY_RADIUS, R.string.wa_radius, 0, 48, 28, "dp", R.string.wa_group_new),
        GlassSetting(KEY_SHADOW, R.string.wa_shadow, 0, 100, 50, "%", R.string.wa_group_new),
        GlassSetting(KEY_BACK_SIZE, R.string.wa_back_size, 50, 100, 74, "%", R.string.wa_group_back),
        GlassSetting(KEY_BACK_SHIFT, R.string.wa_back_shift, 0, 20, 6, "%", R.string.wa_group_back),
        GlassSetting(KEY_BACK_BLUR, R.string.wa_back_blur, 0, 40, 24, "dp", R.string.wa_group_back),
        GlassSetting(KEY_POPUP_BLUR, R.string.wa_popup_blur, 0, 40, 18, "dp", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_DIM, R.string.wa_popup_dim, 0, 90, 50, "%", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_SIZE, R.string.wa_popup_size, 70, 100, 92, "%", R.string.wa_group_popup),
    )

    fun setting(key: String) = settings.first { it.key == key }

    fun curveKey(prefix: String) = "${prefix}_curve"

    fun defaultCurve(prefix: String) = if (prefix == OPEN) 0 else 1

    /** The four points of a custom curve, in percent. */
    fun customSettings(prefix: String): List<GlassSetting> {
        val d = if (prefix == OPEN) intArrayOf(5, 70, 10, 100) else intArrayOf(23, 100, 32, 100)
        return listOf(
            GlassSetting("${prefix}_x1", R.string.wa_curve_x1, 0, 100, d[0], "%", R.string.wa_group_timing),
            GlassSetting("${prefix}_y1", R.string.wa_curve_y1, -50, 150, d[1], "%", R.string.wa_group_timing),
            GlassSetting("${prefix}_x2", R.string.wa_curve_x2, 0, 100, d[2], "%", R.string.wa_group_timing),
            GlassSetting("${prefix}_y2", R.string.wa_curve_y2, -50, 150, d[3], "%", R.string.wa_group_timing),
        )
    }

    fun curveOf(config: Config, prefix: String): FloatArray {
        val index = config.getWindowAnimValue(curveKey(prefix), defaultCurve(prefix)).coerceIn(0, curves.lastIndex)
        if (index != CURVE_CUSTOM) {
            val c = curves[index]
            return floatArrayOf(c.x1, c.y1, c.x2, c.y2)
        }

        val v = customSettings(prefix).map { config.getWindowAnimValue(it.key, it.def) / 100f }
        return floatArrayOf(v[0], v[1], v[2], v[3])
    }

    fun interpolator(c: FloatArray) = PathInterpolator(c[0].coerceIn(0f, 1f), c[1], c[2].coerceIn(0f, 1f), c[3])

    /** Blur needs Android 12. Older phones skip it. */
    fun setBlur(view: View, radius: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return
        }

        view.setRenderEffect(
            if (radius > 0.5f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) else null
        )
    }

    private var pausedActivity: WeakReference<Activity>? = null
    private var pausedAt = 0L

    fun notePaused(activity: Activity) {
        pausedActivity = WeakReference(activity)
        pausedAt = SystemClock.elapsedRealtime()
    }

    /** The screen that was just left to open [self], if it is still visible below it. */
    fun activityBelow(self: Activity): Activity? {
        val other = pausedActivity?.get() ?: return null
        if (other === self || other.isFinishing || other.isDestroyed) {
            return null
        }

        return if (SystemClock.elapsedRealtime() - pausedAt < 1500L) other else null
    }

    /** Clears what a closed window left on the screen below it. */
    fun clearEffects(activity: Activity) {
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        if (content.scaleX != 1f || content.scaleY != 1f || content.translationX != 0f) {
            content.scaleX = 1f
            content.scaleY = 1f
            content.translationX = 0f
            setBlur(content, 0f)
        }
    }

    fun viewBackdrop(host: View): (Int) -> (() -> Unit) = fun(color: Int): () -> Unit {
        val old = host.background
        host.setBackgroundColor(color)
        return { host.background = old }
    }

    /** For the player: its own window turns see-through and the screen below gets the backdrop color. */
    fun playerBackdrop(self: Activity, below: Activity?): (Int) -> (() -> Unit) = fun(color: Int): () -> Unit {
        val selfOld = self.window.decorView.background
        self.window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val belowWindow: Window? = below?.window
        val belowOld = belowWindow?.decorView?.background
        belowWindow?.setBackgroundDrawable(ColorDrawable(color))
        return {
            self.window.setBackgroundDrawable(selfOld)
            belowWindow?.setBackgroundDrawable(belowOld)
        }
    }
}

class WindowAnimStyle(
    val enabled: Boolean,
    val blurOn: Boolean,
    val keepCorners: Boolean,
    val openMs: Long,
    val closeMs: Long,
    val popupMs: Long,
    val openCurve: FloatArray,
    val closeCurve: FloatArray,
    val startSize: Float,
    val radiusPx: Float,
    val shadowPx: Float,
    val backSize: Float,
    val backShift: Float,
    val backBlurPx: Float,
    val backdrop: Int,
    val popupBlurPx: Float,
    val popupDim: Float,
    val popupSize: Float,
) {
    companion object {
        fun from(context: Context): WindowAnimStyle {
            val config = context.config
            val density = context.resources.displayMetrics.density
            fun int(key: String) = config.getWindowAnimValue(key, WindowAnim.setting(key).def)

            return WindowAnimStyle(
                enabled = int(WindowAnim.KEY_ENABLED) == 1,
                blurOn = int(WindowAnim.KEY_BLUR_ON) == 1,
                keepCorners = int(WindowAnim.KEY_KEEP_CORNERS) == 1,
                openMs = int(WindowAnim.KEY_OPEN_MS).toLong(),
                closeMs = int(WindowAnim.KEY_CLOSE_MS).toLong(),
                popupMs = int(WindowAnim.KEY_POPUP_MS).toLong(),
                openCurve = WindowAnim.curveOf(config, WindowAnim.OPEN),
                closeCurve = WindowAnim.curveOf(config, WindowAnim.CLOSE),
                startSize = int(WindowAnim.KEY_START_SIZE) / 100f,
                radiusPx = int(WindowAnim.KEY_RADIUS) * density,
                shadowPx = int(WindowAnim.KEY_SHADOW) / 100f * 24f * density,
                backSize = int(WindowAnim.KEY_BACK_SIZE) / 100f,
                backShift = int(WindowAnim.KEY_BACK_SHIFT) / 100f,
                backBlurPx = int(WindowAnim.KEY_BACK_BLUR) * density,
                backdrop = config.getWindowAnimValue(WindowAnim.KEY_BACKDROP, WindowAnim.BACKDROP_DIM),
                popupBlurPx = int(WindowAnim.KEY_POPUP_BLUR) * density,
                popupDim = int(WindowAnim.KEY_POPUP_DIM) / 100f,
                popupSize = int(WindowAnim.KEY_POPUP_SIZE) / 100f,
            )
        }
    }
}

internal class RoundOutline : ViewOutlineProvider() {
    var radius = 0f

    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
}

/**
 * Opens or closes one window: [front] slides in from the right (or back out) and the window
 * below it, [back], shrinks, shifts left and blurs. Call [start] once. [onEnd] runs when it is over.
 */
class WindowTransition(
    private val context: Context,
    private val front: View,
    private val back: View?,
    private val opening: Boolean,
    private val style: WindowAnimStyle,
    private val backdrop: ((Int) -> (() -> Unit))? = null,
    private val onEnd: () -> Unit,
) {
    private val frontOutline = RoundOutline()
    private val backOutline = RoundOutline()
    private val frontHadBackground = front.background != null
    private val oldFrontProvider = front.outlineProvider
    private val oldFrontClip = front.clipToOutline
    private val oldFrontElevation = front.elevation
    private val oldBackProvider = back?.outlineProvider
    private val oldBackClip = back?.clipToOutline ?: false
    private var animator: ValueAnimator? = null
    private var restoreBackdrop: (() -> Unit)? = null
    private var done = false

    fun start() {
        front.doOnPreDraw {
            if (!done) {
                begin()
            }
        }

        // If the window never draws (for example the app is in the background), do not get stuck.
        val duration = if (opening) style.openMs else style.closeMs
        Handler(Looper.getMainLooper()).postDelayed({ finishNow() }, duration + 800L)
    }

    /** Jumps to the end state, for example when another window opens before this one is finished. */
    fun finishNow() {
        if (done) {
            return
        }

        val a = animator
        if (a != null) {
            a.end()
        } else {
            complete()
        }
    }

    private fun backdropColor(): Int {
        val bg = context.getProperBackgroundColor()
        return when (style.backdrop) {
            WindowAnim.BACKDROP_THEME -> bg
            WindowAnim.BACKDROP_BLACK -> Color.BLACK
            else -> ColorUtils.blendARGB(bg, Color.BLACK, 0.35f)
        }
    }

    private fun begin() {
        if (!frontHadBackground) {
            front.setBackgroundColor(context.getProperBackgroundColor())
        }

        front.outlineProvider = frontOutline
        front.clipToOutline = true
        back?.let {
            it.outlineProvider = backOutline
            it.clipToOutline = true
        }

        restoreBackdrop = backdrop?.invoke(backdropColor())
        update(if (opening) 0f else 1f)

        val interpolator = WindowAnim.interpolator(if (opening) style.openCurve else style.closeCurve)
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = if (opening) style.openMs else style.closeMs
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            val c = interpolator.getInterpolation(it.animatedValue as Float)
            update(if (opening) c else 1f - c)
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                complete()
            }
        })
        animator = a
        a.start()
    }

    /** p is 0 when the front window is away on the right and 1 when it is fully open. */
    private fun update(p: Float) {
        val q = p.coerceAtLeast(0f)
        val full = p.coerceIn(0f, 1f)

        front.translationX = (1f - p) * front.width
        val scale = style.startSize + (1f - style.startSize) * q
        front.scaleX = scale
        front.scaleY = scale
        frontOutline.radius = if (style.keepCorners) style.radiusPx else style.radiusPx * (1f - full)
        front.invalidateOutline()
        front.elevation = style.shadowPx * (1f - full)

        back?.let {
            val s = 1f - (1f - style.backSize) * full
            it.scaleX = s
            it.scaleY = s
            it.translationX = -style.backShift * it.width * full
            backOutline.radius = style.radiusPx * full
            it.invalidateOutline()
            if (style.blurOn) {
                WindowAnim.setBlur(it, style.backBlurPx * full)
            }
        }
    }

    private fun complete() {
        if (done) {
            return
        }

        done = true
        front.translationX = 0f
        front.scaleX = 1f
        front.scaleY = 1f
        front.elevation = oldFrontElevation
        if (opening && style.keepCorners) {
            frontOutline.radius = style.radiusPx
            front.invalidateOutline()
        } else {
            front.outlineProvider = oldFrontProvider
            front.clipToOutline = oldFrontClip
        }
        if (!frontHadBackground) {
            front.background = null
        }

        back?.let {
            it.scaleX = 1f
            it.scaleY = 1f
            it.translationX = 0f
            it.outlineProvider = oldBackProvider
            it.clipToOutline = oldBackClip
            if (style.blurOn) {
                WindowAnim.setBlur(it, 0f)
            }
        }

        restoreBackdrop?.invoke()
        onEnd()
    }
}

/** Pop-up look for a dialog: it grows in, the screen below blurs and the dim fades in. */
fun Dialog.applyPopupAnimation(activity: Activity) {
    val s = WindowAnimStyle.from(activity)
    val win = window ?: return
    if (!s.enabled) {
        return
    }

    win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    win.setDimAmount(0f)
    val decor = win.decorView
    val content = activity.findViewById<View>(android.R.id.content)
    val interpolator = WindowAnim.interpolator(s.openCurve)
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = s.popupMs
    animator.interpolator = LinearInterpolator()
    animator.addUpdateListener {
        val p = interpolator.getInterpolation(it.animatedValue as Float)
        val q = p.coerceIn(0f, 1f)
        val scale = s.popupSize + (1f - s.popupSize) * p.coerceAtLeast(0f)
        decor.scaleX = scale
        decor.scaleY = scale
        decor.alpha = q
        win.setDimAmount(s.popupDim * q)
        if (s.blurOn && content != null) {
            WindowAnim.setBlur(content, s.popupBlurPx * q)
        }
    }
    decor.scaleX = s.popupSize
    decor.scaleY = s.popupSize
    decor.alpha = 0f
    animator.start()
    decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}

        override fun onViewDetachedFromWindow(v: View) {
            animator.cancel()
            if (s.blurOn && content != null) {
                WindowAnim.setBlur(content, 0f)
            }
        }
    })
}
