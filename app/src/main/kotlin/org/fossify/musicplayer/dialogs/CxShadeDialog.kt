package org.fossify.musicplayer.dialogs

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.fossify.musicplayer.R
import org.fossify.musicplayer.helpers.ColorfulX

/**
 * Shows each given tone as a column with 9 shades. A tap on a shade picks it.
 * With a cover given, "Pick from cover" lets the user tap any spot on the album cover.
 * "Reset" goes back to the automatic color.
 */
class CxShadeDialog(
    private val activity: Activity,
    private val tones: List<Int>,
    private val cover: Bitmap?,
    private val onPick: (Int) -> Unit,
    private val onReset: () -> Unit
) {
    init {
        val dp = activity.resources.displayMetrics.density
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        }
        var dialog: AlertDialog? = null

        tones.take(5).forEach { tone ->
            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            for (i in 0 until 9) {
                val shade = ColorfulX.shade(tone, i)
                val swatch = View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 6 * dp
                        setColor(shade)
                    }
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (30 * dp).toInt()).apply {
                        setMargins((3 * dp).toInt(), (2 * dp).toInt(), (3 * dp).toInt(), (2 * dp).toInt())
                    }
                    setOnClickListener {
                        onPick(shade)
                        dialog?.dismiss()
                    }
                }
                column.addView(swatch)
            }
            row.addView(column)
        }

        val scroll = ScrollView(activity).apply { addView(row) }
        val builder = AlertDialog.Builder(activity)
            .setTitle(R.string.tc_pick_shade)
            .setView(scroll)
            .setNeutralButton(R.string.tc_reset) { _, _ -> onReset() }
            .setNegativeButton(android.R.string.cancel, null)
        if (cover != null) {
            builder.setPositiveButton(R.string.tc_from_cover) { _, _ -> CxCoverPickDialog(activity, cover, onPick, onReset) }
        }
        val created = builder.create()
        dialog = created
        created.show()
    }
}

/** The album cover is shown big. Tap or drag on it to pick the color under the finger. */
class CxCoverPickDialog(
    activity: Activity,
    private val bitmap: Bitmap,
    onPick: (Int) -> Unit,
    onReset: () -> Unit
) {
    init {
        val dp = activity.resources.displayMetrics.density
        var picked: Int? = null

        val previewBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF888888.toInt())
        }
        val preview = View(activity).apply {
            background = previewBackground
            layoutParams = LinearLayout.LayoutParams((36 * dp).toInt(), (36 * dp).toInt())
        }
        val hex = TextView(activity).apply {
            setPadding((12 * dp).toInt(), 0, 0, 0)
            setText(R.string.tc_cover_hint)
        }

        val image = ImageView(activity).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (320 * dp).toInt())
        }
        image.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
                val inverse = Matrix()
                if (image.imageMatrix.invert(inverse)) {
                    val p = floatArrayOf(e.x, e.y)
                    inverse.mapPoints(p)
                    val x = p[0].toInt()
                    val y = p[1].toInt()
                    if (x in 0 until bitmap.width && y in 0 until bitmap.height) {
                        val color = bitmap.getPixel(x, y) or 0xFF000000.toInt()
                        picked = color
                        previewBackground.setColor(color)
                        hex.text = String.format("#%06X", color and 0xFFFFFF)
                    }
                }
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            true
        }

        val bottom = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * dp).toInt(), 0, 0)
            addView(preview)
            addView(hex)
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), 0)
            addView(image)
            addView(bottom)
        }

        AlertDialog.Builder(activity)
            .setTitle(R.string.tc_from_cover)
            .setView(content)
            .setPositiveButton(R.string.tc_use_color) { _, _ -> picked?.let(onPick) }
            .setNeutralButton(R.string.tc_reset) { _, _ -> onReset() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
