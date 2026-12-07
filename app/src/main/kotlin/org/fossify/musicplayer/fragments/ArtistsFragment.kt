package org.fossify.musicplayer.fragments

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.areSystemAnimationsEnabled
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.normalizeString
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.activities.SimpleControllerActivity
import org.fossify.musicplayer.databinding.FragmentArtistsBinding
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getArtistCoverArt
import org.fossify.musicplayer.extensions.mediaScanner
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.TAB_ARTISTS
import org.fossify.musicplayer.models.Artist
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.models.sortSafely
import org.fossify.musicplayer.views.ArtistItem
import org.fossify.musicplayer.views.ArtistScreen
import org.fossify.musicplayer.views.ArtistUiState

// The list is drawn with Compose (see ArtistScreen). This class keeps the data, the search and the selection.
class ArtistsFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    private var items = ArrayList<Artist>()
    private val ui = ArtistUiState()
    private val binding by viewBinding(FragmentArtistsBinding::bind)
    private var host: BaseSimpleActivity? = null
    private var contentSet = false
    private var loaded = false
    private var message = ""
    private var selectionMode: ActionMode? = null

    override val itemCount: Int?
        get() = if (loaded) ui.items.size else null

    override fun setContentInsets(top: Int, bottom: Int) {
        ui.topInset = top
        ui.bottomInset = bottom
    }

    override fun setupFragment(activity: BaseSimpleActivity) {
        host = activity
        if (!contentSet) {
            contentSet = true
            ui.keyed = true
            ui.style = ArtistPageStyle.from(context)
            ui.emptyMessage = context.getString(R.string.loading_files)
            ui.bubble = { item ->
                ((item as? ArtistItem.Entity)?.payload as? Artist)?.getBubbleText(context.config.artistSorting).orEmpty()
            }
            binding.artistsCompose.setContent {
                ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
            }
        }

        ensureBackgroundThread {
            val cached = activity.audioHelper.getAllArtists()
            activity.runOnUiThread {
                gotArtists(activity, cached)
            }
        }
    }

    private fun gotArtists(activity: BaseSimpleActivity, cached: ArrayList<Artist>) {
        val firstLoad = !loaded
        val changed = items.sortedBy { it.id } != cached.sortedBy { it.id }
        items = cached
        loaded = true
        ui.style = ArtistPageStyle.from(context)

        message = if (activity.mediaScanner.isScanning()) {
            context.getString(R.string.loading_files)
        } else {
            context.getString(org.fossify.commons.R.string.no_items_found)
        }

        if (firstLoad && items.isNotEmpty() && ui.style.animate && context.areSystemAnimationsEnabled) {
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, ui.style.totalMs)
        }

        if (firstLoad || changed) {
            showArtists()
        } else {
            ui.emptyMessage = if (ui.items.isEmpty()) message else null
        }
    }

    private fun entityOf(item: Artist): ArtistItem.Entity {
        val albums = resources.getQuantityString(R.plurals.albums_plural, item.albumCnt, item.albumCnt)
        val tracks = resources.getQuantityString(R.plurals.tracks_plural, item.trackCnt, item.trackCnt)
        val subtitle = "$albums, $tracks"
        return ArtistItem.Entity(
            key = "artist_${item.id}",
            title = item.title,
            subtitle = subtitle,
            bigPlaceholder = false,
            payload = item,
            loadArt = { ctx, callback -> ctx.getArtistCoverArt(item, callback) }
        )
    }

    private fun showArtists() {
        val query = ui.query
        val list = if (query.isEmpty()) {
            items.toList()
        } else {
            val normalizedText = query.normalizeString()
            items.filter { it.title.normalizeString().contains(normalizedText, true) }
        }

        ui.items = list.map { entityOf(it) }
        ui.emptyMessage = if (list.isEmpty()) message else null

        val keys = ui.items.mapNotNull { it.selectionKey() }.toSet()
        val stillSelected = ui.selected.filter { keys.contains(it) }.toSet()
        if (stillSelected.isEmpty()) {
            finishActMode()
        } else if (stillSelected != ui.selected) {
            ui.selected = stillSelected
            updateSelectionTitle()
        }
        (context as? MainActivity)?.onTabContentChanged()
    }

    override fun finishActMode() {
        ui.selected = emptySet()
        selectionMode?.finish()
        selectionMode = null
    }

    override fun onSearchQueryChanged(text: String) {
        ui.query = text
        showArtists()
    }

    override fun onSearchClosed() {
        ui.query = ""
        showArtists()
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_ARTISTS) {
            items.sortSafely(activity.config.artistSorting)
            showArtists()
        }
    }

    override fun setupColors(textColor: Int, adjustedPrimaryColor: Int) {
        ui.textColor = textColor
        ui.primaryColor = adjustedPrimaryColor
        ui.useSecondTextColor = context.config.useSecondTextColor
        ui.secondTextColor = context.config.secondTextColor
        ui.style = ArtistPageStyle.from(context)
    }

    private fun onItemClick(item: ArtistItem) {
        if (selectionMode != null) {
            toggleSelection(item)
            return
        }

        val activity = host ?: return
        val selected = (item as? ArtistItem.Entity)?.payload as? Artist ?: return
        activity.hideKeyboard()
        (activity as MainActivity).openAlbumsPage(selected)
    }

    /** For the automatic animation test: taps the n-th artist of the list on screen. Returns null if it worked, otherwise why not. */
    fun animTestOpen(n: Int): String? {
        if (!loaded) {
            return "the artist list is not loaded yet"
        }

        val item = ui.items.getOrNull(n - 1) ?: return "there is no artist $n (the list has ${ui.items.size})"
        onItemClick(item)
        return null
    }

    private fun onItemLongClick(item: ArtistItem) {
        if (item.selectionKey() == null) {
            return
        }

        if (selectionMode == null) {
            startSelection()
        }
        toggleSelection(item)
    }

    private fun toggleSelection(item: ArtistItem) {
        val key = item.selectionKey() ?: return
        val updated = ui.selected.toMutableSet()
        if (!updated.add(key)) {
            updated.remove(key)
        }
        ui.selected = updated

        if (updated.isEmpty()) {
            finishActMode()
        } else {
            updateSelectionTitle()
        }
    }

    private fun updateSelectionTitle() {
        selectionMode?.title = "${ui.selected.size} / ${ui.items.size}"
    }

    private fun startSelection() {
        val activity = host ?: return
        selectionMode = activity.startActionMode(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                activity.menuInflater.inflate(R.menu.cab_artists, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                if (ui.selected.isEmpty()) {
                    return true
                }

                when (item.itemId) {
                    R.id.cab_add_to_playlist -> addToPlaylist()
                    R.id.cab_add_to_queue -> addToQueue()
                    R.id.cab_delete -> askDelete()
                    R.id.cab_share -> share()
                    R.id.cab_select_all -> selectAll()
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                ui.selected = emptySet()
                selectionMode = null
            }
        })
        updateSelectionTitle()
    }

    private fun selectAll() {
        ui.selected = ui.items.mapNotNull { it.selectionKey() }.toSet()
        updateSelectionTitle()
    }

    private fun selectedItems(): List<Artist> {
        return ui.items
            .filterIsInstance<ArtistItem.Entity>()
            .filter { ui.selected.contains(it.key) }
            .mapNotNull { it.payload as? Artist }
    }

    private fun tracksOf(activity: SimpleControllerActivity, selected: List<Artist>): ArrayList<Track> {
        return activity.audioHelper.getAlbumTracks(activity.audioHelper.getArtistAlbums(selected))
    }

    private fun addToQueue() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedItems()
        ensureBackgroundThread {
            val tracks = tracksOf(activity, selected)
            activity.runOnUiThread {
                activity.addTracksToQueue(tracks) {
                    finishActMode()
                }
            }
        }
    }

    private fun addToPlaylist() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedItems()
        ensureBackgroundThread {
            val tracks = tracksOf(activity, selected)
            activity.runOnUiThread {
                activity.addTracksToPlaylist(tracks) {
                    finishActMode()
                }
            }
        }
    }

    private fun share() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedItems()
        ensureBackgroundThread {
            activity.shareFiles(tracksOf(activity, selected))
        }
    }

    private fun askDelete() {
        val activity = host as? SimpleControllerActivity ?: return
        ConfirmationDialog(activity) {
            val selected = selectedItems()
            ensureBackgroundThread {
                val tracks = activity.audioHelper.getArtistTracks(selected)
                activity.audioHelper.deleteArtists(selected)
                activity.deleteTracks(tracks) {
                    activity.runOnUiThread {
                        val removed = selected.map { it.id }.toSet()
                        items.removeAll { removed.contains(it.id) }
                        finishActMode()
                        showArtists()
                    }
                }
            }
        }
    }
}
