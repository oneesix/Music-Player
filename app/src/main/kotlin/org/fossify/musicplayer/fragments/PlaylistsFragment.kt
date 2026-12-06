package org.fossify.musicplayer.fragments

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.areSystemAnimationsEnabled
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.normalizeString
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.activities.SimpleControllerActivity
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.mediaScanner
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.models.Events
import org.fossify.musicplayer.models.sortSafely
import org.fossify.musicplayer.views.ArtistItem
import org.fossify.musicplayer.views.ArtistScreen
import org.fossify.musicplayer.views.ArtistUiState
import org.greenrobot.eventbus.EventBus
import org.fossify.musicplayer.databinding.FragmentPlaylistsBinding
import org.fossify.musicplayer.dialogs.NewPlaylistDialog
import org.fossify.musicplayer.dialogs.RemovePlaylistDialog
import org.fossify.musicplayer.helpers.TAB_PLAYLISTS
import org.fossify.musicplayer.models.Playlist

// The list is drawn with Compose (see ArtistScreen). This class keeps the data, the search and the selection.
class PlaylistsFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    private var playlists = ArrayList<Playlist>()
    private val ui = ArtistUiState()
    private val binding by viewBinding(FragmentPlaylistsBinding::bind)
    private var host: BaseSimpleActivity? = null
    private var contentSet = false
    private var loaded = false
    private var scanning = false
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
        ui.onAction = {
            NewPlaylistDialog(activity) {
                EventBus.getDefault().post(Events.PlaylistsUpdated())
            }
        }

        if (!contentSet) {
            contentSet = true
            ui.keyed = true
            ui.style = ArtistPageStyle.from(context)
            ui.emptyMessage = context.getString(R.string.loading_files)
            ui.bubble = { item ->
                ((item as? ArtistItem.Entity)?.payload as? Playlist)?.getBubbleText(context.config.playlistSorting).orEmpty()
            }
            binding.playlistsCompose.setContent {
                ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
            }
        }

        ensureBackgroundThread {
            val list = context.audioHelper.getAllPlaylists()
            list.forEach {
                it.trackCount = context.audioHelper.getPlaylistTrackCount(it.id)
            }

            list.sortSafely(context.config.playlistSorting)
            activity.runOnUiThread {
                gotPlaylists(activity, list)
            }
        }
    }

    private fun gotPlaylists(activity: BaseSimpleActivity, list: ArrayList<Playlist>) {
        val firstLoad = !loaded
        val changed = firstLoad || playlists != list
        playlists = list
        loaded = true
        ui.style = ArtistPageStyle.from(context)
        scanning = activity.mediaScanner.isScanning()
        message = if (scanning) {
            context.getString(R.string.loading_files)
        } else {
            context.getString(org.fossify.commons.R.string.no_items_found)
        }

        if (firstLoad && playlists.isNotEmpty() && ui.style.animate && context.areSystemAnimationsEnabled) {
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, ui.style.totalMs)
        }

        if (changed) {
            showPlaylists()
        } else {
            updatePlaceholders(ui.items.size)
        }
    }

    private fun entityOf(playlist: Playlist): ArtistItem.Entity {
        return ArtistItem.Entity(
            key = "playlist_${playlist.id}",
            title = playlist.title,
            subtitle = resources.getQuantityString(R.plurals.tracks_plural, playlist.trackCount, playlist.trackCount),
            bigPlaceholder = false,
            payload = playlist
        )
    }

    private fun updatePlaceholders(shown: Int) {
        ui.emptyMessage = if (shown == 0) message else null
        ui.actionText = if (shown == 0 && !scanning) context.getString(R.string.create_new_playlist) else null
    }

    private fun showPlaylists() {
        val query = ui.query
        val list = if (query.isEmpty()) {
            playlists.toList()
        } else {
            val normalizedText = query.normalizeString()
            playlists.filter { it.title.normalizeString().contains(normalizedText, true) }
        }

        ui.items = list.map { entityOf(it) }
        updatePlaceholders(list.size)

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
        showPlaylists()
    }

    override fun onSearchClosed() {
        ui.query = ""
        showPlaylists()
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_PLAYLISTS) {
            playlists.sortSafely(activity.config.playlistSorting)
            showPlaylists()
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
        val playlist = (item as? ArtistItem.Entity)?.payload as? Playlist ?: return
        activity.hideKeyboard()
        (activity as MainActivity).openTracksPage(playlist = playlist)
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
                activity.menuInflater.inflate(R.menu.cab_playlists, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.findItem(R.id.cab_rename)?.isVisible = ui.selected.size == 1
                return true
            }

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    R.id.cab_delete -> askDelete()
                    R.id.cab_rename -> showRenameDialog()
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

    private fun selectedPlaylists(): List<Playlist> {
        return ui.items
            .filterIsInstance<ArtistItem.Entity>()
            .filter { ui.selected.contains(it.key) }
            .mapNotNull { it.payload as? Playlist }
    }

    private fun showRenameDialog() {
        val activity = host ?: return
        val playlist = selectedPlaylists().firstOrNull() ?: return
        NewPlaylistDialog(activity, playlist) {
            activity.runOnUiThread {
                finishActMode()
            }
        }
    }

    private fun askDelete() {
        val activity = host as? SimpleControllerActivity ?: return
        RemovePlaylistDialog(activity) { deleteFiles ->
            val selected = selectedPlaylists()
            if (deleteFiles) {
                ensureBackgroundThread {
                    val tracksToDelete = selected.flatMap { activity.audioHelper.getPlaylistTracks(it.id) }
                    activity.deleteTracks(tracksToDelete) {
                        removePlaylists(activity, selected)
                    }
                }
            } else {
                removePlaylists(activity, selected)
            }
        }
    }

    private fun removePlaylists(activity: BaseSimpleActivity, toDelete: List<Playlist>) {
        ensureBackgroundThread {
            activity.audioHelper.deletePlaylists(ArrayList(toDelete))
            activity.runOnUiThread {
                val removed = toDelete.map { it.id }.toSet()
                playlists.removeAll { removed.contains(it.id) }
                finishActMode()
                showPlaylists()
            }

            EventBus.getDefault().post(Events.PlaylistsUpdated())
        }
    }
}
