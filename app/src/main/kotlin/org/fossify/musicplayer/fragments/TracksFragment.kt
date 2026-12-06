package org.fossify.musicplayer.fragments

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.activities.SimpleControllerActivity
import org.fossify.musicplayer.databinding.FragmentTracksBinding
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.dialogs.EditDialog
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.isSameMedia
import org.fossify.musicplayer.extensions.mediaScanner
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.extensions.showTrackProperties
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.TAB_TRACKS
import org.fossify.musicplayer.helpers.TagHelper
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.models.sortSafely
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.views.ArtistItem
import org.fossify.musicplayer.views.ArtistScreen
import org.fossify.musicplayer.views.ArtistUiState

// The list is drawn with Compose (see ArtistScreen). This class keeps the data, the search and the selection.
class TracksFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    private var tracks = ArrayList<Track>()
    private val ui = ArtistUiState()
    private val binding by viewBinding(FragmentTracksBinding::bind)
    private var host: BaseSimpleActivity? = null
    private var contentSet = false
    private var loaded = false
    private var message = ""
    private var selectionMode: ActionMode? = null
    private val tagHelper by lazy { TagHelper(context as BaseSimpleActivity) }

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
            ui.fullTrackInfo = true
            ui.style = ArtistPageStyle.from(context)
            ui.emptyMessage = context.getString(R.string.loading_files)
            ui.bubble = { item ->
                (item as? ArtistItem.TrackEntry)?.track?.getBubbleText(context.config.trackSorting).orEmpty()
            }
            binding.tracksCompose.setContent {
                ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
            }
        }

        ensureBackgroundThread {
            var list = context.audioHelper.getAllTracks()

            val excludedFolders = context.config.excludedFolders
            list = list.filter {
                !excludedFolders.contains(it.path.getParentPath())
            }.toMutableList() as ArrayList<Track>

            activity.runOnUiThread {
                gotTracks(activity, list)
            }
        }
    }

    private fun gotTracks(activity: BaseSimpleActivity, list: ArrayList<Track>) {
        val firstLoad = !loaded
        val changed = firstLoad || tracks != list
        tracks = list
        loaded = true
        ui.style = ArtistPageStyle.from(context)
        message = if (activity.mediaScanner.isScanning()) {
            context.getString(R.string.loading_files)
        } else {
            context.getString(org.fossify.commons.R.string.no_items_found)
        }

        if (firstLoad && tracks.isNotEmpty() && ui.style.animate && context.areSystemAnimationsEnabled) {
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, ui.style.totalMs)
        }

        if (changed) {
            showTracks()
        } else {
            ui.emptyMessage = if (ui.items.isEmpty()) message else null
        }
    }

    private fun showTracks() {
        val query = ui.query
        val list = if (query.isEmpty()) {
            tracks.toList()
        } else {
            val normalizedText = query.normalizeString()
            tracks.filter { track ->
                val title = track.title.normalizeString()
                val artistAlbum = "${track.artist} - ${track.album}".normalizeString()
                title.contains(normalizedText, ignoreCase = true) ||
                    artistAlbum.contains(normalizedText, ignoreCase = true)
            }
        }

        ui.items = list.map { ArtistItem.TrackEntry(it) }
        ui.emptyMessage = if (list.isEmpty()) message else null

        if (ui.selected.isNotEmpty()) {
            val keys = ui.items.mapNotNull { it.selectionKey() }.toSet()
            val stillSelected = ui.selected.filter { keys.contains(it) }.toSet()
            if (stillSelected.isEmpty()) {
                finishActMode()
            } else if (stillSelected != ui.selected) {
                ui.selected = stillSelected
                updateSelectionTitle()
            }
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
        showTracks()
    }

    override fun onSearchClosed() {
        ui.query = ""
        showTracks()
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_TRACKS) {
            tracks.sortSafely(activity.config.trackSorting)
            showTracks()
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

        val track = (item as? ArtistItem.TrackEntry)?.track ?: return
        val activity = host ?: return
        activity.hideKeyboard()
        activity.handleNotificationPermission { granted ->
            if (granted) {
                val startIndex = tracks.indexOf(track)
                prepareAndPlay(tracks, startIndex.coerceAtLeast(0))
            } else {
                PermissionRequiredDialog(
                    activity,
                    org.fossify.commons.R.string.allow_notifications_music_player,
                    { activity.openNotificationSettings() }
                )
            }
        }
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
        selectionMode?.invalidate()
    }

    private fun startSelection() {
        val activity = host ?: return
        selectionMode = activity.startActionMode(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                activity.menuInflater.inflate(R.menu.cab_tracks, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.findItem(R.id.cab_remove_from_playlist)?.isVisible = false
                menu.findItem(R.id.cab_play_next)?.isVisible = shouldShowPlayNext()
                menu.findItem(R.id.cab_rename)?.isVisible = shouldShowRename()
                return true
            }

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                if (ui.selected.isEmpty()) {
                    return true
                }

                when (item.itemId) {
                    R.id.cab_add_to_playlist -> addToPlaylist()
                    R.id.cab_add_to_queue -> addToQueue()
                    R.id.cab_properties -> showProperties()
                    R.id.cab_rename -> rename()
                    R.id.cab_delete -> askDelete()
                    R.id.cab_share -> share()
                    R.id.cab_select_all -> selectAll()
                    R.id.cab_play_next -> playNext()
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

    private fun selectedTracks(): List<Track> {
        return ui.items
            .filterIsInstance<ArtistItem.TrackEntry>()
            .filter { entry -> entry.selectionKey()?.let { key -> ui.selected.contains(key) } == true }
            .map { it.track }
    }

    private fun shouldShowPlayNext(): Boolean {
        val selected = selectedTracks()
        if (selected.size != 1) {
            return false
        }

        val currentMedia = PlaybackService.currentMediaItem ?: return false
        return !currentMedia.isSameMedia(selected.first())
    }

    private fun shouldShowRename(): Boolean {
        val selected = selectedTracks()
        if (selected.size != 1) {
            return false
        }

        val track = selected.first()
        return !track.path.startsWith("content://") && tagHelper.isEditTagSupported(track)
    }

    private fun addToQueue() {
        val activity = host as? SimpleControllerActivity ?: return
        activity.addTracksToQueue(selectedTracks()) { finishActMode() }
    }

    private fun addToPlaylist() {
        val activity = host ?: return
        activity.addTracksToPlaylist(selectedTracks()) { finishActMode() }
    }

    private fun playNext() {
        val activity = host as? SimpleControllerActivity ?: return
        selectedTracks().firstOrNull()?.let { track ->
            activity.playNextInQueue(track) { finishActMode() }
        }
    }

    private fun share() {
        val activity = host ?: return
        val selected = selectedTracks()
        ensureBackgroundThread {
            activity.shareFiles(selected)
        }
    }

    private fun showProperties() {
        val activity = host ?: return
        val selected = selectedTracks()
        if (selected.isNotEmpty()) {
            activity.showTrackProperties(selected)
        }
    }

    private fun rename() {
        val activity = host as? SimpleControllerActivity ?: return
        val track = selectedTracks().firstOrNull() ?: return
        EditDialog(activity, track) { updated ->
            val index = tracks.indexOfFirst { it.mediaStoreId == updated.mediaStoreId }
            if (index != -1) {
                tracks[index] = updated
                showTracks()
            }

            activity.refreshQueueAndTracks(updated)
        }
    }

    private fun askDelete() {
        val activity = host as? SimpleControllerActivity ?: return
        ConfirmationDialog(activity) {
            val selected = selectedTracks()
            ensureBackgroundThread {
                activity.deleteTracks(selected) {
                    activity.runOnUiThread {
                        val ids = selected.map { it.mediaStoreId }.toSet()
                        tracks.removeAll { ids.contains(it.mediaStoreId) }
                        finishActMode()
                        showTracks()
                    }
                }
            }
        }
    }
}
