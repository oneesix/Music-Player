package org.fossify.musicplayer.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.view.doOnPreDraw
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import org.fossify.musicplayer.BuildConfig
import org.fossify.commons.dialogs.FilePickerDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.FAQItem
import org.fossify.commons.models.RadioItem
import org.fossify.commons.models.Release
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.ViewPagerAdapter
import org.fossify.musicplayer.databinding.ActivityMainBinding
import org.fossify.musicplayer.dialogs.NewPlaylistDialog
import org.fossify.musicplayer.dialogs.SelectPlaylistDialog
import org.fossify.musicplayer.dialogs.SleepTimerCustomDialog
import org.fossify.musicplayer.extensions.*
import org.fossify.musicplayer.fragments.ArtistsFragment
import org.fossify.musicplayer.fragments.MyViewPagerFragment
import org.fossify.musicplayer.helpers.*
import org.fossify.musicplayer.helpers.M3uImporter.ImportResult
import org.fossify.musicplayer.models.Album
import org.fossify.musicplayer.models.Artist
import org.fossify.musicplayer.models.Events
import org.fossify.musicplayer.models.Genre
import org.fossify.musicplayer.models.Playlist
import org.fossify.musicplayer.views.AlbumsPageView
import org.fossify.musicplayer.views.GlassModel
import org.fossify.musicplayer.views.GlassRect
import org.fossify.musicplayer.views.HazeModel
import org.fossify.musicplayer.views.LiveContent
import org.fossify.musicplayer.views.PageEntry
import org.fossify.musicplayer.views.PageStackModel
import org.fossify.musicplayer.views.SubPageView
import org.fossify.musicplayer.views.TracksPageView
import org.fossify.musicplayer.playback.CustomCommands
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.io.FileOutputStream

class MainActivity : SimpleMusicActivity() {
    private val PICK_IMPORT_SOURCE_INTENT = 1

    private var bus: EventBus? = null
    private var storedShowTabs = 0
    private var storedExcludedFolders = 0
    private var currentNav = NAV_LIBRARY
    private var contentTopInset = 0
    private var contentBottomInset = 0
    private var lastBarsHeight = -1
    private var glassStyle: GlassStyle? = null
    private var aikuGlass: GlassStyle? = null
    private var topAreaHeight = 0
    private val glassModel = GlassModel()
    private val hazeModel = HazeModel()
    private val pageStack = PageStackModel()
    private var hazeStyle: HazeBottomStyle? = null
    private var hazeTopStyle: HazeBottomStyle? = null
    private var topBgOff = false
    private var barStyle: BarStyle? = null
    private var lastTopInset = -1
    private var mainQuery = ""
    private val subPages = ArrayList<SubPageView>()

    private val binding by viewBinding(ActivityMainBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupLiveContent()
        appLaunched(BuildConfig.APPLICATION_ID)
        setupEdgeToEdge(
            padTopSystem = listOf(binding.mainHolder),
            padBottomSystem = listOf(binding.bottomBars.root)
        )
        storeStateVariables()
        setupBottomBars()
        setupCurrentTrackBar(binding.bottomBars.currentTrackBar.root)

        handlePermission(getPermissionToRequest()) {
            if (it) {
                initActivity()
            } else {
                toast(org.fossify.commons.R.string.no_storage_permissions)
                finish()
            }
        }

        volumeControlStream = AudioManager.STREAM_MUSIC
        checkWhatsNewDialog()
        checkAppOnSDCard()
    }

    override fun onResume() {
        super.onResume()
        if (AnimTest.requested) {
            AnimTest.start(this)
        }

        if (AnimTest.requestedScript) {
            AnimTest.startScript(this)
        }

        handleNotificationIntent(intent)
        handleNavIntent(intent)
        if (storedShowTabs != config.showTabs) {
            config.lastUsedViewPagerPage = 0
            System.exit(0)
            return
        }

        updateTextColors(binding.mainHolder)
        updateTextColors(binding.contentHost)
        updateBarStyle()
        subPages.forEach { it.refresh() }
        val properTextColor = getProperTextColor()
        val properPrimaryColor = getProperPrimaryColor()
        binding.sleepTimerHolder.background = ColorDrawable(getProperBackgroundColor())
        binding.sleepTimerStop.applyColorFilter(properTextColor)
        binding.loadingProgressBar.setIndicatorColor(properPrimaryColor)
        binding.loadingProgressBar.trackColor = properPrimaryColor.adjustAlpha(LOWER_ALPHA)

        getAllFragments().forEach {
            it.setupColors(properTextColor, properPrimaryColor)
        }

        if (storedExcludedFolders != config.excludedFolders.hashCode()) {
            refreshAllFragments()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        storeStateVariables()
        config.lastUsedViewPagerPage = binding.viewPager.currentItem
    }

    override fun onDestroy() {
        super.onDestroy()
        bus?.unregister(this)
    }

    /** Aiku, in the bottom bar, looks at the finger wherever it is on the screen. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val screen = resources.displayMetrics
                binding.bottomBars.barAiku.lookAt(ev.rawX, ev.rawY, screen.widthPixels.toFloat(), screen.heightPixels.toFloat())
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> binding.bottomBars.barAiku.lookRest()
        }

        return super.dispatchTouchEvent(ev)
    }

    override fun onBackPressedCompat(): Boolean {
        if (handleSubPageBack()) {
            return true
        }

        return if (currentNav == NAV_SEARCH) {
            showNav(NAV_LIBRARY)
            true
        } else {
            false
        }
    }

    private fun setupBottomBars() {
        binding.bottomBars.apply {
            barMore.setOnClickListener {
                val page = subPages.lastOrNull()
                if (page != null) {
                    page.showMore(it)
                } else {
                    showMoreMenu(it)
                }
            }
            navHome.setOnClickListener {
                clearSubPages()
                showNav(NAV_HOME)
            }
            navLibrary.setOnClickListener {
                clearSubPages()
                showNav(NAV_LIBRARY)
            }
            navLibrary.setOnLongClickListener {
                showLibraryViewMenu(it)
                true
            }
            navSearch.setOnClickListener {
                val page = subPages.lastOrNull()
                if (page != null && page.handlesSearch) {
                    page.toggleSearch()
                } else {
                    clearSubPages()
                    showNav(NAV_SEARCH)
                }
            }
            currentTrackBar.root.setNextClickListener {
                withPlayer {
                    seekToNext()
                }
            }
        }

        binding.topBar.topBack.setOnClickListener {
            if (!handleSubPageBack()) {
                goBackOnePage()
            }
        }

        binding.topBar.topSort.setOnClickListener {
            val page = subPages.lastOrNull()
            if (page != null) {
                page.showSort()
            } else {
                showSortingDialog()
            }
        }

        binding.mainHolder.viewTreeObserver.addOnGlobalLayoutListener {
            if (binding.mainHolder.paddingTop != lastTopInset) {
                updateTopBarStyle()
                updateContentInsets()
            } else {
                refreshTopBarTexts()
            }
            refreshGlassRects()
        }

        binding.bottomBars.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height != lastBarsHeight) {
                lastBarsHeight = height
                updateContentInsets()
            }
        }

        binding.viewPager.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                child?.post { applyContentInsets(child) }
            }

            override fun onChildViewRemoved(parent: View?, child: View?) {}
        })

        binding.topBar.topSearch.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            val page = subPages.lastOrNull()
            if (page != null) {
                if (page.isSearchActive) {
                    page.onSearchQuery(query)
                }
            } else {
                getCurrentFragment()?.onSearchQueryChanged(query)
            }
        }

        binding.topBar.topSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else {
                false
            }
        }

        showNav(NAV_LIBRARY)
    }

    /** The saved glass style. With "Show background and container" off, the glass container is off too. */
    private fun currentGlassStyle(): GlassStyle {
        val glass = GlassStyle.from(this)
        val bgOn = config.getTopValue(TopBarStyle.KEY_BG_ENABLED, 1) == 1
        return if (bgOn) glass else glass.copy(strip = false)
    }

    private fun updateTopBarStyle() {
        val style = TopStyle.from(this)
        binding.topBar.applyTopStyle(style)

        val areaHeight = style.topOffset + style.barHeight + style.bottomPadding
        val statusInset = binding.mainHolder.paddingTop
        lastTopInset = statusInset
        (binding.topBarSpace.layoutParams as ViewGroup.MarginLayoutParams).let {
            it.height = areaHeight
            binding.topBarSpace.layoutParams = it
        }

        (binding.topBarBg.layoutParams as ViewGroup.MarginLayoutParams).let {
            it.height = statusInset + areaHeight + style.contentRadius
            it.topMargin = 0
            binding.topBarBg.layoutParams = it
        }
        binding.topBarBg.setBackgroundColor(style.stripColor(this))

        (binding.topBar.root.layoutParams as ViewGroup.MarginLayoutParams).let {
            it.topMargin = style.topOffset
            it.marginStart = style.margin
            it.marginEnd = style.margin
            binding.topBar.root.layoutParams = it
        }

        topBgOff = !style.bgEnabled
        binding.topBarBorder.setBorder(if (style.bgEnabled) style.borderWidth else 0, style.borderColor(this), style.contentRadius)
        val glass = currentGlassStyle()
        listOf(binding.viewPager, binding.homeBlank).forEach {
            it.setBackgroundColor(getProperBackgroundColor())
            val underStrip = it === binding.viewPager && (glass.extendsContent || topBgOff)
            roundTopCorners(it, if (underStrip || topBgOff) 0 else style.contentRadius)
        }
        pageHolderRadius = if (glass.extendsContent || topBgOff) 0 else style.contentRadius
        pageStack.holderRadiusPx = pageHolderRadius
        pageStack.entries.forEach { stylePageHolder(it.holder) }

        applyTopGlass(glass, style, areaHeight, statusInset)
        refreshTopBarTexts()
    }

    private fun refreshHaze() {
        val topHaze = hazeTopStyle
        if (topHaze == null || !topHaze.enabled) {
            hazeModel.topStyle = null
            hazeModel.topHeightPx = 0f
        } else {
            val topExtra = topHaze.heightOffsetDp * resources.displayMetrics.density
            hazeModel.topHeightPx = (lastTopInset.coerceAtLeast(0) + topAreaHeight + topExtra).coerceAtLeast(0f)
            hazeModel.topStyle = topHaze
        }
        val haze = hazeStyle
        if (haze == null || !haze.enabled) {
            hazeModel.style = null
            hazeModel.heightPx = 0f
            return
        }
        val extra = haze.heightOffsetDp * resources.displayMetrics.density
        hazeModel.heightPx = (contentBottomInset + extra).coerceAtLeast(0f)
        hazeModel.style = haze
    }

    /**
     * The screens live in [binding.contentHost]. It is shown inside the glass layer (Compose),
     * so the liquid glass and the haze use the live content as their background.
     */
    private fun setupLiveContent() {
        val host = binding.contentHost
        (host.parent as? ViewGroup)?.removeView(host)
        binding.glassLayer.setContent { LiveContent(host, glassModel, hazeModel, pageStack) }
    }

    /**
     * Liquid glass is drawn by [binding.glassLayer] behind the bars. The bar views stay as they are
     * (icons, texts, clicks) and only lose their own solid background while glass is on.
     */
    private fun applyTopGlass(glass: GlassStyle, style: TopStyle, areaHeight: Int, statusInset: Int) {
        glassStyle = glass
        topAreaHeight = areaHeight

        (binding.glassLayer.layoutParams as ViewGroup.MarginLayoutParams).let {
            it.topMargin = -statusInset
            binding.glassLayer.layoutParams = it
        }

        if (glass.active && glass.top) {
            listOf<View>(binding.topBar.topBack, binding.topBar.topSort, binding.topBar.topTitle, binding.topBar.topCount, binding.topBar.topSearch).forEach {
                it.background = null
                it.elevation = 0f
            }
        }

        if (glass.active && glass.strip) {
            binding.topBarBg.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }

        // With a glass container the content runs behind it, so the glass has something to blur.
        // The opened sub pages (album, artist...) do the same as the pager, because the pager is hidden under them.
        val belowTop = statusInset + areaHeight
        (binding.viewPager.layoutParams as FrameLayout.LayoutParams).let {
            // The glass layer already starts at the top of the screen, so the content runs from 0 (under the status bar too).
            it.topMargin = if (glass.extendsContent || !style.bgEnabled) 0 else belowTop
            binding.viewPager.layoutParams = it
        }
        pageStack.topMarginPx = if (glass.extendsContent || !style.bgEnabled) 0 else belowTop
        (binding.homeBlank.layoutParams as FrameLayout.LayoutParams).let {
            it.topMargin = belowTop
            binding.homeBlank.layoutParams = it
        }

        updateContentInsets()
    }

    private fun refreshGlassRects() {
        refreshMainGlassRects()
        refreshAikuGlass()
    }

    /** Aiku's own liquid glass: its own style, drawn only behind Aiku's body. */
    private fun refreshAikuGlass() {
        val style = aikuGlass ?: GlassStyle.from(this, aiku = true).also { aikuGlass = it }
        val view = binding.bottomBars.barAiku
        val layer = binding.glassLayer
        if (!style.active || !view.isShown || view.width == 0 || view.height == 0 || layer.width == 0) {
            if (glassModel.aikuStyle != null) {
                glassModel.aikuStyle = null
                glassModel.aikuRect = null
            }
            return
        }

        val layerLocation = IntArray(2)
        val location = IntArray(2)
        layer.getLocationInWindow(layerLocation)
        view.getLocationInWindow(location)
        val size = minOf(view.width, view.height).toFloat()
        val body = view.glassBody()
        val radius = body.radius * size
        glassModel.aikuRect = GlassRect(
            id = 9,
            x = location[0] - layerLocation[0] + body.x * size,
            y = location[1] - layerLocation[1] + body.y * size,
            width = body.w * size,
            height = body.h * size,
            topRadius = radius,
            bottomRadius = radius,
            pathData = body.path,
        )
        glassModel.aikuStyle = style
    }

    private fun refreshMainGlassRects() {
        val glass = glassStyle
        val layer = binding.glassLayer
        if (glass == null || !glass.active) {
            glassModel.style = null
            glassModel.rects = emptyList()
            return
        }
        if (layer.width == 0) {
            return
        }

        val layerLocation = IntArray(2)
        val location = IntArray(2)
        layer.getLocationInWindow(layerLocation)

        fun rectOf(id: Int, view: View, radius: Float): GlassRect? {
            if (!view.isShown || view.width == 0 || view.height == 0) {
                return null
            }
            view.getLocationInWindow(location)
            return GlassRect(
                id = id,
                x = (location[0] - layerLocation[0]).toFloat(),
                y = (location[1] - layerLocation[1]).toFloat(),
                width = view.width.toFloat(),
                height = view.height.toFloat(),
                topRadius = radius,
                bottomRadius = radius
            )
        }

        val rects = ArrayList<GlassRect>()
        val topStyle = binding.topBar.root.tag as? TopStyle
        if (topStyle != null) {
            if (glass.strip) {
                val height = binding.mainHolder.paddingTop + topAreaHeight + topStyle.contentRadius
                rects.add(
                    GlassRect(0, 0f, 0f, layer.width.toFloat(), height.toFloat(), 0f, topStyle.contentRadius.toFloat(), strip = true)
                )
            }

            if (glass.top) {
                rectOf(1, binding.topBar.topBack, topStyle.circleRadius)?.let { rects.add(it) }
                rectOf(2, binding.topBar.topSort, topStyle.circleRadius)?.let { rects.add(it) }
                if (topStyle.showPill) {
                    rectOf(3, binding.topBar.topTitle, topStyle.pillRadius)?.let { rects.add(it) }
                    rectOf(4, binding.topBar.topSearch, topStyle.pillRadius)?.let { rects.add(it) }
                }
            }
        }

        if (glass.bottom) {
            val radius = (barStyle ?: BarStyle.from(this)).radius
            binding.bottomBars.groupViews().forEachIndexed { index, group ->
                rectOf(20 + index, group, radius)?.let { rects.add(it) }
            }
            rectOf(8, binding.bottomBars.currentTrackBar.root, radius)?.let { rects.add(it) }
        }

        glassModel.style = glass
        glassModel.rects = rects
    }

    private fun roundTopCorners(view: View, radius: Int) {
        view.clipToOutline = radius > 0
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height + radius, radius.toFloat())
            }
        }
        view.invalidateOutline()
    }

    /** A tab changed its list (loaded, searched, sorted), so the count in the top bar must follow. */
    fun onTabContentChanged() {
        refreshTopBarTexts()
    }

    private fun refreshTopBarTexts() {
        val page = subPages.lastOrNull()
        val title: String
        val count: Int?
        val canSort: Boolean
        when {
            page != null -> {
                title = page.title
                count = page.itemCount
                canSort = page.hasSort
            }

            currentNav == NAV_HOME -> {
                title = getString(R.string.bb_icon_home)
                count = null
                canSort = false
            }

            else -> {
                val tab = getVisibleTabs().getOrNull(binding.viewPager.currentItem)
                title = if (currentNav == NAV_SEARCH) {
                    getString(R.string.bb_icon_search)
                } else {
                    tab?.let { getTabLabel(it) }.orEmpty()
                }
                count = getCurrentFragment()?.let { fragment ->
                    val own = fragment.itemCount
                    if (own != null) {
                        own
                    } else {
                        val lists = mutableListOf<RecyclerView>()
                        collectRecyclerViews(fragment, lists)
                        lists.firstOrNull()?.adapter?.itemCount
                    }
                }
                canSort = true
            }
        }

        binding.topBar.setTopBarTexts(title, count, canSort, keepCountVisible = page != null)
    }

    private fun updateBarStyle() {
        updateTopBarStyle()
        val style = BarStyle.from(this)
        barStyle = style
        val glass = currentGlassStyle()
        glassStyle = glass
        aikuGlass = GlassStyle.from(this, aiku = true)
        hazeStyle = HazeBottomStyle.from(this)
        hazeTopStyle = HazeBottomStyle.fromTop(this)
        binding.bottomBars.currentTrackBar.root.transparentBackground = glass.active && glass.bottom
        val topPage = subPages.lastOrNull()
        val selectedNav = when {
            topPage == null -> currentNav
            topPage.isSearchActive -> NAV_SEARCH
            else -> NAV_LIBRARY
        }
        binding.bottomBars.applyBarStyle(style, selectedNav)
        subPages.forEach { it.applyStyle(style) }
        if (glass.active && glass.bottom) {
            binding.bottomBars.groupViews().forEach {
                it.background = null
                it.elevation = 0f
            }
        }

        updateSearchMode()
        binding.bottomBars.root.post { updateContentInsets() }
    }

    /**
     * Light update for a page change (tab, home, opening or closing a page). The bars are built once
     * by [updateBarStyle] and stay as they are. Only the selected button, the title and the search mode change.
     */
    private fun updateBarState() {
        val style = barStyle
        if (style == null) {
            updateBarStyle()
            return
        }
        val topPage = subPages.lastOrNull()
        val selectedNav = when {
            topPage == null -> currentNav
            topPage.isSearchActive -> NAV_SEARCH
            else -> NAV_LIBRARY
        }
        binding.bottomBars.setSelectedNav(style, selectedNav)
        updateSearchMode()
        refreshTopBarTexts()
    }

    private fun updateSearchMode() {
        val topPage = subPages.lastOrNull()
        val active = if (topPage != null) topPage.isSearchActive else currentNav == NAV_SEARCH
        binding.topBar.setSearchMode(active)
    }

    /**
     * Shows or hides the search field that replaces the title in the top bar.
     * Pages opened from the main screen use it too.
     */
    fun showTopSearch(show: Boolean) {
        val field = binding.topBar.topSearch
        if (show) {
            mainQuery = field.text.toString()
            field.setText("")
            updateSearchMode()
            field.requestFocus()
            getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        } else {
            hideKeyboard()
            field.setText(mainQuery)
            mainQuery = ""
            updateSearchMode()
        }
    }

    private fun showNav(nav: Int) {
        val wasSearch = currentNav == NAV_SEARCH
        currentNav = nav

        updateMainContentVisibility()
        updateSearchMode()

        if (nav == NAV_SEARCH) {
            binding.topBar.topSearch.requestFocus()
            getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(binding.topBar.topSearch, InputMethodManager.SHOW_IMPLICIT)
        } else if (wasSearch) {
            hideKeyboard()
            binding.topBar.topSearch.setText("")
            getAllFragments().forEach {
                it.onSearchClosed()
            }
        }

        updateBarState()
        updateContentInsets()
    }

    /**
     * Only one screen is visible at a time. The pager is hidden while a sub page is open,
     * so it can not be seen or touched through the top glass, and the glass and haze do not draw it.
     */
    private fun updateMainContentVisibility() {
        binding.homeBlank.beVisibleIf(currentNav == NAV_HOME)
        binding.viewPager.visibility = when {
            currentNav == NAV_HOME -> View.GONE
            else -> View.VISIBLE
        }
    }

    /**
     * The lists run behind the floating bars, so give them padding to scroll past the bars.
     */
    private fun updateContentInsets() {
        val barsParams = binding.bottomBars.root.layoutParams as? ViewGroup.MarginLayoutParams
        contentBottomInset = binding.bottomBars.root.height + (barsParams?.bottomMargin ?: 0)
        contentTopInset = if (glassStyle?.extendsContent == true || topBgOff) lastTopInset.coerceAtLeast(0) + topAreaHeight else 0
        getAllFragments().forEach { applyContentInsets(it) }
        subPages.forEach {
            it.setTopInset(contentTopInset)
            it.setBottomInset(contentBottomInset)
        }
        refreshGlassRects()
        refreshHaze()
    }

    private fun applyContentInsets(root: View) {
        if (root is MyViewPagerFragment) {
            root.setContentInsets(contentTopInset, contentBottomInset)
        }
        val lists = mutableListOf<RecyclerView>()
        collectRecyclerViews(root, lists)
        lists.forEach {
            it.clipToPadding = false
            it.setPadding(it.paddingLeft, contentTopInset, it.paddingRight, contentBottomInset)
        }
    }

    private fun collectRecyclerViews(view: View, out: MutableList<RecyclerView>) {
        if (view is RecyclerView) {
            out.add(view)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectRecyclerViews(view.getChildAt(i), out)
            }
        }
    }

    private fun goBackOnePage() {
        when (currentNav) {
            NAV_SEARCH -> showNav(NAV_LIBRARY)
            NAV_LIBRARY -> showNav(NAV_HOME)
            else -> Unit
        }
    }

    private fun showLibraryViewMenu(anchor: View) {
        val items = getVisibleTabs().mapIndexed { index, tab ->
            getTabLabel(tab) to {
                clearSubPages()
                showNav(NAV_LIBRARY)
                binding.viewPager.currentItem = index
            }
        }

        showBarMenu(anchor, items, binding.viewPager.currentItem)
    }

    private fun showMoreMenu(anchor: View) {
        val menu = PopupMenu(this, anchor).menu
        menuInflater.inflate(R.menu.menu_main, menu)
        val tab = getVisibleTabs().getOrNull(binding.viewPager.currentItem)
        val isPlaylistFragment = tab == TAB_PLAYLISTS
        menu.findItem(R.id.create_new_playlist).isVisible = isPlaylistFragment
        menu.findItem(R.id.create_playlist_from_folder).isVisible = isPlaylistFragment
        menu.findItem(R.id.import_playlist).isVisible = isPlaylistFragment
        menu.findItem(R.id.more_apps_from_us).isVisible =
            resources.getBoolean(org.fossify.commons.R.bool.is_google_play_build)

        val items = (0 until menu.size())
            .map { menu.getItem(it) }
            .filter { it.isVisible && it.itemId != R.id.sort }
            .map { item -> item.title.toString() to { onMoreMenuItem(item.itemId) } }

        showBarMenu(anchor, items)
    }

    private fun onMoreMenuItem(itemId: Int) {
        when (itemId) {
            R.id.sort -> showSortingDialog()
            R.id.rescan_media -> refreshAllFragments(showProgress = true)
            R.id.sleep_timer -> showSleepTimer()
            R.id.create_new_playlist -> createNewPlaylist()
            R.id.create_playlist_from_folder -> createPlaylistFromFolder()
            R.id.import_playlist -> tryImportPlaylist()
            R.id.equalizer -> launchEqualizer()
            R.id.more_apps_from_us -> launchMoreAppsFromUsIntent()
            R.id.settings -> launchSettings()
            R.id.about -> launchAbout()
        }
    }

    private fun storeStateVariables() {
        config.apply {
            storedShowTabs = showTabs
            storedExcludedFolders = config.excludedFolders.hashCode()
        }
    }

    private fun initActivity() {
        bus = EventBus.getDefault()
        bus!!.register(this)
        // trigger a scan first so that the fragments will accurately reflect the scanning state
        mediaScanner.scan()
        initFragments()
        binding.sleepTimerStop.setOnClickListener { stopSleepTimer() }

        refreshAllFragments()
    }

    private fun refreshAllFragments(showProgress: Boolean = config.appRunCount == 1) {
        if (showProgress) {
            binding.loadingProgressBar.show()
        }

        handleNotificationPermission { granted ->
            mediaScanner.scan(progress = showProgress && granted) { complete ->
                runOnUiThread {
                    getAllFragments().forEach {
                        it.setupFragment(this)
                    }

                    if (complete) {
                        binding.loadingProgressBar.hide()
                        withPlayer {
                            if (currentMediaItem == null) {
                                maybePreparePlayer()
                            } else {
                                sendCommand(CustomCommands.RELOAD_CONTENT)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun initFragments() {
        binding.viewPager.adapter = ViewPagerAdapter(this)
        binding.viewPager.offscreenPageLimit = tabsList.size - 1
        binding.viewPager.addOnPageChangeListener(object : ViewPager.OnPageChangeListener {
            override fun onPageScrollStateChanged(state: Int) {}

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {}

            override fun onPageSelected(position: Int) {
                refreshTopBarTexts()
                getAllFragments().forEach {
                    it.finishActMode()
                }
            }
        })
        binding.viewPager.currentItem = config.lastUsedViewPagerPage
    }

    private fun getTabLabel(position: Int): String {
        val stringId = when (position) {
            TAB_PLAYLISTS -> R.string.playlists
            TAB_FOLDERS -> R.string.folders
            TAB_ARTISTS -> R.string.artists
            TAB_ALBUMS -> R.string.albums
            TAB_GENRES -> R.string.genres
            else -> R.string.tracks
        }

        return resources.getString(stringId)
    }

    private fun showSortingDialog() {
        getCurrentFragment()?.onSortOpen(this)
    }

    private fun createNewPlaylist() {
        NewPlaylistDialog(this) {
            EventBus.getDefault().post(Events.PlaylistsUpdated())
        }
    }

    private fun createPlaylistFromFolder() {
        FilePickerDialog(this, pickFile = false, enforceStorageRestrictions = false) {
            createPlaylistFrom(it)
        }
    }

    private fun createPlaylistFrom(path: String) {
        ensureBackgroundThread {
            getFolderTracks(path, true) { tracks ->
                runOnUiThread {
                    NewPlaylistDialog(this) { playlistId ->
                        tracks.forEach {
                            it.playListId = playlistId
                        }

                        ensureBackgroundThread {
                            audioHelper.insertTracks(tracks)
                            EventBus.getDefault().post(Events.PlaylistsUpdated())
                        }
                    }
                }
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        super.onActivityResult(requestCode, resultCode, resultData)
        if (requestCode == PICK_IMPORT_SOURCE_INTENT && resultCode == RESULT_OK && resultData?.data != null) {
            tryImportPlaylistFromFile(resultData.data!!)
        }

        subPages.lastOrNull()?.onActivityResult(requestCode, resultCode, resultData)
    }

    fun openTracksPage(
        playlist: Playlist? = null,
        album: Album? = null,
        genre: Genre? = null,
        folder: String? = null,
    ) {
        pushSubPage(TracksPageView(this, playlist, album, genre, folder))
    }

    fun openAlbumsPage(artist: Artist) {
        pushSubPage(AlbumsPageView(this, artist))
    }

    /** The slide value of the top page (0 to 1), for the automatic animation test. */
    fun animTestPageProgress(): Float = pageStack.entries.lastOrNull()?.progress?.value ?: 0f

    /** Animation test: goes to the Artists tab with no page open. Returns null if it worked, otherwise why not. */
    fun animTestPrepareStart(): String? {
        clearSubPages()
        if (currentNav != NAV_LIBRARY) {
            showNav(NAV_LIBRARY)
        }

        val index = getVisibleTabs().indexOf(TAB_ARTISTS)
        if (index < 0) {
            return "the Artists tab is switched off in settings"
        }

        binding.viewPager.setCurrentItem(index, false)
        return null
    }

    /** Animation test: taps the n-th artist. Returns null if it worked, otherwise why not. */
    fun animTestOpenArtist(n: Int): String? {
        if (subPages.isNotEmpty()) {
            return "an artist can only be opened from the artist list, but a page is open"
        }

        val fragment = getAllFragments().filterIsInstance<ArtistsFragment>().firstOrNull()
            ?: return "the artist list was not found"
        return fragment.animTestOpen(n)
    }

    /** Animation test: taps the n-th album of the open artist page. Returns null if it worked, otherwise why not. */
    fun animTestOpenAlbum(n: Int): String? {
        val page = subPages.lastOrNull() as? AlbumsPageView
            ?: return "an album can only be opened from an artist page"
        return page.animTestOpenAlbum(n)
    }

    /** Animation test: the back button. Returns null if it worked, otherwise why not. */
    fun animTestBack(): String? {
        if (subPages.isEmpty()) {
            return "there is no page to close"
        }

        onBackPressedCompat()
        return null
    }

    fun animTestDepth(): Int = subPages.size

    /** Animation test: a function that reads the slide value (0 to 1) of the top page, and keeps following that page while it closes. */
    fun animTestFollowTop(): () -> Float {
        val entry = pageStack.entries.lastOrNull { !it.closing } ?: return { 0f }
        return { if (pageStack.entries.contains(entry)) entry.progress.value else 0f }
    }

    /** Animation test: true while a page is still sliding in or out. */
    fun animTestBusy(): Boolean =
        pageStack.entries.any { it.closing || it.progress.isRunning || it.progress.value < 0.999f }

    /** Does what the back button does, for the automatic animation test. */
    fun animTestGoBack() {
        onBackPressedCompat()
    }

    /** Called by a page when its state changes in a way the bars should show (for example search). */
    fun onSubPageStateChanged() {
        updateBarState()
    }

    private fun pageName(page: SubPageView) = "${page.javaClass.simpleName} '${page.title}'"

    private fun screenName(): String = subPages.lastOrNull()?.let { pageName(it) } ?: "library"

    private var pageHolderRadius = 0

    private fun stylePageHolder(holder: FrameLayout) {
        holder.setBackgroundColor(getProperBackgroundColor())
        roundTopCorners(holder, pageHolderRadius)
    }

    private fun pushSubPage(page: SubPageView) {
        hideKeyboard()
        val from = screenName()
        subPages.add(page)

        // The page is drawn by Compose (see PageStack), which moves it while drawing, so the slide stays smooth.
        val holder = FrameLayout(this)
        holder.isClickable = true
        holder.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stylePageHolder(holder)
        val entry = PageEntry(page, holder)
        page.whenContentReady { entry.ready = true }

        val style = WindowAnimStyle.from(this).takeIf { it.enabled }
        pageStack.style = style
        pageStack.backdropColor = style?.let { WindowAnim.backdropColor(this, it) } ?: 0
        WindowAnimLog.add("OPEN ${pageName(page)} over $from")
        pageStack.entries.add(entry)

        updateMainContentVisibility()
        barStyle?.let { page.applyStyle(it) }
        updateBarState()
        updateContentInsets()
        binding.bottomBars.root.post { updateContentInsets() }
        WindowAnim.screenLabel = screenName()
    }

    private fun popSubPage(animate: Boolean = true) {
        if (subPages.isEmpty()) {
            return
        }

        hideKeyboard()
        val page = subPages.last()
        if (page.isSearchActive) {
            page.consumeBack()
        }

        subPages.removeAt(subPages.lastIndex)
        val style = WindowAnimStyle.from(this).takeIf { it.enabled && animate }
        pageStack.style = style
        pageStack.backdropColor = style?.let { WindowAnim.backdropColor(this, it) } ?: 0
        val entry = pageStack.entries.lastOrNull { !it.closing }
        if (entry != null) {
            if (style == null) {
                pageStack.entries.remove(entry)
            } else {
                entry.closing = true
            }
        }

        updateMainContentVisibility()
        updateBarState()
        WindowAnim.screenLabel = screenName()
        WindowAnimLog.add("CLOSE ${pageName(page)} back to ${screenName()}")
    }

    private fun clearSubPages() {
        while (subPages.isNotEmpty()) {
            popSubPage(animate = false)
        }
    }

    private fun handleSubPageBack(): Boolean {
        val page = subPages.lastOrNull() ?: return false
        if (!page.consumeBack()) {
            popSubPage()
        }
        return true
    }

    private fun tryImportPlaylistFromFile(uri: Uri) {
        when {
            uri.scheme == "file" -> showImportPlaylistDialog(uri.path!!)
            uri.scheme == "content" -> {
                val tempFile = getTempFile("imports", uri.path!!.getFilenameFromPath())
                if (tempFile == null) {
                    toast(org.fossify.commons.R.string.unknown_error_occurred)
                    return
                }

                try {
                    val inputStream = contentResolver.openInputStream(uri)
                    val out = FileOutputStream(tempFile)
                    inputStream!!.copyTo(out)

                    showImportPlaylistDialog(tempFile.absolutePath)
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }

            else -> toast(org.fossify.commons.R.string.invalid_file_format)
        }
    }

    private fun tryImportPlaylist() {
        if (isQPlus()) {
            hideKeyboard()
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = MIME_TYPE_M3U

                try {
                    startActivityForResult(this, PICK_IMPORT_SOURCE_INTENT)
                } catch (e: ActivityNotFoundException) {
                    toast(org.fossify.commons.R.string.system_service_disabled, Toast.LENGTH_LONG)
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }
        } else {
            handlePermission(PERMISSION_READ_STORAGE) { granted ->
                if (granted) {
                    showFilePickerDialog()
                }
            }
        }
    }

    private fun showFilePickerDialog() {
        FilePickerDialog(this, enforceStorageRestrictions = false) { path ->
            SelectPlaylistDialog(this) { id ->
                importPlaylist(path, id)
            }
        }
    }

    private fun showImportPlaylistDialog(path: String) {
        SelectPlaylistDialog(this) { id ->
            importPlaylist(path, id)
        }
    }

    private fun importPlaylist(path: String, id: Int) {
        ensureBackgroundThread {
            M3uImporter(this) { result ->
                runOnUiThread {
                    toast(
                        when (result) {
                            ImportResult.IMPORT_OK -> org.fossify.commons.R.string.importing_successful
                            ImportResult.IMPORT_PARTIAL -> org.fossify.commons.R.string.importing_some_entries_failed
                            else -> org.fossify.commons.R.string.importing_failed
                        }
                    )

                    getAdapter()?.getPlaylistsFragment()?.setupFragment(this)
                }
            }.importPlaylist(path, id)
        }
    }

    private fun showSleepTimer() {
        val minutes = getString(org.fossify.commons.R.string.minutes_raw)
        val hour = resources.getQuantityString(org.fossify.commons.R.plurals.hours, 1, 1)

        val items = arrayListOf(
            RadioItem(5 * 60, "5 $minutes"),
            RadioItem(10 * 60, "10 $minutes"),
            RadioItem(20 * 60, "20 $minutes"),
            RadioItem(30 * 60, "30 $minutes"),
            RadioItem(60 * 60, hour)
        )

        if (items.none { it.id == config.lastSleepTimerSeconds }) {
            val lastSleepTimerMinutes = config.lastSleepTimerSeconds / 60
            val text = resources.getQuantityString(org.fossify.commons.R.plurals.minutes, lastSleepTimerMinutes, lastSleepTimerMinutes)
            items.add(RadioItem(config.lastSleepTimerSeconds, text))
        }

        items.sortBy { it.id }
        items.add(RadioItem(-1, getString(org.fossify.commons.R.string.custom)))

        RadioGroupDialog(this, items, config.lastSleepTimerSeconds) {
            if (it as Int == -1) {
                SleepTimerCustomDialog(this) {
                    if (it > 0) {
                        pickedSleepTimer(it)
                    }
                }
            } else if (it > 0) {
                pickedSleepTimer(it)
            }
        }
    }

    private fun pickedSleepTimer(seconds: Int) {
        config.lastSleepTimerSeconds = seconds
        config.sleepInTS = System.currentTimeMillis() + seconds * 1000
        startSleepTimer()
    }

    private fun startSleepTimer() {
        binding.sleepTimerHolder.fadeIn()
        withPlayer {
            sendCommand(CustomCommands.TOGGLE_SLEEP_TIMER)
        }
    }

    private fun stopSleepTimer() {
        binding.sleepTimerHolder.fadeOut()
        withPlayer {
            sendCommand(CustomCommands.TOGGLE_SLEEP_TIMER)
        }
    }

    private fun getAdapter() = binding.viewPager.adapter as? ViewPagerAdapter

    private fun getAllFragments() = getAdapter()?.getAllFragments().orEmpty()

    private fun getCurrentFragment() = getAdapter()?.getCurrentFragment()

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun sleepTimerChanged(event: Events.SleepTimerChanged) {
        binding.sleepTimerValue.text = event.seconds.getFormattedDuration()
        binding.sleepTimerHolder.beVisible()

        if (event.seconds == 0) {
            finish()
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun playlistsUpdated(event: Events.PlaylistsUpdated) {
        getAdapter()?.getPlaylistsFragment()?.setupFragment(this)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun tracksUpdated(event: Events.RefreshTracks) {
        getAdapter()?.getTracksFragment()?.setupFragment(this)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun shouldRefreshFragments(event: Events.RefreshFragments) {
        refreshAllFragments()
    }

    private fun launchEqualizer() {
        hideKeyboard()
        startActivity(Intent(applicationContext, EqualizerActivity::class.java))
    }

    private fun launchSettings() {
        hideKeyboard()
        startActivity(Intent(applicationContext, SettingsActivity::class.java))
    }

    private fun launchAbout() {
        val licenses = LICENSE_EVENT_BUS or LICENSE_GLIDE or LICENSE_M3U_PARSER or LICENSE_AUTOFITTEXTVIEW

        val faqItems = arrayListOf(
            FAQItem(R.string.faq_1_title, R.string.faq_1_text),
            FAQItem(org.fossify.commons.R.string.faq_1_title_commons, org.fossify.commons.R.string.faq_1_text_commons),
            FAQItem(org.fossify.commons.R.string.faq_4_title_commons, org.fossify.commons.R.string.faq_4_text_commons),
            FAQItem(org.fossify.commons.R.string.faq_9_title_commons, org.fossify.commons.R.string.faq_9_text_commons)
        )

        if (resources.getBoolean(org.fossify.commons.R.bool.is_google_play_build)) {
            faqItems.add(FAQItem(org.fossify.commons.R.string.faq_2_title_commons, org.fossify.commons.R.string.faq_2_text_commons))
            faqItems.add(FAQItem(org.fossify.commons.R.string.faq_6_title_commons, org.fossify.commons.R.string.faq_6_text_commons))
        }

        startAboutActivity(R.string.app_name, licenses, BuildConfig.VERSION_NAME, faqItems, true)
    }

    private fun checkWhatsNewDialog() {
        arrayListOf<Release>().apply {
            checkWhatsNew(this, BuildConfig.VERSION_CODE)
        }
    }

    private fun handleNavIntent(intent: Intent) {
        val nav = intent.getIntExtra(EXTRA_NAV, -1)
        if (nav < 0) return

        val tab = intent.getIntExtra(EXTRA_TAB, -1)
        intent.removeExtra(EXTRA_NAV)
        intent.removeExtra(EXTRA_TAB)
        if (tab >= 0 && tab < getVisibleTabs().size) {
            binding.viewPager.currentItem = tab
        }

        clearSubPages()
        showNav(nav)
    }

    private fun handleNotificationIntent(intent: Intent) {
        val shouldOpenPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)

        if (shouldOpenPlayer) {
            intent.removeExtra(EXTRA_OPEN_PLAYER)
            Intent(this, TrackActivity::class.java).apply {
                startActivity(this)
            }
        }
    }
}
