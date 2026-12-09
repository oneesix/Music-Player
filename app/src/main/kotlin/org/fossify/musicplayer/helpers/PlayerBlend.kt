package org.fossify.musicplayer.helpers

import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.view.View
import java.util.WeakHashMap

/**
 * Blends a view with whatever is drawn behind it (the album art, the ColorfulX background), so the
 * player text and icons take on the colors of the artwork.
 *
 * Additive adds the view's colors to the background with [alpha] as strength. Dodge brightens the
 * background by the view's colors, which are first darkened to [level] (100..238, 170 is about 3x).
 * The view is drawn in a hardware layer and the layer is composed with a blend mode.
 */
object PlayerBlend {
    private val applied = WeakHashMap<View, Boolean>()

    fun apply(view: View, enabled: Boolean, dodge: Boolean, alpha: Float, level: Int) {
        if (!enabled) {
            if (applied.remove(view) != null) {
                view.setLayerType(View.LAYER_TYPE_NONE, null)
            }
            return
        }
        val paint = Paint()
        if (dodge) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                paint.blendMode = BlendMode.COLOR_DODGE
            } else {
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            }
            val l = level.coerceIn(0, 255)
            paint.colorFilter = LightingColorFilter(Color.rgb(l, l, l), 0)
        } else {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            paint.alpha = Math.round(alpha.coerceIn(0f, 1f) * 255f)
        }
        applied[view] = true
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }
}
