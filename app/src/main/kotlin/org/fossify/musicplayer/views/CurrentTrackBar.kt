package org.fossify.musicplayer.views

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.drawable.Drawable
import android.provider.MediaStore
import android.util.AttributeSet
import android.util.TypedValue
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.media3.common.MediaItem
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.extensions.*
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ViewCurrentTrackBarBinding
import org.fossify.musicplayer.extensions.*
import androidx.core.graphics.drawable.toDrawable
import org.fossify.musicplayer.helpers.BarIcons
import org.fossify.musicplayer.helpers.BarStyle
import kotlin.math.max

class CurrentTrackBar(context: Context, attributeSet: AttributeSet) : RelativeLayout(context, attributeSet) {
    private val binding by viewBinding(ViewCurrentTrackBarBinding::bind)

    private var barStyle: BarStyle? = null
    private var styledBackground: Drawable? = null

    /** True while liquid glass draws the background behind this bar. */
    var transparentBackground = false
    private var customPlay: Drawable? = null
    private var customPause: Drawable? = null
    private var lastIsPlaying = false
    private var hasTrack = false

    fun initialize(togglePlayback: () -> Unit) {
        binding.currentTrackPlayPause.setOnClickListener {
            togglePlayback()
        }

        binding.currentTrackPlayPauseImg.setOnClickListener {
            togglePlayback()
        }
    }

    fun setNextClickListener(listener: () -> Unit) {
        binding.currentTrackNext.setOnClickListener {
            listener()
        }
    }

    /**
     * Switches this bar to the rounded "floating" look with the next button.
     * Only used on the main screen and in the bottom bar settings preview.
     */
    fun applyStyle(style: BarStyle) {
        barStyle = style
        styledBackground = style.backgroundDrawable(context)
        background = styledBackground
        style.applyShadow(this)
        if (transparentBackground) {
            background = null
            elevation = 0f
        }

        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.height = style.miniHeight
            it.topMargin = style.gap
            layoutParams = it
        }

        binding.currentTrackDivider.beGone()
        binding.currentTrackNext.beVisible()
        binding.currentTrackArtist.beVisible()
        binding.currentTrackLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.titleSizeSp)
        binding.currentTrackLabel.setTypeface(binding.currentTrackLabel.typeface, Typeface.BOLD)
        binding.currentTrackLabel.setPadding(0, 0, 0, 0)
        binding.currentTrackArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.artistSizeSp)
        updateStyledIcons()
        updateTrackState(lastIsPlaying)
        post { relayoutStyled() }
    }

    fun showPreview(title: String, artist: String) {
        beVisible()
        alpha = 1f
        binding.currentTrackLabel.text = title
        binding.currentTrackArtist.text = artist
        updateTextColors()
        post { relayoutStyled() }
        val placeholder = resources.getColoredDrawableWithColor(R.drawable.ic_headset, context.getProperTextColor())
        val radius = barStyle?.albumRadius ?: 0
        Glide.with(this)
            .load(placeholder)
            .apply(RequestOptions().transform(CenterCrop(), RoundedCorners(radius)))
            .into(binding.currentTrackImage)
        updateTrackState(false)
    }

    fun updateColors() {
        val style = barStyle
        if (style != null) {
            styledBackground = style.backgroundDrawable(context)
            background = if (transparentBackground) null else styledBackground
            updateStyledIcons()
        } else {
            background = context.getProperBackgroundColor().toDrawable()
        }

        updateTextColors()
    }

    private fun updateTextColors() {
        val textColor = context.getProperTextColor()
        binding.currentTrackLabel.setTextColor(textColor)
        val cfg = context.config
        binding.currentTrackArtist.setTextColor(
            if (cfg.useSecondTextColor) cfg.secondTextColor else textColor.adjustAlpha(0.7f)
        )
    }

    fun updateCurrentTrack(mediaItem: MediaItem?) {
        val track = mediaItem?.toTrack()
        // Always keep the bar visible; cancel any running fade so it can't flicker.
        animate().cancel()
        beVisible()
        alpha = 1f

        if (track == null) {
            // Keep showing the last song; only show the placeholder if there never was one.
            if (!hasTrack) {
                showNoSong()
            }
            return
        }
        hasTrack = true

        val artist = if (track.artist.trim().isNotEmpty() && track.artist != MediaStore.UNKNOWN_STRING) {
            " • ${track.artist}"
        } else {
            ""
        }

        if (barStyle != null) {
            binding.currentTrackLabel.text = track.title
            binding.currentTrackArtist.text = artist.removePrefix(" • ")
            post { relayoutStyled() }
        } else {
            @SuppressLint("SetTextI18n")
            binding.currentTrackLabel.text = "${track.title}$artist"
        }
        val cornerRadius = barStyle?.albumRadius
            ?: resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_small).toInt()
        val currentTrackPlaceholder = resources.getColoredDrawableWithColor(R.drawable.ic_headset, context.getProperTextColor())
        val options = RequestOptions()
            .error(currentTrackPlaceholder)
            .transform(CenterCrop(), RoundedCorners(cornerRadius))

        context.getTrackCoverArt(track) { coverArt ->
            (context as? Activity)?.ensureActivityNotDestroyed {
                Glide.with(this)
                    .load(coverArt)
                    .apply(options)
                    .into(findViewById(R.id.current_track_image))
            }
        }
    }

    private fun showNoSong() {
        binding.currentTrackLabel.text = context.getString(R.string.bb_no_song_playing)
        binding.currentTrackArtist.text = ""
        updateTextColors()
        post { relayoutStyled() }
        val placeholder = resources.getColoredDrawableWithColor(R.drawable.ic_headset, context.getProperTextColor())
        val radius = barStyle?.albumRadius ?: 0
        Glide.with(this)
            .load(placeholder)
            .apply(RequestOptions().transform(CenterCrop(), RoundedCorners(radius)))
            .into(binding.currentTrackImage)
    }

    fun updateTrackState(isPlaying: Boolean) {
        lastIsPlaying = isPlaying
        val custom = if (barStyle != null) {
            if (isPlaying) customPause else customPlay
        } else {
            null
        }

        if (custom != null) {
            binding.currentTrackPlayPause.beGone()
            binding.currentTrackPlayPauseImg.beVisible()
            binding.currentTrackPlayPauseImg.setImageDrawable(custom)
        } else {
            binding.currentTrackPlayPauseImg.beGone()
            binding.currentTrackPlayPause.beVisible()
            binding.currentTrackPlayPause.updatePlayPauseIcon(isPlaying, context.getProperTextColor())
        }
    }

    private fun updateStyledIcons() {
        customPlay = BarIcons.load(context, BarIcons.PLAY)
        customPause = BarIcons.load(context, BarIcons.PAUSE)
        binding.currentTrackNext.setImageDrawable(
            BarIcons.icon(context, BarIcons.NEXT, context.getProperTextColor())
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (barStyle != null) {
            post { relayoutStyled() }
        }
    }

    private fun relayoutStyled() {
        val style = barStyle ?: return
        val barWidth = width
        if (barWidth <= 0) return

        val density = resources.displayMetrics.density
        val barHeight = style.miniHeight
        val pad = style.padding
        val art = max((24 * density).toInt(), barHeight - 2 * pad)
        val artLeft = (pad + (barWidth - 2 * pad - art) * style.albumPosition).toInt()

        val touchPad = (8 * density).toInt()
        val button = style.iconSize + 2 * touchPad
        val controlsWidth = button * 2
        val textGap = style.textPadding

        val controlsStart: Int
        val textStart: Int
        val textEnd: Int
        if (style.albumPosition <= 0.5f) {
            controlsStart = barWidth - pad - controlsWidth
            textStart = artLeft + art + textGap
            textEnd = controlsStart - textGap
        } else {
            controlsStart = pad
            textStart = controlsStart + controlsWidth + textGap
            textEnd = artLeft - textGap
        }

        place(binding.currentTrackImage, artLeft, pad, art, art)
        val textWidth = max(0, textEnd - textStart)
        val hasArtist = binding.currentTrackArtist.text.isNotEmpty()
        val titleHeight = (TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, style.titleSizeSp, resources.displayMetrics
        ) * 1.3f).toInt()
        val artistHeight = if (hasArtist) {
            (TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, style.artistSizeSp, resources.displayMetrics
            ) * 1.3f).toInt()
        } else {
            0
        }
        val textTop = max(0, (barHeight - titleHeight - artistHeight) / 2)
        place(binding.currentTrackLabel, textStart, textTop, textWidth, titleHeight)
        place(binding.currentTrackArtist, textStart, textTop + titleHeight, textWidth, artistHeight)
        binding.currentTrackArtist.visibility = if (hasArtist) View.VISIBLE else View.GONE

        val buttonTop = (barHeight - button) / 2
        listOf(binding.currentTrackPlayPause, binding.currentTrackPlayPauseImg).forEach {
            place(it, controlsStart, buttonTop, button, button)
            it.setPadding(touchPad, touchPad, touchPad, touchPad)
        }

        place(binding.currentTrackNext, controlsStart + button, buttonTop, button, button)
        binding.currentTrackNext.setPadding(touchPad, touchPad, touchPad, touchPad)
    }

    private fun place(view: View, start: Int, top: Int, width: Int, height: Int) {
        view.layoutParams = RelativeLayout.LayoutParams(width, height).apply {
            marginStart = start
            topMargin = top
            addRule(RelativeLayout.ALIGN_PARENT_START)
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        }
    }
}
