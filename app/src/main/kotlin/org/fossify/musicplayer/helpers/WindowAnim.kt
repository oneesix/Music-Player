package org.fossify.musicplayer.helpers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings of the window animation (Settings - Appearance - Window animation). Stored as "wanim_<key>". */
object WindowAnim {
    const val KEY_ENABLED = "enabled"
    const val KEY_MORE = "more"
    const val KEY_PAGE_STIFFNESS = "page_stiffness"
    const val KEY_PAGE_DAMPING = "page_damping"
    const val KEY_START_SIZE = "start_size"
    const val KEY_RADIUS = "radius"
    const val KEY_RADIUS_POWER = "radius_power"
    const val KEY_SHADOW_PX = "shadow_px"
    const val KEY_PAGE_WAIT = "page_wait_ms"
    const val KEY_BACK_SHIFT = "back_shift"
    const val KEY_BACK_BLUR = "back_blur"
    const val KEY_BACKDROP = "backdrop"
    const val KEY_POPUP_MS = "popup_ms"
    const val KEY_POPUP_CLOSE_MS = "popup_close_ms"
    const val KEY_POPUP_BLUR = "popup_blur"
    const val KEY_POPUP_DIM = "popup_dim"
    const val KEY_POPUP_SIZE = "popup_size"
    const val KEY_ENTRANCE_STAGGER = "entrance_stagger"
    const val KEY_ENTRANCE_RISE = "entrance_rise"
    const val KEY_ENTRANCE_STIFFNESS = "entrance_stiffness"
    const val KEY_ENTRANCE_DAMPING = "entrance_damping"
    const val KEY_PRESS_SCALE = "press_scale"
    const val KEY_PRESS_STIFFNESS = "press_stiffness"
    const val KEY_PRESS_DAMPING = "press_damping"
    const val KEY_PLAYER_STIFFNESS = "player_stiffness"
    const val KEY_PLAYER_DAMPING = "player_damping"
    const val KEY_BACK_SIZE = "back_size"
    const val KEY_KEEP_CORNERS = "keep_corners"

    /** Version of the saved settings. Older values (from the tween based animation) are cleared once. */
    private const val KEY_SCHEMA = "schema"
    private const val SCHEMA = 2

    /** The spring of a page never gets closer than this to its end before it is snapped there (same as SPICaMusic). */
    const val SPRING_THRESHOLD = 0.0005f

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

    /** Every number is a whole number on its slider. Damping and sizes are in percent (100% = 1.0). */
    val settings = listOf(
        GlassSetting(KEY_ENABLED, R.string.wa_enabled, 0, 1, 1, "", R.string.wa_group_general, GlassSetting.SWITCH),
        GlassSetting(KEY_PAGE_STIFFNESS, R.string.wa_page_stiffness, 50, 1500, 300, "", R.string.wa_group_page),
        GlassSetting(KEY_PAGE_DAMPING, R.string.wa_page_damping, 20, 150, 100, "%", R.string.wa_group_page),
        GlassSetting(KEY_START_SIZE, R.string.wa_start_size, 30, 100, 50, "%", R.string.wa_group_page),
        GlassSetting(KEY_RADIUS, R.string.wa_radius, 0, 48, 28, "dp", R.string.wa_group_page),
        GlassSetting(KEY_RADIUS_POWER, R.string.wa_radius_power, 1, 16, 8, "", R.string.wa_group_page),
        GlassSetting(KEY_SHADOW_PX, R.string.wa_shadow_px, 0, 60, 20, "px", R.string.wa_group_page),
        GlassSetting(KEY_BACK_SHIFT, R.string.wa_back_shift, 0, 20, 6, "%", R.string.wa_group_back),
        GlassSetting(KEY_BACK_BLUR, R.string.wa_back_blur, 0, 48, 24, "dp", R.string.wa_group_back),
        GlassSetting(KEY_POPUP_MS, R.string.wa_popup_ms, 100, 1500, 375, "ms", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_CLOSE_MS, R.string.wa_popup_close_ms, 50, 1500, 200, "ms", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_SIZE, R.string.wa_popup_size, 70, 100, 92, "%", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_DIM, R.string.wa_popup_dim, 0, 100, 50, "%", R.string.wa_group_popup),
        GlassSetting(KEY_POPUP_BLUR, R.string.wa_popup_blur, 0, 48, 24, "dp", R.string.wa_group_popup),
        GlassSetting(KEY_ENTRANCE_STAGGER, R.string.wa_entrance_stagger, 0, 200, 55, "ms", R.string.wa_group_entrance),
        GlassSetting(KEY_ENTRANCE_RISE, R.string.wa_entrance_rise, 0, 80, 28, "dp", R.string.wa_group_entrance),
        GlassSetting(KEY_ENTRANCE_STIFFNESS, R.string.wa_spring_stiffness, 50, 1500, 380, "", R.string.wa_group_entrance),
        GlassSetting(KEY_ENTRANCE_DAMPING, R.string.wa_spring_damping, 20, 150, 75, "%", R.string.wa_group_entrance),
        GlassSetting(KEY_PRESS_SCALE, R.string.wa_press_scale, 80, 100, 95, "%", R.string.wa_group_press),
        GlassSetting(KEY_PRESS_STIFFNESS, R.string.wa_spring_stiffness, 100, 3000, 1100, "", R.string.wa_group_press),
        GlassSetting(KEY_PRESS_DAMPING, R.string.wa_spring_damping, 20, 150, 50, "%", R.string.wa_group_press),
        GlassSetting(KEY_PLAYER_STIFFNESS, R.string.wa_spring_stiffness, 50, 1500, 400, "", R.string.wa_group_player),
        GlassSetting(KEY_PLAYER_DAMPING, R.string.wa_spring_damping, 20, 150, 100, "%", R.string.wa_group_player),
        GlassSetting(KEY_MORE, R.string.wa_more, 0, 1, 0, "", R.string.wa_group_more, GlassSetting.SWITCH),
        GlassSetting(KEY_PAGE_WAIT, R.string.wa_page_wait, 0, 500, 0, "ms", R.string.wa_group_more),
        GlassSetting(KEY_BACK_SIZE, R.string.wa_back_size_more, 30, 100, 100, "%", R.string.wa_group_more),
        GlassSetting(KEY_KEEP_CORNERS, R.string.wa_keep_corners, 0, 1, 0, "", R.string.wa_group_more, GlassSetting.SWITCH),
    )

    /**
     * Clears the values of the old, tween based window animation once, so every default is the SPICaMusic one.
     * What is kept: on/off, the backdrop color and the pop-up curves.
     */
    fun migrate(config: Config) {
        if (config.getWindowAnimValue(KEY_SCHEMA, 0) >= SCHEMA) {
            return
        }

        val keys = listOf(KEY_ENABLED, KEY_BACKDROP, curveKey(OPEN), curveKey(CLOSE)) +
            customSettings(OPEN).map { it.key } + customSettings(CLOSE).map { it.key }
        val kept = keys.mapNotNull { key ->
            val value = config.getWindowAnimValue(key, Int.MIN_VALUE)
            if (value == Int.MIN_VALUE) null else key to value
        }
        config.resetWindowAnimValues()
        kept.forEach { config.setWindowAnimValue(it.first, it.second) }
        config.setWindowAnimValue(KEY_SCHEMA, SCHEMA)
    }

    fun setting(key: String) = settings.first { it.key == key }

    /** The color that shows around the window behind another window, when it shrinks. */
    fun backdropColor(context: Context, style: WindowAnimStyle): Int {
        val bg = context.getProperBackgroundColor()
        return when (style.backdrop) {
            BACKDROP_THEME -> bg
            BACKDROP_BLACK -> Color.BLACK
            else -> ColorUtils.blendARGB(bg, Color.BLACK, 0.35f)
        }
    }

    fun curveKey(prefix: String) = "${prefix}_curve"

    /** The pop-up curves. The defaults are the ones SPICaMusic uses for its dialogs: emphasized to open, strong to close. */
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

    /** What the main screen shows right now, for the debug log. */
    var screenLabel = "library"

    private var running = 0
    private val pending = ArrayList<() -> Unit>()

    fun transitionStarted() {
        running++
    }

    fun transitionEnded() {
        running = (running - 1).coerceAtLeast(0)
        if (running == 0 && pending.isNotEmpty()) {
            val list = ArrayList(pending)
            pending.clear()
            list.forEach { it() }
        }
    }

    /** Runs [block] now, or when the running window animation ends, so loading a list does not compete with the slide. */
    fun afterTransition(block: () -> Unit) {
        if (running == 0) {
            block()
        } else {
            pending.add(block)
        }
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
    val pageStiffness: Float,
    val pageDamping: Float,
    val startSize: Float,
    val radiusPx: Float,
    val radiusPower: Float,
    val shadowPx: Float,
    val pageWaitMs: Long,
    val backShift: Float,
    val backBlurPx: Float,
    val backdrop: Int,
    val popupMs: Long,
    val popupCloseMs: Long,
    val popupBlurPx: Float,
    val popupDim: Float,
    val popupSize: Float,
    val openCurve: FloatArray,
    val closeCurve: FloatArray,
    val playerStiffness: Float,
    val playerDamping: Float,
    val backSize: Float,
    val keepCorners: Boolean,
) {
    /** How long the player slide takes: until its spring is closer to its end than the threshold. */
    val playerMs: Long get() = SpringCurve(playerStiffness, playerDamping).durationMs

    /** The corner radius of a sliding window at progress [p] (0 to 1). It stays round until the end, like SPICaMusic. */
    fun cornerPx(p: Float): Float {
        if (keepCorners) {
            return radiusPx
        }

        val pp = Math.pow(p.coerceIn(0f, 1f).toDouble(), radiusPower.toDouble()).toFloat()
        return radiusPx * (1f - pp)
    }

    companion object {
        fun from(context: Context): WindowAnimStyle {
            val config = context.config
            WindowAnim.migrate(config)
            val density = context.resources.displayMetrics.density
            fun int(key: String) = config.getWindowAnimValue(key, WindowAnim.setting(key).def)

            return WindowAnimStyle(
                enabled = int(WindowAnim.KEY_ENABLED) == 1,
                pageStiffness = int(WindowAnim.KEY_PAGE_STIFFNESS).toFloat(),
                pageDamping = int(WindowAnim.KEY_PAGE_DAMPING) / 100f,
                startSize = int(WindowAnim.KEY_START_SIZE) / 100f,
                radiusPx = int(WindowAnim.KEY_RADIUS) * density,
                radiusPower = int(WindowAnim.KEY_RADIUS_POWER).toFloat(),
                shadowPx = int(WindowAnim.KEY_SHADOW_PX).toFloat(),
                pageWaitMs = int(WindowAnim.KEY_PAGE_WAIT).toLong(),
                backShift = int(WindowAnim.KEY_BACK_SHIFT) / 100f,
                backBlurPx = int(WindowAnim.KEY_BACK_BLUR) * density,
                backdrop = config.getWindowAnimValue(WindowAnim.KEY_BACKDROP, WindowAnim.BACKDROP_THEME),
                popupMs = int(WindowAnim.KEY_POPUP_MS).toLong(),
                popupCloseMs = int(WindowAnim.KEY_POPUP_CLOSE_MS).toLong(),
                popupBlurPx = int(WindowAnim.KEY_POPUP_BLUR) * density,
                popupDim = int(WindowAnim.KEY_POPUP_DIM) / 100f,
                popupSize = int(WindowAnim.KEY_POPUP_SIZE) / 100f,
                openCurve = WindowAnim.curveOf(config, WindowAnim.OPEN),
                closeCurve = WindowAnim.curveOf(config, WindowAnim.CLOSE),
                playerStiffness = int(WindowAnim.KEY_PLAYER_STIFFNESS).toFloat(),
                playerDamping = int(WindowAnim.KEY_PLAYER_DAMPING) / 100f,
                backSize = int(WindowAnim.KEY_BACK_SIZE) / 100f,
                keepCorners = int(WindowAnim.KEY_KEEP_CORNERS) == 1,
            )
        }
    }
}

/**
 * A spring from 0 to 1 as a curve, for animations that are Views. It is the same physics as a Compose spring
 * (mass 1). [durationMs] is the time until it is closer to 1 than [threshold], so it ends like a Compose spring.
 */
class SpringCurve(stiffness: Float, damping: Float, threshold: Float = WindowAnim.SPRING_THRESHOLD) : android.animation.TimeInterpolator {
    private val w = Math.sqrt(stiffness.toDouble())
    private val z = damping.toDouble()
    val durationMs: Long

    init {
        var last = 0.0
        var t = 0.0
        while (t < 4.0) {
            if (Math.abs(1.0 - at(t)) > threshold) {
                last = t
            }
            t += 0.002
        }
        durationMs = (last * 1000.0).toLong().coerceAtLeast(60L) + 2L
    }

    /** The spring position after [t] seconds. */
    private fun at(t: Double): Double {
        if (Math.abs(z - 1.0) < 1e-4) {
            return 1.0 - (1.0 + w * t) * Math.exp(-w * t)
        }

        if (z < 1.0) {
            val wd = w * Math.sqrt(1.0 - z * z)
            return 1.0 - Math.exp(-z * w * t) * (Math.cos(wd * t) + z * w / wd * Math.sin(wd * t))
        }

        val s = Math.sqrt(z * z - 1.0)
        val l1 = -w * (z - s)
        val l2 = -w * (z + s)
        val a = l2 / (l1 - l2)
        val b = -l1 / (l1 - l2)
        return 1.0 + a * Math.exp(l1 * t) + b * Math.exp(l2 * t)
    }

    override fun getInterpolation(input: Float): Float {
        if (input >= 1f) {
            return 1f
        }
        return at(input * durationMs / 1000.0).toFloat()
    }
}

internal class RoundOutline : ViewOutlineProvider() {
    var radius = 0f

    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
}

/** The last window animation events, so they can be copied from the settings and sent for a check. */
object WindowAnimLog {
    private val lines = ArrayList<String>()
    private val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun add(text: String) {
        lines.add("${format.format(Date())}  $text")
        while (lines.size > 150) {
            lines.removeAt(0)
        }
    }

    @Synchronized
    fun clear() {
        lines.clear()
    }

    @Synchronized
    fun count() = lines.size

    @Synchronized
    fun dump(context: Context): String {
        val s = WindowAnimStyle.from(context)
        val out = StringBuilder()
        out.append("Window animation debug\n")
        out.append("Code version: stage 4 (SPICaMusic springs) + auto test\n")
        out.append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        out.append("Settings: enabled=${s.enabled}, backdrop=${s.backdrop}\n")
        out.append("Page: spring ${s.pageStiffness}/${s.pageDamping}, start ${s.startSize}, radius ${s.radiusPx}px power ${s.radiusPower}, shadow ${s.shadowPx}px, wait ${s.pageWaitMs}ms\n")
        out.append("Behind: shift ${s.backShift}, size ${s.backSize}, blur ${s.backBlurPx}px, corners kept ${s.keepCorners}\n")
        out.append("Pop-up: open ${s.popupMs}ms ${s.openCurve.joinToString(",")} | close ${s.popupCloseMs}ms ${s.closeCurve.joinToString(",")} | blur ${s.popupBlurPx}px, dim ${s.popupDim}, start ${s.popupSize}\n")
        out.append("Player: spring ${s.playerStiffness}/${s.playerDamping}\n\n")
        if (lines.isEmpty()) {
            out.append("(no events yet)")
        } else {
            lines.forEach { out.append(it).append('\n') }
        }
        return out.toString()
    }
}

/**
 * Opens or closes one window: [front] slides in from the right (or back out) and the window
 * below it, [back], shrinks, shifts left and blurs. Call [start] once. [onEnd] runs when it is over.
 * [label] only names the event in the debug log.
 */
class WindowTransition(
    private val context: Context,
    private val front: View,
    private val back: View?,
    private val opening: Boolean,
    private val style: WindowAnimStyle,
    private val backdrop: ((Int) -> (() -> Unit))?,
    private val label: String,
    /** The window is heavy to build (the player): the slide only starts once its first frame is on screen. */
    private val waitForFirstFrame: Boolean = false,
    private val onEnd: () -> Unit,
) {
    private val frontOutline = RoundOutline()
    private val backOutline = RoundOutline()
    private val frontHadBackground = front.background != null
    private val oldFrontProvider = front.outlineProvider
    private val oldFrontClip = front.clipToOutline
    private val oldFrontElevation = front.elevation
    private val oldFrontLayer = front.layerType
    private val oldBackProvider = back?.outlineProvider
    private val oldBackClip = back?.clipToOutline ?: false
    private val oldBackLayer = back?.layerType ?: View.LAYER_TYPE_NONE
    private val createdAt = SystemClock.uptimeMillis()
    private val spring = SpringCurve(style.playerStiffness, style.playerDamping)
    private val plannedMs = spring.durationMs
    private var animator: ValueAnimator? = null
    private var restoreBackdrop: (() -> Unit)? = null
    private var started = false
    private var done = false
    private var interrupted = false
    private var beganAt = 0L
    private var lastFrameAt = 0L
    private var frames = 0
    private var slowFrames = 0
    private var worstGap = 0L
    private var lastBlurStep = -1
    private var firstFrameWait = 0L

    fun start() {
        if (started || done) {
            return
        }

        started = true
        WindowAnim.transitionStarted()
        begin()

        // If the window never draws (for example the app is in the background), do not get stuck.
        Handler(Looper.getMainLooper()).postDelayed({ finishNow() }, plannedMs + 800L)
    }

    /** Jumps to the end state, for example when another window opens before this one is finished. */
    fun finishNow() {
        if (done) {
            return
        }

        val a = animator
        if (a != null) {
            interrupted = true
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

    private fun describe(view: View?): String {
        if (view == null) {
            return "none"
        }

        val visibility = when (view.visibility) {
            View.VISIBLE -> "visible"
            View.INVISIBLE -> "invisible"
            else -> "gone"
        }
        return "${view.javaClass.simpleName} ${view.width}x${view.height} $visibility alpha=${view.alpha}"
    }

    private fun frontWidth(): Float {
        val own = front.width
        if (own > 0) {
            return own.toFloat()
        }

        val parent = (front.parent as? View)?.width ?: 0
        return if (parent > 0) parent.toFloat() else context.resources.displayMetrics.widthPixels.toFloat()
    }

    private fun begin() {
        beganAt = SystemClock.uptimeMillis()
        if (!frontHadBackground) {
            front.setBackgroundColor(context.getProperBackgroundColor())
        }

        front.outlineProvider = frontOutline
        front.clipToOutline = true
        // The moving windows are drawn once as a flat image, so the slide stays smooth.
        front.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        back?.let {
            it.outlineProvider = backOutline
            it.clipToOutline = true
            it.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        restoreBackdrop = backdrop?.invoke(backdropColor())
        update(if (opening) 0f else 1f)

        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = plannedMs
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            val now = SystemClock.uptimeMillis()
            if (lastFrameAt != 0L) {
                val gap = now - lastFrameAt
                if (gap > worstGap) {
                    worstGap = gap
                }
                if (gap > 24L) {
                    slowFrames++
                }
            }
            lastFrameAt = now
            frames++

            val c = spring.getInterpolation(it.animatedValue as Float)
            update(if (opening) c else 1f - c)
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                complete()
            }
        })
        animator = a
        WindowAnimLog.add(
            "START $label | planned ${plannedMs}ms | waited ${beganAt - createdAt}ms | " +
                "front ${describe(front)} | back ${describe(back)}"
        )
        if (waitForFirstFrame) {
            // Building the window takes a long time, so the slide would skip its first part. Wait until it is drawn.
            front.doOnPreDraw {
                front.post {
                    if (!done) {
                        firstFrameWait = SystemClock.uptimeMillis() - beganAt
                        beganAt = SystemClock.uptimeMillis()
                        a.start()
                    }
                }
            }
        } else {
            a.start()
        }
    }

    /** p is 0 when the front window is away on the right and 1 when it is fully open. */
    private fun update(p: Float) {
        AnimProbe.add(if (opening) "PLAYER open" else "PLAYER close", p)
        val q = p.coerceAtLeast(0f)
        val full = p.coerceIn(0f, 1f)

        front.translationX = (1f - p) * frontWidth()
        val scale = style.startSize + (1f - style.startSize) * q
        front.scaleX = scale
        front.scaleY = scale
        frontOutline.radius = style.cornerPx(full)
        front.invalidateOutline()
        front.elevation = style.shadowPx * (1f - full)

        back?.let {
            val s = 1f - (1f - style.backSize) * full
            it.scaleX = s
            it.scaleY = s
            it.translationX = -style.backShift * it.width * full
            backOutline.radius = if (style.backSize < 1f) style.radiusPx * full else 0f
            it.invalidateOutline()
            if (style.backBlurPx > 0f) {
                // Like SPICaMusic: the blur follows the slide on every frame.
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
        front.setLayerType(oldFrontLayer, null)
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
            it.setLayerType(oldBackLayer, null)
            if (style.backBlurPx > 0f) {
                WindowAnim.setBlur(it, 0f)
            }
        }

        restoreBackdrop?.invoke()
        if (beganAt == 0L) {
            WindowAnimLog.add("END $label | never started")
        } else {
            WindowAnimLog.add(
                "END $label | took ${SystemClock.uptimeMillis() - beganAt}ms of ${plannedMs}ms | frames $frames | " +
                    "worst gap ${worstGap}ms | slow frames $slowFrames | first frame wait ${firstFrameWait}ms | interrupted=$interrupted"
            )
        }
        onEnd()
        if (started) {
            WindowAnim.transitionEnded()
        }
    }
}

/** Runs [block] on the main thread, once the running window animation (if any) is over. */
fun Activity.runAfterTransition(block: () -> Unit) {
    runOnUiThread { WindowAnim.afterTransition(block) }
}

/**
 * Pop-up look for a dialog: it grows in, the screen below blurs and gets dim. The dim is a view of
 * the screen below (not the window dim, which would have to be changed on every frame), and when the
 * dialog is gone the dim and the blur fade out smoothly.
 */
fun Dialog.applyPopupAnimation(activity: Activity) {
    val s = WindowAnimStyle.from(activity)
    val win = window ?: return
    if (!s.enabled) {
        return
    }

    WindowAnimLog.add("POPUP over ${WindowAnim.screenLabel} | ${s.popupMs}ms | blur ${s.popupBlurPx}px")
    val decor = win.decorView
    val content = activity.findViewById<ViewGroup>(android.R.id.content)
    win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    win.setDimAmount(0f)

    val scrim = View(activity)
    scrim.setBackgroundColor(Color.BLACK)
    scrim.alpha = 0f
    content?.addView(scrim, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

    var shown = 0f
    fun showBackground(q: Float) {
        shown = q
        scrim.alpha = s.popupDim * q
        if (content != null && s.popupBlurPx > 0f) {
            // Like SPICaMusic: the blur follows the animation on every frame.
            WindowAnim.setBlur(content, s.popupBlurPx * q)
        }
    }

    val interpolator = WindowAnim.interpolator(s.openCurve)
    decor.scaleX = s.popupSize
    decor.scaleY = s.popupSize
    decor.alpha = 0f
    decor.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    val open = ValueAnimator.ofFloat(0f, 1f)
    open.duration = s.popupMs
    open.interpolator = LinearInterpolator()
    open.addUpdateListener {
        val p = interpolator.getInterpolation(it.animatedValue as Float)
        AnimProbe.add("POPUP open", p)
        val q = p.coerceIn(0f, 1f)
        val scale = s.popupSize + (1f - s.popupSize) * p.coerceAtLeast(0f)
        decor.scaleX = scale
        decor.scaleY = scale
        decor.alpha = q
        showBackground(q)
    }
    open.addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            decor.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    })
    open.start()

    decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}

        override fun onViewDetachedFromWindow(v: View) {
            open.cancel()
            val close = ValueAnimator.ofFloat(shown, 0f)
            close.duration = s.popupCloseMs
            close.interpolator = WindowAnim.interpolator(s.closeCurve)
            close.addUpdateListener {
                AnimProbe.add("POPUP close", it.animatedValue as Float)
                showBackground(it.animatedValue as Float)
            }
            close.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    content?.removeView(scrim)
                    if (content != null) {
                        WindowAnim.setBlur(content, 0f)
                    }
                }
            })
            close.start()
        }
    })
}

/** A picture of the screen the player is opened from. The player draws it behind itself, so everything moves in one window. */
object PlayerSnapshot {
    var bitmap: Bitmap? = null
    var takenAt = 0L
    var busy = false

    fun take(): Bitmap? {
        val b = bitmap
        bitmap = null
        return if (b != null && SystemClock.elapsedRealtime() - takenAt < 4000L) b else null
    }
}

/** Opens the player. Before that the current screen is copied, so the player can slide in over it and shrink it. */
fun Activity.startPlayer(intent: Intent) {
    val style = WindowAnimStyle.from(this)
    val view = window.decorView
    if (!style.enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || PlayerSnapshot.busy ||
        view.width <= 0 || view.height <= 0 || !view.isAttachedToWindow
    ) {
        startActivity(intent)
        return
    }

    PlayerSnapshot.busy = true
    val startedAt = SystemClock.uptimeMillis()
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
        PixelCopy.request(window, bitmap, { result ->
            PlayerSnapshot.busy = false
            if (result == PixelCopy.SUCCESS) {
                PlayerSnapshot.bitmap = bitmap
                PlayerSnapshot.takenAt = SystemClock.elapsedRealtime()
            }
            WindowAnimLog.add(
                "SNAPSHOT of ${WindowAnim.screenLabel} | ${view.width}x${view.height} | " +
                    "result=${if (result == PixelCopy.SUCCESS) "ok" else result} | ${SystemClock.uptimeMillis() - startedAt}ms"
            )
            startActivity(intent)
        }, Handler(Looper.getMainLooper()))
    } catch (e: IllegalArgumentException) {
        PlayerSnapshot.busy = false
        WindowAnimLog.add("SNAPSHOT failed: ${e.message}")
        startActivity(intent)
    }
}
