package org.fossify.musicplayer.activities

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityCxSongsBinding
import org.fossify.musicplayer.helpers.CxSongs

/** Lists the songs whose ColorfulX colors were changed by hand. */
class ColorfulXSongsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityCxSongsBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.cxSongsScrollview))
        setupMaterialScrollListener(binding.cxSongsScrollview, binding.cxSongsAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.cxSongsAppbar, NavigationIcon.Arrow)
        build()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun build() {
        val holder = binding.cxSongsHolder
        holder.removeAllViews()
        val songs = CxSongs.all(this)
        val textColor = getProperTextColor()

        if (songs.isEmpty()) {
            val empty = TextView(this).apply {
                setText(R.string.tc_songs_empty)
                setTextColor(textColor)
                setPadding(dp(16), dp(24), dp(16), dp(24))
            }
            holder.addView(empty)
            return
        }

        songs.forEach { (key, song) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(this).apply {
                text = song.title.ifEmpty { key }
                setTextColor(textColor)
            }
            val detail = TextView(this).apply {
                text = listOf(song.artist, song.summary()).filter { it.isNotEmpty() }.joinToString(" · ")
                setTextColor(textColor)
                alpha = 0.7f
                textSize = 13f
            }
            info.addView(title)
            info.addView(detail)
            val remove = Button(this).apply {
                setText(R.string.tc_remove)
                setOnClickListener {
                    CxSongs.remove(this@ColorfulXSongsActivity, key)
                    build()
                }
            }
            row.addView(info)
            row.addView(remove)
            holder.addView(row)
        }
    }
}
