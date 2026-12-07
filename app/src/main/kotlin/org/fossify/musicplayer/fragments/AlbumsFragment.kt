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
import org.fossify.musicplayer.databinding.FragmentAlbumsBinding
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.mediaScanner
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.TAB_ALBUMS
import org.fossify.musicplayer.models.Album
import org.fossify.musicplayer.models.sortSafely
import org.fossify.musicplayer.views.AlbumsScreen
import org.fossify.musicplayer.views.AlbumsUiState

// Artists -> Albums -> Tracks
// The list is drawn with Compose (see AlbumsScreen). This class keeps the data, the search and the selection.
class AlbumsFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    private var albums = ArrayList<Album>()
    private val ui = AlbumsUiState()
    private val binding by viewBinding(FragmentAlbumsBinding::bind)
    private var host: BaseSimpleActivity? = null
    private var contentSet = false
    private var selectionMode: ActionMode? = null

    override val itemCount: Int?
        get() = ui.albums.size

    override fun setContentInsets(top: Int, bottom: Int) {
        ui.topInset = top
        ui.bottomInset = bottom
    }

    override fun setupFragment(activity: BaseSimpleActivity) {
        host = activity
        if (!contentSet) {
            contentSet = true
            binding.albumsCompose.setContent {
                AlbumsScreen(ui, ::onAlbumClick, ::onAlbumLongClick)
            }
        }

        ensureBackgroundThread {
            val cachedAlbums = activity.audioHelper.getAllAlbums()
            activity.runOnUiThread {
                gotAlbums(activity, cachedAlbums)
            }
        }
    }

    private fun gotAlbums(activity: BaseSimpleActivity, cachedAlbums: ArrayList<Album>) {
        val firstLoad = !ui.loadedOnce
        val changed = albums.sortedBy { it.id } != cachedAlbums.sortedBy { it.id }
        albums = cachedAlbums
        ui.loadedOnce = true
        ui.sorting = activity.config.albumSorting

        ui.message = if (activity.mediaScanner.isScanning()) {
            context.getString(R.string.loading_files)
        } else {
            context.getString(org.fossify.commons.R.string.no_items_found)
        }

        if (firstLoad || changed) {
            showAlbums()
        }

        if (firstLoad && albums.isNotEmpty() && context.areSystemAnimationsEnabled) {
            ui.style = ArtistPageStyle.from(context)
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, ui.style.totalMs)
        }
    }

    private fun showAlbums() {
        val query = ui.query
        ui.albums = if (query.isEmpty()) {
            albums.toList()
        } else {
            val normalizedText = query.normalizeString()
            albums.filter { it.title.normalizeString().contains(normalizedText, true) }
        }

        val ids = ui.albums.map { it.id }.toSet()
        val stillSelected = ui.selected.filter { ids.contains(it) }.toSet()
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
        showAlbums()
    }

    override fun onSearchClosed() {
        ui.query = ""
        showAlbums()
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_ALBUMS) {
            albums.sortSafely(activity.config.albumSorting)
            ui.sorting = activity.config.albumSorting
            showAlbums()
        }
    }

    override fun setupColors(textColor: Int, adjustedPrimaryColor: Int) {
        ui.textColor = textColor
        ui.primaryColor = adjustedPrimaryColor
        ui.useSecondTextColor = context.config.useSecondTextColor
        ui.secondTextColor = context.config.secondTextColor
    }

    private fun onAlbumClick(album: Album) {
        if (selectionMode != null) {
            toggleSelection(album)
        } else {
            val activity = host ?: return
            activity.hideKeyboard()
            (activity as MainActivity).openTracksPage(album = album)
        }
    }

    private fun onAlbumLongClick(album: Album) {
        if (selectionMode == null) {
            startSelection()
        }
        toggleSelection(album)
    }

    private fun toggleSelection(album: Album) {
        val updated = ui.selected.toMutableSet()
        if (!updated.add(album.id)) {
            updated.remove(album.id)
        }
        ui.selected = updated

        if (updated.isEmpty()) {
            finishActMode()
        } else {
            updateSelectionTitle()
        }
    }

    private fun updateSelectionTitle() {
        selectionMode?.title = "${ui.selected.size} / ${ui.albums.size}"
    }

    private fun startSelection() {
        val activity = host ?: return
        selectionMode = activity.startActionMode(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                activity.menuInflater.inflate(R.menu.cab_albums, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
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
        ui.selected = ui.albums.map { it.id }.toSet()
        updateSelectionTitle()
    }

    private fun selectedAlbums(): List<Album> = ui.albums.filter { ui.selected.contains(it.id) }

    private fun addToQueue() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedAlbums()
        ensureBackgroundThread {
            val tracks = activity.audioHelper.getAlbumTracks(selected)
            activity.runOnUiThread {
                activity.addTracksToQueue(tracks) {
                    finishActMode()
                }
            }
        }
    }

    private fun addToPlaylist() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedAlbums()
        ensureBackgroundThread {
            val tracks = activity.audioHelper.getAlbumTracks(selected)
            activity.runOnUiThread {
                activity.addTracksToPlaylist(tracks) {
                    finishActMode()
                }
            }
        }
    }

    private fun share() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedAlbums()
        ensureBackgroundThread {
            activity.shareFiles(activity.audioHelper.getAlbumTracks(selected))
        }
    }

    private fun askDelete() {
        val activity = host as? SimpleControllerActivity ?: return
        ConfirmationDialog(activity) {
            val selected = selectedAlbums()
            ensureBackgroundThread {
                val tracks = activity.audioHelper.getAlbumTracks(selected)
                activity.audioHelper.deleteAlbums(selected)
                activity.deleteTracks(tracks) {
                    activity.runOnUiThread {
                        val removed = selected.map { it.id }.toSet()
                        albums.removeAll { removed.contains(it.id) }
                        finishActMode()
                        showAlbums()
                    }
                }
            }
        }
    }
}
