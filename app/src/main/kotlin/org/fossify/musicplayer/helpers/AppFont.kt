package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import org.fossify.commons.extensions.applyFontToTextView
import org.fossify.musicplayer.R

/**
 * Puts the app font (Customize appearance - App font) on this text. [bold] null keeps the bold or
 * italic style the text has now.
 */
fun TextView.applyAppFont(bold: Boolean? = null) {
    val style = when (bold) {
        null -> typeface?.style ?: Typeface.NORMAL
        true -> Typeface.BOLD
        false -> Typeface.NORMAL
    }
    context.applyFontToTextView(this)
    setTypeface(typeface, style)
}

/** The app font as a Typeface, taken from a TextView the commons font code has styled. */
fun Context.appTypeface(): Typeface {
    val view = TextView(this)
    applyFontToTextView(view)
    return view.typeface ?: Typeface.DEFAULT
}

@Composable
fun rememberAppFontFamily(): FontFamily {
    val context = LocalContext.current
    return remember(context) { FontFamily(context.appTypeface()) }
}

/** Gives every text in the tree the app font once per [epoch]. */
fun applyAppFontToTree(root: View, epoch: Int) {
    if (root is TextView && root.getTag(R.id.app_font_epoch) != epoch) {
        root.applyAppFont()
        root.setTag(R.id.app_font_epoch, epoch)
    }
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            applyAppFontToTree(root.getChildAt(i), epoch)
        }
    }
}
