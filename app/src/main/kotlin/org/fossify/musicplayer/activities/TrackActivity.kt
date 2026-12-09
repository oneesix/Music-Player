package org.fossify.musicplayer.activities

import org.fossify.musicplayer.automix.AutomixLive
import org.fossify.musicplayer.helpers.AutomixPlayerUi
import org.fossify.musicplayer.helpers.ColorfulX
import org.fossify.musicplayer.helpers.CxResolved
import org.fossify.musicplayer.helpers.CxSettings
import org.fossify.musicplayer.helpers.CxSongs
import org.fossify.musicplayer.helpers.CxTheme
import org.fossify.musicplayer.helpers.PlayerBlend
import org.fossify.musicplayer.helpers.applySecondText
import org.fossify.musicplayer.views.ColorfulXDrawable
import org.fossify.musicplayer.views.ColorfulXView
import androidx.core.graphics.drawable.toBitmap
import android.graphics.Bitmap
import org.fossify.musicplayer.helpers.applyAppFont
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.database.ContentObserver
import android.media.AudioManager
import android.provider.Settings
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.app.Activity
import androidx.lifecycle.Lifecycle
import org.fossify.musicplayer.helpers.WindowAnim
import org.fossify.musicplayer.helpers.PlayerSnapshot
import org.fossify.musicplayer.helpers.AnimTest
import org.fossify.musicplayer.helpers.WindowAnimLog
import org.fossify.musicplayer.helpers.WindowAnimStyle
import org.fossify.musicplayer.helpers.WindowTransition
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import org.fossify.musicplayer.helpers.PlayerValues
import org.fossify.musicplayer.helpers.PlayerIcons
import android.widget.Space
import android.graphics.drawable.RippleDrawable
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.helpers.AikuStyle
import org.fossify.musicplayer.helpers.AikuVocab
import org.fossify.musicplayer.helpers.PlayerStyle
import org.fossify.musicplayer.views.RoundedBarDrawable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.SeekBar
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.scale
import androidx.core.os.postDelayed
import androidx.core.view.GestureDetectorCompat
import androidx.media3.common.MediaItem
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.copyToClipboard
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.realScreenSize
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.value
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.MEDIUM_ALPHA
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityTrackBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getCoverArtHeight
import org.fossify.musicplayer.extensions.getPlaybackSetting
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.getTrackFromUri
import org.fossify.musicplayer.extensions.isReallyPlaying
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.maybeRestartOnPrevious
import org.fossify.musicplayer.extensions.nextMediaItem
import org.fossify.musicplayer.extensions.sendCommand
import org.fossify.musicplayer.extensions.setRepeatMode
import org.fossify.musicplayer.extensions.shuffledMediaItemsIndices
import org.fossify.musicplayer.extensions.toMediaItem
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.extensions.updatePlayPauseIcon
import org.fossify.musicplayer.fragments.PlaybackSpeedFragment
import org.fossify.musicplayer.helpers.PlaybackSetting
import org.fossify.musicplayer.helpers.SEEK_INTERVAL_S
import org.fossify.musicplayer.interfaces.PlaybackSpeedListener
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.playback.CustomCommands
import org.fossify.musicplayer.playback.PlaybackService
import java.text.DecimalFormat
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

class TrackActivity : SimpleControllerActivity(), PlaybackSpeedListener {
    companion object {
        private const val SWIPE_DOWN_THRESHOLD = 100
        private const val SEEK_COALESCE_INTERVAL_MS = 150L
        private const val UPDATE_INTERVAL_MS = 150L
        private const val SEEK_SETTLE_TOLERANCE_S = 2
        private const val SEEK_SETTLE_TIMEOUT_MS = 3000L
    }

    private var isThirdPartyIntent = false
    private lateinit var nextTrackPlaceholder: Drawable

    private val handler = Handler(Looper.getMainLooper())
    private var speedShown = true

    private val automixUi by lazy {
        AutomixPlayerUi(
            context = this,
            overlay = binding.activityTrackMixOverlay,
            label = binding.activityTrackMixLabel,
            speedViews = listOf(binding.activityTrackSpeed, binding.activityTrackSpeedIcon, binding.activityTrackSpeedClickArea),
            speedShown = { speedShown },
            baseImage = binding.activityTrackImage,
            blendImage = binding.activityTrackImageBlend,
            progressBar = binding.activityTrackProgressbar,
            currentMediaId = { currentMediaIdForAutomix },
            loadNextCover = ::loadBlendCover,
            onNextCoverReady = ::startColorBlend,
            onColorBlendCancelled = ::applyColorfulXPalette,
        )
    }

    @Volatile
    private var currentMediaIdForAutomix: String? = null

    private var blendNextTrack: Track? = null

    private val seekHandler = Handler(Looper.getMainLooper())
    private val seekWindowEndRunnable = Runnable {
        seekWindowActive = false
        flushSeek()
    }
    private var seekWindowActive = false
    private var seekCount = 0

    @Volatile
    private var coverRequestId = 0

    @Volatile
    private var nextCoverRequestId = 0

    private val binding by viewBinding(ActivityTrackBinding::inflate)

    private var windowTransition: WindowTransition? = null
    private var backView: ImageView? = null
    private var animatedOpen = false
    private var closeAnimationDone = false
    private var closeAnimationStarted = false

    private var isVolumeTouching = false

    // Seek bar: held where the finger was dropped until the player catches up,
    // so a progress tick can't snap it back mid-drag or right after release
    // (the logic BitChord's PlayerScrub uses).
    private var isSeekTouching = false
    private var pendingSeekSec = -1
    private val settleHandler = Handler(Looper.getMainLooper())
    private val releasePendingSeek = Runnable { pendingSeekSec = -1 }

    // Hardware keys and the system panel change the volume behind our back.
    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = syncVolume()
    }
    private var volumeObserverRegistered = false
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private var cxView: ColorfulXView? = null
    private var cxText: Int? = null
    private var cxPrimary: Int? = null
    private var cxSecond: Int? = null
    private var cxCover: Bitmap? = null
    private var cxTrack: Track? = null

    // Fade of the player colors (title, artist, progress, icons) while the ColorfulX background fades.
    private var cxFade: android.animation.ValueAnimator? = null
    private var cxFadeTarget: IntArray? = null
    private var cxFadeNow: IntArray? = null

    // Buttons, icons, times and progress use the "primary" theme color. The title uses the text color.
    private fun playerText(): Int = cxPrimary ?: getProperTextColor()

    private fun playerPrimary(): Int = cxPrimary ?: getProperPrimaryColor()

    /** Adds or removes the ColorfulX background behind the player, depending on the setting. */
    private fun refreshColorfulX() {
        if (!config.playerThemeOn) {
            stopColorFade()
            cxView?.stop()
            if (binding.root.background is ColorfulXDrawable) {
                binding.root.background = null
            }
            cxView = null
            if (cxText != null || cxPrimary != null || cxSecond != null) {
                cxText = null
                cxPrimary = null
                cxSecond = null
                applyPlayerColors()
            }
            return
        }

        val view = installColorfulX()
        view.configure(CxSettings.from(config))
        applyColorfulXPalette()
        view.start()
    }

    /**
     * The background is drawn as the background of the player window itself, so it slides, scales and
     * is clipped together with the player. It has to exist before the open animation is created.
     */
    private fun installColorfulX(): ColorfulXView {
        cxView?.let { return it }
        val view = ColorfulXView(this)
        binding.root.background = ColorfulXDrawable(view, getProperBackgroundColor())
        cxView = view
        return view
    }

    private fun applyColorfulXPalette() {
        val view = cxView ?: return
        val resolved = resolveTheme(cxCover, cxTrack)
        view.setPalette(resolved.palette, blendColorSeconds())
        view.setMeshCover(cxCover)
        val shown = currentPlayerColors()
        cxText = resolved.theme.text
        cxPrimary = resolved.theme.primary
        cxSecond = resolved.theme.second
        applyPlayerColors()
        fadePlayerColors(shown, resolved.theme, view.lastChangeSeconds)
    }

    /** Palette and theme colors of a cover: from the Mesh settings when Mesh is on, otherwise from ColorfulX. */
    private fun resolveTheme(cover: Bitmap?, track: Track?): CxResolved {
        if (config.meshEnabled) {
            return ColorfulX.resolveMesh(this, cover)
        }
        val song = track?.let { CxSongs.get(this, CxSongs.key(it)) }
        val extracted = cover?.let { ColorfulX.extractPalette(it, config.cxColorCount) }
        return ColorfulX.resolve(this, extracted, song)
    }

    private fun currentPlayerColors(): IntArray? {
        val text = cxText
        val primary = cxPrimary
        val second = cxSecond
        return if (text != null && primary != null && second != null) intArrayOf(text, primary, second) else null
    }

    private fun stopColorFade() {
        cxFade?.let {
            it.removeAllListeners()
            it.removeAllUpdateListeners()
            it.cancel()
        }
        cxFade = null
        cxFadeTarget = null
        cxFadeNow = null
    }

    /**
     * Fades the player colors from [shown] (what is on screen now) to [theme] in [seconds], the same
     * time the ColorfulX background takes. Nothing is restyled here: each frame only sets colors.
     */
    private fun fadePlayerColors(shown: IntArray?, theme: CxTheme, seconds: Float) {
        val target = intArrayOf(theme.text, theme.primary, theme.second)
        val now = cxFadeNow
        if (now != null && cxFadeTarget?.contentEquals(target) == true) {
            // The same fade goes on. A restyle may have reset the views, so show this step again.
            showFadeColors(now)
            return
        }
        val from = now ?: shown
        stopColorFade()
        if (from == null || seconds <= 0f || from.contentEquals(target)) {
            if (now != null) {
                showFadeColors(target)
            }
            return
        }
        cxFadeTarget = target
        cxFadeNow = from
        showFadeColors(from)
        cxFade = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (seconds * 1000f).toLong()
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val step = IntArray(3) { i -> ColorUtils.blendARGB(from[i], target[i], it.animatedFraction) }
                cxFadeNow = step
                showFadeColors(step)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    cxFadeNow = null
                    cxFadeTarget = null
                }
            })
            start()
        }
    }

    /** Only sets colors: no layout, no icon files. [c] is text, primary and second color. */
    private fun showFadeColors(c: IntArray) {
        try {
            binding.apply {
                activityTrackTitle.setTextColor(c[0])
                activityTrackArtist.setTextColor(c[2])
                listOf(activityTrackProgressCurrent, activityTrackProgressMax, activityTrackSpeed, activityTrackLyrics, activityTrackMixLabel)
                    .forEach { it.setTextColor(c[1]) }
                listOf(activityTrackProgressbar, activityTrackVolume).forEach {
                    (it.progressDrawable as? RoundedBarDrawable)?.setColors(ColorUtils.setAlphaComponent(c[1], 70), c[1])
                }
                // Only icons that are tinted now. Icons with their own colors, and the play button, are left alone.
                listOf<ImageView>(
                    activityTrackPrevious, activityTrackNext, activityTrackMore, activityTrackLike,
                    activityTrackQueue, activityTrackLyricsToggle, activityTrackToggleShuffle,
                    activityTrackPlaybackSetting, activityTrackVolumeLow, activityTrackVolumeHigh, activityTrackSpeedIcon
                ).forEach {
                    if (it.getColorFilter() != null) {
                        it.applyColorFilter(c[1])
                    }
                }
                val fill = ColorUtils.setAlphaComponent(c[1], 40)
                listOf(activityTrackLike, activityTrackMore, activityTrackPillNav, activityTrackPillMode).forEach {
                    (it.background as? GradientDrawable)?.setColor(fill)
                }
            }
        } catch (e: Exception) {
            cxFade?.cancel()
        }
    }

    /**
     * During an Automix blend with the art transition on, the background colors take exactly as long
     * as what is left of the cover dissolve. Returns 0 when there is no blend, so the user's own
     * ColorfulX transition setting applies.
     */
    private fun blendColorSeconds(): Float {
        if (!config.automixEnabled || !config.automixArtTransition) return 0f
        val live = AutomixLive
        if (!live.ramping || !live.swapped) return 0f
        return max(live.rampMs * (1f - live.rampProgress) / 1000f, 0.3f)
    }

    /** Starts fading the background to the next song's colors, before the song has switched. */
    private fun startColorBlend(drawable: Drawable, seconds: Float) {
        if (!config.playerThemeOn) return
        val view = cxView ?: return
        val track = blendNextTrack ?: return
        val bitmap = try {
            drawable.toBitmap(96, 96, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            return
        }
        val resolved = resolveTheme(bitmap, track)
        view.setPalette(resolved.palette, seconds)
        view.setMeshCover(bitmap)
        fadePlayerColors(currentPlayerColors(), resolved.theme, view.lastChangeSeconds)
    }

    private fun applyPlayerColors() {
        binding.activityTrackTitle.setTextColor(cxText ?: getProperTextColor())
        binding.activityTrackArtist.applySecondText(playerText(), 0.8f)
        cxSecond?.let {
            binding.activityTrackArtist.setTextColor(it)
            binding.activityTrackArtist.alpha = 1f
        }
        if (cxPrimary != null) {
            binding.activityTrackProgressCurrent.setTextColor(playerText())
            binding.activityTrackProgressMax.setTextColor(playerText())
            binding.activityTrackSpeed.setTextColor(playerText())
        }
        applyPlayerStyle()
    }

    private fun onCoverReady(track: Track, drawable: Drawable?) {
        cxTrack = track
        if (!config.playerThemeOn) {
            cxCover = null
            return
        }
        cxCover = if (drawable == null) {
            null
        } else {
            try {
                drawable.toBitmap(96, 96, Bitmap.Config.ARGB_8888)
            } catch (e: Exception) {
                null
            }
        }
        applyColorfulXPalette()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AnimTest.player = java.lang.ref.WeakReference(this)
        setContentView(binding.root)
        if (config.playerThemeOn) {
            installColorfulX()
        }
        if (savedInstanceState == null) {
            startOpenAnimation()
        }
        setupEdgeToEdge(
            padTopSystem = listOf(binding.activityTrackColumn),
            padBottomSystem = listOf(binding.activityTrackHolder)
        )
        nextTrackPlaceholder =
            resources.getColoredDrawableWithColor(R.drawable.ic_headset, playerText())
        setupButtons()
        setupPlayerExtras()
        applyPlayerStyle()
        setupFlingListener()

        binding.apply {
            activityTrackToolbar.setNavigationOnClickListener { finish() }
            nextTrackHolder.background = getProperBackgroundColor().toDrawable()
            nextTrackHolder.setOnClickListener {
                startActivity(Intent(applicationContext, QueueActivity::class.java))
            }

            isThirdPartyIntent = intent.action == Intent.ACTION_VIEW
            if (isThirdPartyIntent && (savedInstanceState == null || PlaybackService.currentMediaItem == null)) {
                initThirdPartyIntent()
                return
            }

            setupTrackInfo(PlaybackService.currentMediaItem)
            setupNextTrackInfo(PlaybackService.nextMediaItem)
            updatePlayPause(PlaybackService.isPlaying)
            updatePlayerState()
        }
    }

    /**
     * The player slides in over a picture of the screen it was opened from. That picture is drawn
     * inside this window, behind the player, and shrinks and blurs while the player comes in.
     * Everything moves in one window, so there is nothing that can show through or flicker.
     */
    private fun startOpenAnimation() {
        val style = WindowAnimStyle.from(this)
        val content = findViewById<ViewGroup>(android.R.id.content)
        val snapshot = PlayerSnapshot.take()
        if (!style.enabled || content == null || snapshot == null) {
            WindowAnimLog.add("PLAYER not animated (enabled=${style.enabled}, picture of the screen=${snapshot != null})")
            return
        }

        animatedOpen = true
        overridePendingTransition(0, 0)
        val back = ImageView(this)
        back.setImageBitmap(snapshot)
        back.scaleType = ImageView.ScaleType.FIT_XY
        content.addView(back, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        backView = back

        val label = "OPEN player from ${WindowAnim.screenLabel}"
        windowTransition = WindowTransition(this, binding.root, back, true, style, WindowAnim.viewBackdrop(content), label, waitForFirstFrame = true) {
            windowTransition = null
            back.visibility = View.GONE
        }
        windowTransition?.start()
    }

    override fun finish() {
        val style = WindowAnimStyle.from(this)
        val content = findViewById<ViewGroup>(android.R.id.content)
        val back = backView
        if (!animatedOpen || closeAnimationDone || closeAnimationStarted || !style.enabled ||
            content == null || back == null || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            super.finish()
            return
        }

        closeAnimationStarted = true
        windowTransition?.finishNow()
        back.visibility = View.VISIBLE
        val label = "CLOSE player back to ${WindowAnim.screenLabel}"
        windowTransition = WindowTransition(this, binding.root, back, false, style, WindowAnim.viewBackdrop(content), label) {
            windowTransition = null
            closeAnimationDone = true
            // The slide put the player back at full size. Keep it hidden until its window is removed, so it can not flash once.
            binding.root.visibility = View.INVISIBLE
            finish()
            overridePendingTransition(0, 0)
        }
        windowTransition?.start()
    }

    override fun onResume() {
        super.onResume()
        updateTextColors(binding.activityTrackHolder)
        syncLyricsEngine()
        lyricsHost.refreshSettings()
        binding.activityTrackTitle.setTextColor(playerText())
        binding.activityTrackArtist.applySecondText(playerText(), 0.8f)
        refreshColorfulX()
        applyPlayerStyle()
        syncVolume()
        registerVolumeObserver()
        updatePlayerState()
        updateTrackInfo()
        automixUi.start()
    }

    override fun onPause() {
        super.onPause()
        automixUi.stop()
        unregisterVolumeObserver()
        cxView?.stop()
        cancelProgressUpdate()
    }

    override fun onStop() {
        super.onStop()
        cancelProgressUpdate()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopColorFade()
        cancelProgressUpdate()
        seekHandler.removeCallbacksAndMessages(null)
        settleHandler.removeCallbacksAndMessages(null)
        if (isThirdPartyIntent && !isChangingConfigurations) {
            withPlayer {
                if (!isReallyPlaying) {
                    sendCommand(CustomCommands.CLOSE_PLAYER)
                }
            }
        }
    }

    private fun setupTrackInfo(item: MediaItem?) {
        lyricsWindow.resume()
        val track = item?.toTrack() ?: return
        lyricsHost.setTrack(item)
        currentMediaIdForAutomix = item?.mediaId

        setupTopArt(track)
        updateLikeButton(item?.mediaId)
        binding.apply {
            activityTrackTitle.text = track.title
            activityTrackArtist.text = track.artist
            activityTrackTitle.setOnLongClickListener {
                copyToClipboard(activityTrackTitle.value)
                true
            }

            activityTrackArtist.setOnLongClickListener {
                copyToClipboard(activityTrackArtist.value)
                true
            }

            activityTrackProgressbar.max = track.duration
            activityTrackProgressMax.text = track.duration.getFormattedDuration()
        }
    }

    private fun initThirdPartyIntent() {
        getTrackFromUri(intent.data) { track ->
            runOnUiThread {
                if (track != null) {
                    prepareAndPlay(listOf(track), startActivity = false)
                } else {
                    toast(org.fossify.commons.R.string.unknown_error_occurred)
                    finish()
                }
            }
        }
    }

    private fun setupButtons() = binding.apply {
        activityTrackToggleShuffle.setOnClickListener { withPlayer { toggleShuffle() } }
        activityTrackPrevious.setOnClickListener { seekToPrevious() }
        activityTrackPlayPause.setOnClickListener { togglePlayback() }
        activityTrackNext.setOnClickListener { seekToNext() }
        activityTrackProgressCurrent.setOnClickListener { seekBack() }
        activityTrackProgressMax.setOnClickListener { seekForward() }
        activityTrackPlaybackSetting.setOnClickListener { togglePlaybackSetting() }
        activityTrackSpeedClickArea.setOnClickListener { showPlaybackSpeedPicker() }
        setupShuffleButton()
        setupPlaybackSettingButton()
        setupSeekbar()

        arrayOf(activityTrackPrevious, activityTrackPlayPause, activityTrackNext).forEach {
            it.applyColorFilter(playerText())
        }
    }

    private fun setupPlayerExtras() {
        binding.apply {
            activityTrackQueue.setOnClickListener {
                startActivity(Intent(applicationContext, QueueActivity::class.java))
            }
            activityTrackLike.setOnClickListener { toggleLike() }
            activityTrackLyricsToggle.setOnClickListener { lyricsWindow.toggle() }
            activityTrackMore.setOnClickListener { showMoreMenu(it) }
        }
        setupVolume()
    }

    private fun updateLikeButton(mediaId: String?) {
        val liked = mediaId != null && config.likedTrackIds.contains(mediaId)
        binding.activityTrackLike.apply {
            PlayerIcons.show(
                this,
                if (liked) PlayerIcons.LIKED else PlayerIcons.LIKE,
                if (liked) playerPrimary() else playerText(),
                if (liked) R.drawable.ic_player_star_filled else R.drawable.ic_player_star
            )
            contentDescription = getString(if (liked) R.string.pl_unlike else R.string.pl_like)
        }
    }

    private fun toggleLike() {
        val id = PlaybackService.currentMediaItem?.mediaId ?: return
        val liked = config.likedTrackIds.toMutableSet()
        val nowLiked = if (liked.contains(id)) {
            liked.remove(id)
            false
        } else {
            liked.add(id)
            true
        }

        config.likedTrackIds = liked
        toast(if (nowLiked) R.string.pl_liked else R.string.pl_unliked)
        updateLikeButton(id)
    }

    private fun showMoreMenu(anchor: View) {
        val track = PlaybackService.currentMediaItem?.toTrack() ?: return
        PopupMenu(this, anchor).apply {
            menuInflater.inflate(R.menu.menu_player_more, menu)
            setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    R.id.player_share -> {
                        shareFiles(listOf(track))
                        true
                    }

                    R.id.player_add_to_playlist -> {
                        addTracksToPlaylist(listOf(track)) { toast(R.string.pl_added_to_playlist) }
                        true
                    }

                    else -> false
                }
            }
            show()
        }
    }

    private fun setupVolume() {
        volumeControlStream = AudioManager.STREAM_MUSIC
        binding.apply {
            activityTrackVolume.max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            syncVolume()
            activityTrackVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    isVolumeTouching = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    isVolumeTouching = false
                    syncVolume()
                }
            })
            activityTrackVolumeLow.setOnClickListener { setVolume(0) }
            activityTrackVolumeHigh.setOnClickListener { setVolume(activityTrackVolume.max) }
        }
    }

    private fun setVolume(volume: Int) {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        syncVolume()
    }

    private fun syncVolume() {
        if (isVolumeTouching) return
        val bar = binding.activityTrackVolume
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (bar.max != max) bar.max = max
        bar.progress = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        forceBarLevel(bar)
    }

    private fun registerVolumeObserver() {
        if (volumeObserverRegistered) return
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
        volumeObserverRegistered = true
    }

    private fun unregisterVolumeObserver() {
        if (!volumeObserverRegistered) return
        contentResolver.unregisterContentObserver(volumeObserver)
        volumeObserverRegistered = false
    }

    // A bar whose drawable was just replaced (or whose progress didn't change)
    // can keep drawing an empty fill; push the level in explicitly.
    private fun forceBarLevel(bar: SeekBar) {
        bar.progressDrawable?.level = bar.progress * 10000 / bar.max.coerceAtLeast(1)
    }

    private fun holdSeek(seconds: Int) {
        pendingSeekSec = seconds
        settleHandler.removeCallbacks(releasePendingSeek)
        settleHandler.postDelayed(releasePendingSeek, SEEK_SETTLE_TIMEOUT_MS)
    }

    private fun clearHeldSeek() {
        pendingSeekSec = -1
        settleHandler.removeCallbacks(releasePendingSeek)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun View.moveBy(x: Int, y: Int) {
        translationX = dp(x).toFloat()
        translationY = dp(y).toFloat()
    }

    private fun View.setRowMargins(top: Int, sides: Int) {
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = top
            it.marginStart = sides
            it.marginEnd = sides
            layoutParams = it
        }
    }

    private fun View.setViewHeight(height: Int) {
        layoutParams = layoutParams.also { it.height = height }
    }

    private fun styleSeekBar(bar: SeekBar, thickness: Int, height: Int) {
        val accent = playerPrimary()
        bar.progressDrawable = RoundedBarDrawable(
            thickness = thickness.toFloat(),
            trackColor = ColorUtils.setAlphaComponent(accent, 70),
            fillColor = accent
        )
        bar.thumb = null
        bar.setPadding(0, 0, 0, 0)
        bar.layoutParams = bar.layoutParams.also { it.height = height }
        forceBarLevel(bar)
    }

    private fun horizontalGravity(position: Int) = when (position) {
        0 -> Gravity.START
        2 -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }

    /** Blends the primary color views and the artist with the background, as set in Theme & colors. */
    private fun applyPlayerBlend() {
        val cfg = config
        // The bottom pills are blended as one group (fill and icons together): a blended view inside
        // another layer would only blend with that layer, not with the background.
        val primary = arrayListOf<View>(
            binding.activityTrackTitle,
            binding.activityTrackLike,
            binding.activityTrackMore,
            binding.activityTrackLyrics,
            binding.activityTrackMixLabel,
            binding.activityTrackProgressbar,
            binding.activityTrackProgressCurrent,
            binding.activityTrackProgressMax,
            binding.activityTrackSpeedIcon,
            binding.activityTrackSpeed,
            binding.activityTrackPrevious,
            binding.activityTrackNext,
            binding.activityTrackVolumeLow,
            binding.activityTrackVolume,
            binding.activityTrackVolumeHigh,
            binding.activityTrackPillNav,
            binding.activityTrackPillMode
        )
        val inPill = binding.activityTrackPlayPause.parent === binding.activityTrackPillMode
        if (!inPill) {
            primary.add(binding.activityTrackPlayPause)
        }
        listOf<View>(
            binding.activityTrackLyricsToggle,
            binding.activityTrackQueue,
            binding.activityTrackToggleShuffle,
            binding.activityTrackPlaybackSetting
        ).plus(if (inPill) listOf<View>(binding.activityTrackPlayPause) else emptyList()).forEach {
            PlayerBlend.apply(it, false, false, 1f, 0)
        }
        // Mesh has its own blend settings.
        val mesh = cfg.meshEnabled
        val blendPrimary = if (mesh) cfg.meshBlendPrimary else cfg.blendPrimary
        val blendPrimaryDodge = if (mesh) cfg.meshBlendPrimaryDodge else cfg.blendPrimaryDodge
        val blendPrimaryAlpha = if (mesh) cfg.meshBlendPrimaryAlpha else cfg.blendPrimaryAlpha
        val blendPrimaryLevel = if (mesh) cfg.meshBlendPrimaryLevel else cfg.blendPrimaryLevel
        val blendSecond = if (mesh) cfg.meshBlendSecond else cfg.blendSecond
        val blendSecondDodge = if (mesh) cfg.meshBlendSecondDodge else cfg.blendSecondDodge
        val blendSecondAlpha = if (mesh) cfg.meshBlendSecondAlpha else cfg.blendSecondAlpha
        val blendSecondLevel = if (mesh) cfg.meshBlendSecondLevel else cfg.blendSecondLevel
        primary.forEach {
            PlayerBlend.apply(it, blendPrimary, blendPrimaryDodge, blendPrimaryAlpha, blendPrimaryLevel)
        }
        PlayerBlend.apply(
            binding.activityTrackArtist, blendSecond, blendSecondDodge, blendSecondAlpha, blendSecondLevel
        )
        if (blendSecond) {
            binding.activityTrackArtist.alpha = 1f
        }
    }

    private fun applyPlayerStyle() {
        lyricsWindow.suspend()
        applyPlayerBlend()
        val s = PlayerStyle.values(this)
        val textColor = playerText()
        val side = dp(s["side_padding"])
        val gap = dp(s["rows_gap"])

        binding.apply {
            // album art
            val albumPx = min(dp(s["album_size"]), resources.displayMetrics.widthPixels - side * 2)
            (activityTrackAlbumCard.layoutParams as LinearLayout.LayoutParams).also {
                it.width = albumPx
                it.height = albumPx
                it.gravity = horizontalGravity(s["album_position"])
                it.setMargins(side, dp(s["pad_top"]) + dp(s["album_padding"]), side, dp(s["album_padding"]))
                activityTrackAlbumCard.layoutParams = it
            }
            val radiusPx = dp(s["album_radius"]).toFloat()
            val strokePx = (s["album_outline_width"] / 10f * resources.displayMetrics.density).roundToInt()
            activityTrackAlbumCard.apply {
                background = GradientDrawable().apply {
                    setColor(getProperBackgroundColor())
                    cornerRadius = radiusPx
                    setStroke(strokePx, ColorUtils.setAlphaComponent(textColor, 255 * s["album_outline_strength"] / 100))
                }
                setPadding(strokePx, strokePx, strokePx, strokePx)
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                elevation = dp(s["album_shadow_size"]).toFloat()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val shadowColor = Color.argb(255 * s["album_shadow_strength"] / 100, 0, 0, 0)
                    outlineAmbientShadowColor = shadowColor
                    outlineSpotShadowColor = shadowColor
                }
            }
            activityTrackAlbumCard.moveBy(s["album_x"], s["album_y"])

            // title, artist, like and more
            activityTrackInfoRow.setRowMargins(dp(s["pad_title_top"]), side)
            val textPad = dp(s["pad_text_sides"])
            activityTrackTitle.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, s["title_size"].toFloat())
                applyAppFont(s["title_bold"] == 1)
                gravity = horizontalGravity(s["title_position"])
                setPadding(textPad, 0, textPad, 0)
                moveBy(s["title_x"], s["title_y"])
            }
            activityTrackArtist.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, s["artist_size"].toFloat())
                gravity = horizontalGravity(s["artist_position"])
                setPadding(textPad, 0, textPad, 0)
                moveBy(s["artist_x"], s["artist_y"])
            }

            val likeIcon = dp(s["icon_like"])
            val circle = (likeIcon * 1.6f).roundToInt()
            val circlePad = (circle - likeIcon) / 2
            listOf(activityTrackLike, activityTrackMore).forEach { button ->
                button.layoutParams = button.layoutParams.also {
                    it.width = circle
                    it.height = circle
                }
                button.setPadding(circlePad, circlePad, circlePad, circlePad)
                button.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ColorUtils.setAlphaComponent(textColor, 40))
                }
            }
            activityTrackMore.applyColorFilter(textColor)
            activityTrackLike.moveBy(s["like_x"], s["like_y"])
            activityTrackMore.moveBy(s["more_x"], s["more_y"])
            updateLikeButton(PlaybackService.currentMediaItem?.mediaId)

            // lyrics line (lyrics are not supported yet)
            val lyricsPad = dp(s["pad_lyrics_sides"])
            activityTrackLyrics.apply {
                setRowMargins(dp(s["pad_lyrics_top"]), side)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, s["lyrics_size"].toFloat())
                setPadding(lyricsPad, 0, lyricsPad, 0)
                setTextColor(textColor)
                alpha = 0.8f
                moveBy(s["lyrics_x"], s["lyrics_y"])
            }

            // progress bar, times and speed
            activityTrackProgressRow.setRowMargins(gap / 2, side)
            val barThickness = dp(s["bar_thickness"])
            val barHeight = max(barThickness + dp(20), dp(32))
            styleSeekBar(activityTrackProgressbar, barThickness, barHeight)
            (activityTrackProgressbar.layoutParams as ViewGroup.MarginLayoutParams).also {
                it.marginStart = dp(s["pad_progress_sides"])
                it.marginEnd = dp(s["pad_progress_sides"])
                activityTrackProgressbar.layoutParams = it
            }
            activityTrackProgressbar.moveBy(s["progress_x"], s["progress_y"])
            listOf(activityTrackProgressCurrent, activityTrackProgressMax).forEach {
                it.setTextSize(TypedValue.COMPLEX_UNIT_SP, s["time_size"].toFloat())
            }
            activityTrackProgressCurrent.moveBy(s["time_current_x"], s["time_current_y"])
            activityTrackProgressMax.moveBy(s["time_total_x"], s["time_total_y"])
            // "Mixing" is always centered. It follows the time numbers (size and height), plus its own up / down setting.
            activityTrackMixLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, s["time_size"].toFloat())
            activityTrackMixLabel.moveBy(0, (s["time_current_y"] + s["time_total_y"]) / 2 + s["mix_label_y"])
            val showSpeed = s["show_speed"] == 1
            speedShown = showSpeed
            activityTrackMixOverlay.thickness = barThickness.toFloat()
            activityTrackMixOverlay.markColor = playerText()
            activityTrackMixOverlay.translationX = activityTrackProgressbar.translationX
            activityTrackMixOverlay.translationY = activityTrackProgressbar.translationY
            activityTrackMixLabel.setTextColor(playerText())
            activityTrackSpeed.beVisibleIf(showSpeed)
            activityTrackSpeedIcon.beVisibleIf(showSpeed)
            activityTrackSpeedClickArea.beVisibleIf(showSpeed)

            // previous, play, next
            val controlsSize = dp(s["icon_controls"])
            activityTrackControlsRow.setRowMargins(gap, side + dp(s["pad_controls_sides"]))
            activityTrackControlsRow.moveBy(s["controls_x"], s["controls_y"])
            activityTrackPrevious.setViewHeight(controlsSize)
            activityTrackNext.setViewHeight(controlsSize)
            // With Aiku on in the player it takes the play/pause place, and the button sits in the shuffle/repeat pill.
            val aikuOn = placePlayPause()
            val playSize = (controlsSize * 1.25f).roundToInt()
            if (!aikuOn) {
                activityTrackPlayPause.setViewHeight(playSize)
            }
            // With ColorfulX, Aiku takes its colors from the title text color (the eyes are see-through).
            val aikuTitle = if (config.playerThemeOn) cxText ?: getProperTextColor() else null
            if (aikuTitle != null) {
                config.setAikuValue(AikuStyle.KEY_CX_TITLE, aikuTitle)
            }
            activityTrackAiku.applyAiku(playSize, 0, player = true, titleColor = aikuTitle)

            // volume
            activityTrackVolumeRow.setRowMargins(gap, side + dp(s["pad_volume_sides"]))
            activityTrackVolumeRow.moveBy(s["volume_x"], s["volume_y"])
            val volumeThickness = dp(s["volume_bar_thickness"])
            val volumeHeight = max(volumeThickness + dp(20), dp(32))
            styleSeekBar(activityTrackVolume, volumeThickness, volumeHeight)
            val volumeGap = dp(s["volume_gap"])
            (activityTrackVolume.layoutParams as ViewGroup.MarginLayoutParams).also {
                it.marginStart = volumeGap
                it.marginEnd = volumeGap
                activityTrackVolume.layoutParams = it
            }
            val volumeIcon = dp(s["volume_icon_size"])
            listOf(activityTrackVolumeLow, activityTrackVolumeHigh).forEach { icon ->
                icon.layoutParams = icon.layoutParams.also {
                    it.width = volumeIcon
                    it.height = volumeIcon
                }
            }
            activityTrackVolumeLow.applyColorFilter(textColor)
            activityTrackVolumeHigh.applyColorFilter(textColor)

            // bottom pills: lyrics + queue and shuffle + repeat
            applyPills(s, textColor)
            (activityTrackBottomRow.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = dp(s["pad_bottom"])
            // Moving down is done with a top margin, not a translation: a view moved outside its parent gets no touches.
            // Moving up stays inside the column, so it can still be a translation.
            val bottomY = s["bottom_y"]
            activityTrackBottomRow.setRowMargins(gap + dp(max(bottomY, 0)), side + dp(s["pad_bottom_sides"]))
            activityTrackBottomRow.moveBy(s["bottom_x"], min(bottomY, 0))
        }

        applyCustomIcons(textColor)
        lyricsWindow.resume()
    }

    /** Puts the play/pause button in the controls row. With Aiku on in the player, Aiku is the play/pause button and the button is hidden. */
    private fun placePlayPause(): Boolean {
        val on = config.getAikuValue(AikuStyle.key(AikuStyle.KEY_ENABLED, true), 0) == 1
        binding.apply {
            val target: ViewGroup = activityTrackControlsRow
            val play = activityTrackPlayPause
            if (play.parent !== target) {
                (play.parent as? ViewGroup)?.removeView(play)
                target.addView(play, target.indexOfChild(activityTrackAikuHolder) + 1, LinearLayout.LayoutParams(0, dp(36), 1f))
                // back to the look it has in the controls row (the pill had set its own padding and ripple)
                play.setPadding(dp(2), dp(2), dp(2), dp(2))
                val ripple = TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
                play.setBackgroundResource(ripple.resourceId)
            }
            play.visibility = if (on) View.GONE else View.VISIBLE
            activityTrackAikuHolder.visibility = if (on) View.VISIBLE else View.GONE
            if (on) {
                activityTrackAiku.setOnClickListener { aikuPlayPause() }
            }
        }
        return on
    }

    /** Aiku as the play/pause button: it says a word of the play list when music starts, of the pause list when it stops. */
    private fun aikuPlayPause() {
        withPlayer {
            val kind = if (isReallyPlaying) AikuVocab.PAUSE else AikuVocab.PLAY
            val line = AikuVocab.pick(this@TrackActivity, kind)
            this@TrackActivity.togglePlayback()
            binding.activityTrackAiku.say(line)
        }
    }

    /** Aiku, in the player, looks at the finger wherever it is on the screen. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val screen = resources.displayMetrics
                binding.activityTrackAiku.lookAt(ev.rawX, ev.rawY, screen.widthPixels.toFloat(), screen.heightPixels.toFloat())
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> binding.activityTrackAiku.lookRest()
        }

        return lyricsWindow.onTouch(ev) || super.dispatchTouchEvent(ev)
    }

    private fun applyPills(s: PlayerValues, textColor: Int) {
        val pillWidth = dp(s["pill_width"])
        val pillHeight = dp(s["pill_height"])
        val radius = dp(s["pill_radius"]).toFloat()
        val divider = s["pill_divider"] == 1
        val gapPx = dp(s["pill_divider_gap"])
        val inner = dp(s["pill_divider_radius"]).toFloat()
        val iconPx = dp(s["icon_bottom"])
        val fill = ColorUtils.setAlphaComponent(textColor, 40)
        val ripple = ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 60))

        binding.apply {
            val pills = listOf(
                activityTrackPillNav to listOf(activityTrackLyricsToggle, activityTrackQueue),
                activityTrackPillMode to if (activityTrackPlayPause.parent === activityTrackPillMode) {
                    listOf(activityTrackToggleShuffle, activityTrackPlayPause, activityTrackPlaybackSetting)
                } else {
                    listOf(activityTrackToggleShuffle, activityTrackPlaybackSetting)
                }
            )
            pills.forEach { (pill, buttons) ->
                // two buttons are one pill wide; a third one (play/pause) makes the pill half as wide again
                val widthPx = pillWidth * buttons.size / 2
                pill.layoutParams = pill.layoutParams.also {
                    it.width = widthPx
                    it.height = pillHeight
                }
                pill.background = if (divider) {
                    null
                } else {
                    GradientDrawable().apply {
                        setColor(fill)
                        cornerRadius = radius
                    }
                }
                pill.clipToOutline = !divider

                val buttonWidth = (widthPx - if (divider) gapPx * (buttons.size - 1) else 0) / buttons.size
                val padH = max(0, (buttonWidth - iconPx) / 2)
                val padV = max(0, (pillHeight - iconPx) / 2)
                buttons.forEachIndexed { index, button ->
                    button.setPadding(padH, padV, padH, padV)
                    button.layoutParams = (button.layoutParams as LinearLayout.LayoutParams).also {
                        it.marginStart = if (divider && index > 0) gapPx else 0
                    }
                    val content = if (divider) {
                        GradientDrawable().apply {
                            setColor(fill)
                            cornerRadii = when (index) {
                                0 -> floatArrayOf(radius, radius, inner, inner, inner, inner, radius, radius)
                                buttons.lastIndex -> floatArrayOf(inner, inner, radius, radius, radius, radius, inner, inner)
                                else -> floatArrayOf(inner, inner, inner, inner, inner, inner, inner, inner)
                            }
                        }
                    } else {
                        null
                    }
                    val mask = if (divider) null else GradientDrawable().apply { setColor(0xFF000000.toInt()) }
                    button.background = RippleDrawable(ripple, content, mask)
                }
            }

            val swapped = s["pill_swap"] == 1
            activityTrackBottomRow.removeAllViews()
            activityTrackBottomRow.addView(if (swapped) activityTrackPillMode else activityTrackPillNav)
            activityTrackBottomRow.addView(Space(this@TrackActivity), LinearLayout.LayoutParams(0, 0, 1f))
            activityTrackBottomRow.addView(if (swapped) activityTrackPillNav else activityTrackPillMode)
        }
    }

    private fun applyCustomIcons(textColor: Int) {
        binding.apply {
            PlayerIcons.show(activityTrackMore, PlayerIcons.MORE, textColor)
            PlayerIcons.show(activityTrackPrevious, PlayerIcons.PREVIOUS, textColor)
            PlayerIcons.show(activityTrackNext, PlayerIcons.NEXT, textColor)
            PlayerIcons.show(activityTrackVolumeLow, PlayerIcons.VOLUME_LOW, textColor)
            PlayerIcons.show(activityTrackVolumeHigh, PlayerIcons.VOLUME_HIGH, textColor)
            PlayerIcons.show(activityTrackQueue, PlayerIcons.QUEUE, textColor)
            val isSlow = activityTrackSpeed.tag as? Boolean == true
            PlayerIcons.show(
                activityTrackSpeedIcon,
                PlayerIcons.SPEED,
                textColor,
                if (isSlow) R.drawable.ic_playback_speed_slow_vector else R.drawable.ic_playback_speed_vector
            )
        }
        PlayerIcons.show(binding.activityTrackLyricsToggle, PlayerIcons.LYRICS, textColor)
        updateLikeButton(PlaybackService.currentMediaItem?.mediaId)
        setupShuffleButton()
        setupPlaybackSettingButton()
        updatePlayPause(PlaybackService.isPlaying)
    }

    // Lyrics engine: the plain list by default, AMLL when switched on in Lyrics animation settings.
    private var currentLyricsHost: org.fossify.musicplayer.helpers.LyricsHost? = null
    private val lyricsHost: org.fossify.musicplayer.helpers.LyricsHost
        get() = currentLyricsHost ?: createLyricsHost().also { currentLyricsHost = it }

    // Kept so the lyrics can read the position synchronously every frame.
    private var lyricsPlayer: androidx.media3.session.MediaController? = null

    private fun wantsAmll() = config.getPlayerValue("lya_amll", 0) == 1

    private fun createLyricsHost(): org.fossify.musicplayer.helpers.LyricsHost {
        val seek: (Long) -> Unit = { ms -> withPlayer { seekTo(ms) } }
        return if (wantsAmll()) {
            org.fossify.musicplayer.helpers.AmllLyricsHost(this, { playerText() }, { playerPrimary() }, seek)
        } else {
            org.fossify.musicplayer.helpers.SimpleLyricsHost(this, { playerText() }, { playerPrimary() }, seek) {
                PlaybackService.livePlayer() ?: lyricsPlayer?.takeIf { it.isConnected }
            }
        }
    }

    private fun syncLyricsEngine() {
        val current = currentLyricsHost ?: return
        if (wantsAmll() == current is org.fossify.musicplayer.helpers.AmllLyricsHost) return
        currentLyricsHost = null
        lyricsWindow.setLyricsView(lyricsHost.view)
    }

    private val lyricsWindow by lazy {
        org.fossify.musicplayer.helpers.LyricsWindow(this, binding, { playerText() }, { applyPlayerStyle() })
            .also {
                it.setLyricsView(lyricsHost.view)
                it.onSafeArea = { top, bottom -> lyricsHost.setSafeArea(top, bottom) }
            }
    }

    private fun setupNextTrackInfo(item: MediaItem?) {
        val track = item?.toTrack()
        if (track == null || PlayerStyle.values(this)["show_next"] == 0) {
            binding.nextTrackHolder.beGone()
            return
        }

        binding.nextTrackHolder.beVisible()
        val artist =
            if (track.artist.trim().isNotEmpty() && track.artist != MediaStore.UNKNOWN_STRING) {
                " • ${track.artist}"
            } else {
                ""
            }

        @SuppressLint("SetTextI18n")
        binding.nextTrackLabel.text = "${getString(R.string.next_track)} ${track.title}$artist"

        val requestId = ++nextCoverRequestId
        getTrackCoverArt(track) { coverArt ->
            if (requestId != nextCoverRequestId) {
                return@getTrackCoverArt
            }

            val cornerRadius =
                resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_small)
                    .toInt()
            val wantedSize = resources.getDimension(R.dimen.song_image_size).toInt()

            // change cover image manually only once loaded successfully to avoid blinking at fails and placeholders
            loadGlideResource(
                model = coverArt,
                options = RequestOptions().transform(CenterCrop(), RoundedCorners(cornerRadius)),
                size = Size(wantedSize, wantedSize),
                onLoadFailed = {
                    runOnUiThread {
                        if (requestId == nextCoverRequestId) {
                            binding.nextTrackImage.setImageDrawable(nextTrackPlaceholder)
                        }
                    }
                },
                onResourceReady = {
                    runOnUiThread {
                        if (requestId == nextCoverRequestId) {
                            binding.nextTrackImage.setImageDrawable(it)
                        }
                    }
                }
            )
        }
    }

    /** Loads the next song's cover at full size, for the dissolve that starts before the song switches. */
    private fun loadBlendCover(onReady: (Drawable) -> Unit) {
        withPlayer {
            val next = nextMediaItem?.toTrack() ?: return@withPlayer
            blendNextTrack = next
            val albumSize = binding.activityTrackAlbumCard.layoutParams.width
            val wantedSize = if (albumSize > 0) albumSize else min(resources.getCoverArtHeight(), realScreenSize.x)
            getTrackCoverArt(next) { coverArt ->
                loadGlideResource(
                    model = coverArt,
                    options = RequestOptions().centerCrop(),
                    size = Size(wantedSize, wantedSize),
                    onLoadFailed = {},
                    onResourceReady = { drawable -> runOnUiThread { onReady(drawable) } }
                )
            }
        }
    }

    private fun setupTopArt(track: Track) {
        val requestId = ++coverRequestId
        getTrackCoverArt(track) { coverArt ->
            if (requestId != coverRequestId) {
                return@getTrackCoverArt
            }

            val albumSize = binding.activityTrackAlbumCard.layoutParams.width
            val wantedSize = if (albumSize > 0) albumSize else min(resources.getCoverArtHeight(), realScreenSize.x)

            // change cover image manually only once loaded successfully to avoid blinking at fails and placeholders
            loadGlideResource(
                model = coverArt,
                options = RequestOptions().centerCrop(),
                size = Size(wantedSize, wantedSize),
                onLoadFailed = {
                    val drawable = resources.getDrawable(R.drawable.ic_headset)
                    val placeholder = getResizedDrawable(drawable, wantedSize)
                    placeholder.applyColorFilter(playerText())

                    runOnUiThread {
                        if (requestId == coverRequestId) {
                            binding.activityTrackImage.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            binding.activityTrackImage.setImageDrawable(placeholder)
                            onCoverReady(track, null)
                        }
                    }
                },
                onResourceReady = {
                    runOnUiThread {
                        if (requestId == coverRequestId) {
                            binding.activityTrackImage.scaleType = ImageView.ScaleType.CENTER_CROP
                            automixUi.beforeCoverChange()
                            binding.activityTrackImage.setImageDrawable(it)
                            onCoverReady(track, it)
                        }
                    }
                }
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFlingListener() {
        val flingListener = object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 != null) {
                    if (velocityY > 0 && velocityY > velocityX && e2.y - e1.y > SWIPE_DOWN_THRESHOLD) {
                        finish()
                        binding.activityTrackTopShadow.animate().alpha(0f).start()
                        overridePendingTransition(0, org.fossify.commons.R.anim.slide_down)
                    }
                }
                return super.onFling(e1, e2, velocityX, velocityY)
            }
        }

        val gestureDetector = GestureDetectorCompat(this, flingListener)
        binding.activityTrackHolder.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun toggleShuffle() {
        val isShuffleEnabled = !config.isShuffleEnabled
        config.isShuffleEnabled = isShuffleEnabled
        toast(if (isShuffleEnabled) R.string.shuffle_enabled else R.string.shuffle_disabled)
        setupShuffleButton()
        withPlayer {
            shuffleModeEnabled = config.isShuffleEnabled
            setupNextTrackInfo(nextMediaItem)
        }
    }

    private fun setupShuffleButton(isShuffleEnabled: Boolean = config.isShuffleEnabled) {
        binding.activityTrackToggleShuffle.apply {
            PlayerIcons.show(
                this,
                PlayerIcons.SHUFFLE,
                if (isShuffleEnabled) playerPrimary() else playerText()
            )
            alpha = if (isShuffleEnabled) 1f else MEDIUM_ALPHA
            contentDescription =
                getString(if (isShuffleEnabled) R.string.disable_shuffle else R.string.enable_shuffle)
        }
    }

    private fun seekBack() {
        binding.activityTrackProgressbar.progress += -SEEK_INTERVAL_S
        holdSeek(binding.activityTrackProgressbar.progress)
        withPlayer { seekBack() }
    }

    private fun seekForward() {
        binding.activityTrackProgressbar.progress += SEEK_INTERVAL_S
        holdSeek(binding.activityTrackProgressbar.progress)
        withPlayer { seekForward() }
    }

    private fun togglePlaybackSetting() {
        val newPlaybackSetting = config.playbackSetting.nextPlaybackOption
        config.playbackSetting = newPlaybackSetting
        toast(newPlaybackSetting.descriptionStringRes)
        setupPlaybackSettingButton()
        withPlayer {
            setRepeatMode(newPlaybackSetting)
        }
    }

    private fun maybeUpdatePlaybackSettingButton(playbackSetting: PlaybackSetting) {
        if (config.playbackSetting != PlaybackSetting.STOP_AFTER_CURRENT_TRACK) {
            setupPlaybackSettingButton(playbackSetting)
        }
    }

    private fun setupPlaybackSettingButton(playbackSetting: PlaybackSetting = config.playbackSetting) {
        binding.activityTrackPlaybackSetting.apply {
            contentDescription = getString(playbackSetting.contentDescriptionStringRes)

            val isRepeatOff = playbackSetting == PlaybackSetting.REPEAT_OFF
            val color = if (isRepeatOff) playerText() else playerPrimary()

            alpha = if (isRepeatOff) MEDIUM_ALPHA else 1f
            when (playbackSetting) {
                PlaybackSetting.REPEAT_TRACK ->
                    PlayerIcons.show(this, PlayerIcons.REPEAT_ONE, color, playbackSetting.iconRes)

                PlaybackSetting.STOP_AFTER_CURRENT_TRACK -> {
                    setImageResource(playbackSetting.iconRes)
                    applyColorFilter(color)
                }

                else -> PlayerIcons.show(this, PlayerIcons.REPEAT, color, playbackSetting.iconRes)
            }
        }
    }

    private fun setupSeekbar() {
        binding.activityTrackSpeedIcon.applyColorFilter(playerText())
        updatePlaybackSpeed(config.playbackSpeed)

        binding.activityTrackProgressbar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    val formattedProgress = progress.getFormattedDuration()
                    binding.activityTrackProgressCurrent.text = formattedProgress
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    isSeekTouching = true
                    clearHeldSeek()
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    isSeekTouching = false
                    holdSeek(seekBar.progress)
                    withPlayer { seekTo(seekBar.progress * 1000L) }
                }
            })
    }

    private fun showPlaybackSpeedPicker() {
        val fragment = PlaybackSpeedFragment()
        fragment.show(supportFragmentManager, PlaybackSpeedFragment::class.java.simpleName)
        fragment.setListener(this)
    }

    override fun updatePlaybackSpeed(speed: Float) {
        val isSlow = speed < 1f
        if (isSlow != binding.activityTrackSpeed.tag as? Boolean) {
            binding.activityTrackSpeed.tag = isSlow

            val drawableId =
                if (isSlow) R.drawable.ic_playback_speed_slow_vector else R.drawable.ic_playback_speed_vector
            PlayerIcons.show(binding.activityTrackSpeedIcon, PlayerIcons.SPEED, playerText(), drawableId)
        }

        @SuppressLint("SetTextI18n")
        binding.activityTrackSpeed.text = "${DecimalFormat("#.##").format(speed)}x"
        withPlayer {
            setPlaybackSpeed(speed)
        }
    }

    private fun getResizedDrawable(drawable: Drawable, wantedHeight: Int): Drawable {
        val bitmap = (drawable as BitmapDrawable).bitmap
        val bitmapResized = bitmap.scale(wantedHeight, wantedHeight, false)
        return bitmapResized.toDrawable(resources)
    }

    override fun onPlaybackStateChanged(playbackState: Int) = updatePlayerState()

    override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlayerState()

    override fun onRepeatModeChanged(repeatMode: Int) {
        maybeUpdatePlaybackSettingButton(getPlaybackSetting(repeatMode))
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        setupShuffleButton(shuffleModeEnabled)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        super.onMediaItemTransition(mediaItem, reason)
        if (mediaItem == null) {
            finish()
        } else {
            clearHeldSeek()
            binding.activityTrackProgressbar.progress = 0
            updateTrackInfo()
        }
    }

    private fun updateTrackInfo() {
        withPlayer {
            setupTrackInfo(currentMediaItem)
            setupNextTrackInfo(nextMediaItem)
        }
    }

    private fun updatePlayerState() {
        withPlayer {
            lyricsPlayer = this
            val isPlaying = isReallyPlaying
            if (isPlaying) {
                scheduleProgressUpdate()
            } else {
                cancelProgressUpdate()
            }

            updateProgress(currentPosition)
            updatePlayPause(isPlaying)
            setupShuffleButton(shuffleModeEnabled)
            maybeUpdatePlaybackSettingButton(getPlaybackSetting(repeatMode))
        }
    }

    private fun scheduleProgressUpdate() {
        cancelProgressUpdate()
        withPlayer {
            val delayInMillis = (UPDATE_INTERVAL_MS / config.playbackSpeed).toLong()
            handler.postDelayed(delayInMillis = delayInMillis) {
                updateProgress(currentPosition)
                scheduleProgressUpdate()
            }
        }
    }

    private fun cancelProgressUpdate() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun updateProgress(currentPosition: Long) {
        lyricsHost.onSample(currentPosition)
        syncVolume()
        if (isSeekTouching) return
        val seconds = currentPosition.milliseconds.inWholeSeconds.toInt()
        if (pendingSeekSec >= 0) {
            // Still short of where the finger was dropped: keep the bar there.
            if (abs(seconds - pendingSeekSec) > SEEK_SETTLE_TOLERANCE_S) return
            clearHeldSeek()
        }
        binding.activityTrackProgressbar.progress = seconds
    }

    private fun updatePlayPause(isPlaying: Boolean) {
        lyricsHost.setPlaying(isPlaying, config.playbackSpeed)
        val customId = if (isPlaying) PlayerIcons.PAUSE else PlayerIcons.PLAY
        if (PlayerIcons.hasCustom(this, customId)) {
            PlayerIcons.show(binding.activityTrackPlayPause, customId, playerText())
        } else {
            binding.activityTrackPlayPause.updatePlayPauseIcon(isPlaying, playerText())
        }
    }

    private fun seekToNext() {
        seekCount += 1
        seekWithDelay()
    }

    private fun seekToPrevious() {
        withPlayer {
            if (maybeRestartOnPrevious()) return@withPlayer
            seekCount -= 1
            seekWithDelay()
        }
    }

    /**
     * The first tap seeks immediately. Further taps within [SEEK_COALESCE_INTERVAL_MS] are merged
     * and applied together once the window ends, so rapid skipping doesn't flood the player.
     */
    private fun seekWithDelay() {
        if (!seekWindowActive) {
            seekWindowActive = true
            flushSeek()
        }

        seekHandler.removeCallbacks(seekWindowEndRunnable)
        seekHandler.postDelayed(seekWindowEndRunnable, SEEK_COALESCE_INTERVAL_MS)
    }

    private fun flushSeek() {
        val count = seekCount
        if (count == 0) {
            return
        }

        seekCount = 0
        seekByCount(count)
    }

    private fun seekByCount(count: Int) {
        withPlayer {
            if (currentMediaItem == null) {
                return@withPlayer
            }

            val currentIndex = currentMediaItemIndex
            val mediaItemCount = mediaItemCount
            val seekIndex = if (shuffleModeEnabled) {
                val shuffledIndex = shuffledMediaItemsIndices.indexOf(currentIndex)
                val seekIndex = rotateIndex(mediaItemCount, shuffledIndex + count)
                shuffledMediaItemsIndices.getOrNull(seekIndex) ?: return@withPlayer
            } else {
                rotateIndex(mediaItemCount, currentIndex + count)
            }

            play()
            seekTo(seekIndex, 0)
        }
    }

    private fun rotateIndex(total: Int, index: Int): Int {
        return (index % total + total) % total
    }
}
