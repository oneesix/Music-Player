package org.fossify.musicplayer.views

import android.graphics.Color
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.compose.ui.platform.ComposeView
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.dialogs.EditDialog
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.isSameMedia
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.extensions.showTrackProperties
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.BarStyle
import org.fossify.musicplayer.helpers.TagHelper
import org.fossify.musicplayer.helpers.commonBarMenuItems
import org.fossify.musicplayer.helpers.showBarMenu
import org.fossify.musicplayer.models.*
import org.fossify.musicplayer.playback.PlaybackService

// Artists -> Albums -> Tracks (the albums and tracks of one artist)
// The list is drawn with Compose (see ArtistScreen). This class keeps the data and the selection.
class AlbumsPageView(
    private val host: MainActivity,
    private val artist: Artist,
) : SubPageView(host) {

    private val ui = ArtistUiState()
    private var trackCount: Int? = null
    private var selectionMode: ActionMode? = null
    private var contentReady = false
    private var readyCallback: (() -> Unit)? = null
    private val tagHelper by lazy { TagHelper(host) }

    override val title: String
        get() = artist.title

    override val itemCount: Int?
        get() = trackCount

    init {
        setBackgroundColor(host.getProperBackgroundColor())
        updateStyle()
        val compose = ComposeView(host)
        compose.setContent {
            ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
        }
        addView(compose, RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        loadItems()
    }

    private fun updateStyle() {
        ui.textColor = host.getProperTextColor()
        ui.primaryColor = host.getProperPrimaryColor()
        ui.useSecondTextColor = host.config.useSecondTextColor
        ui.secondTextColor = host.config.secondTextColor
        ui.style = ArtistPageStyle.from(host)
    }

    override fun whenContentReady(onReady: () -> Unit) {
        if (contentReady) {
            onReady()
        } else {
            readyCallback = onReady
        }
    }

    private fun markContentReady() {
        contentReady = true
        readyCallback?.invoke()
        readyCallback = null
    }

    private fun loadItems() {
        ensureBackgroundThread {
            val albums = host.audioHelper.getArtistAlbums(artist.id)
            val items = ArrayList<ArtistItem>()
            items.add(ArtistItem.Section(resources.getQuantityString(R.plurals.albums_plural, albums.size, albums.size)))
            albums.forEach { items.add(ArtistItem.AlbumEntry(it)) }

            val albumTracks = host.audioHelper.getAlbumTracks(albums)
            val trackFullDuration = albumTracks.sumOf { it.duration }
            trackCount = albumTracks.size

            var tracksSectionLabel = resources.getQuantityString(R.plurals.tracks_plural, albumTracks.size, albumTracks.size)
            tracksSectionLabel += " • ${trackFullDuration.getFormattedDuration(true)}"
            items.add(ArtistItem.Section(tracksSectionLabel))
            albumTracks.forEach { items.add(ArtistItem.TrackEntry(it)) }

            host.runOnUiThread {
                showItems(items)
            }
        }
    }

    private fun showItems(items: List<ArtistItem>) {
        val style = ui.style
        if (style.animate && items.size > 1 && host.areSystemAnimationsEnabled) {
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, style.totalMs)
        }
        ui.items = items
        markContentReady()
    }

    private fun onItemClick(item: ArtistItem) {
        if (selectionMode != null) {
            toggleSelection(item)
            return
        }

        when (item) {
            is ArtistItem.Header, is ArtistItem.Section, is ArtistItem.Entity -> Unit
            is ArtistItem.AlbumEntry -> {
                host.hideKeyboard()
                host.openTracksPage(album = item.album)
            }

            is ArtistItem.TrackEntry -> {
                host.hideKeyboard()
                playTrack(item.track)
            }
        }
    }

    /** For the automatic animation test: taps the n-th album of this page. Returns null if it worked, otherwise why not. */
    fun animTestOpenAlbum(n: Int): String? {
        val albums = ui.items.filterIsInstance<ArtistItem.AlbumEntry>()
        val item = albums.getOrNull(n - 1) ?: return "there is no album $n on this page (it has ${albums.size})"
        onItemClick(item)
        return null
    }

    private fun playTrack(track: Track) {
        host.handleNotificationPermission { granted ->
            if (granted) {
                val tracks = ui.items.filterIsInstance<ArtistItem.TrackEntry>().map { it.track }
                host.prepareAndPlay(tracks, tracks.indexOf(track).coerceAtLeast(0))
            } else {
                PermissionRequiredDialog(
                    host,
                    org.fossify.commons.R.string.allow_notifications_music_player,
                    { host.openNotificationSettings() }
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
            finishSelection()
        } else {
            val selectable = ui.items.count { it.selectionKey() != null }
            selectionMode?.title = "${updated.size} / $selectable"
            selectionMode?.invalidate()
        }
    }

    private fun finishSelection() {
        ui.selected = emptySet()
        selectionMode?.finish()
        selectionMode = null
    }

    private fun startSelection() {
        selectionMode = host.startActionMode(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                host.menuInflater.inflate(R.menu.cab_albums_tracks, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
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
                    R.id.cab_delete -> askDelete()
                    R.id.cab_share -> share()
                    R.id.cab_rename -> rename()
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
    }

    private fun selectedEntries(): List<ArtistItem> {
        return ui.items.filter { item -> item.selectionKey()?.let { ui.selected.contains(it) } == true }
    }

    private fun selectedTracks(): List<Track> = selectedEntries().filterIsInstance<ArtistItem.TrackEntry>().map { it.track }

    private fun selectedAlbums(): List<Album> = selectedEntries().filterIsInstance<ArtistItem.AlbumEntry>().map { it.album }

    private fun shouldShowPlayNext(): Boolean {
        val tracks = selectedTracks()
        if (selectedEntries().size != 1 || tracks.size != 1) {
            return false
        }

        val currentMedia = PlaybackService.currentMediaItem ?: return false
        return !currentMedia.isSameMedia(tracks.first())
    }

    private fun shouldShowRename(): Boolean {
        val tracks = selectedTracks()
        if (selectedEntries().size != 1 || tracks.size != 1) {
            return false
        }

        val track = tracks.first()
        return !track.path.startsWith("content://") && tagHelper.isEditTagSupported(track)
    }

    /** Collects the selected tracks and the tracks of the selected albums, then calls [callback] on the main thread. */
    private fun withSelectedTracks(callback: (List<Track>) -> Unit) {
        val direct = selectedTracks()
        val albums = selectedAlbums()
        ensureBackgroundThread {
            val all = direct + host.audioHelper.getAlbumTracks(albums)
            host.runOnUiThread { callback(all) }
        }
    }

    private fun selectAll() {
        ui.selected = ui.items.mapNotNull { it.selectionKey() }.toSet()
        val selectable = ui.selected.size
        selectionMode?.title = "$selectable / $selectable"
        selectionMode?.invalidate()
    }

    private fun addToQueue() {
        withSelectedTracks { tracks ->
            host.addTracksToQueue(tracks) { finishSelection() }
        }
    }

    private fun addToPlaylist() {
        withSelectedTracks { tracks ->
            host.addTracksToPlaylist(tracks) { finishSelection() }
        }
    }

    private fun playNext() {
        selectedTracks().firstOrNull()?.let { track ->
            host.playNextInQueue(track) { finishSelection() }
        }
    }

    private fun share() {
        val direct = selectedTracks()
        val albums = selectedAlbums()
        ensureBackgroundThread {
            host.shareFiles(direct + host.audioHelper.getAlbumTracks(albums))
        }
    }

    private fun showProperties() {
        withSelectedTracks { tracks ->
            if (tracks.isNotEmpty()) {
                host.showTrackProperties(tracks)
            }
        }
    }

    private fun rename() {
        val track = selectedTracks().firstOrNull() ?: return
        EditDialog(host, track) { updated ->
            ui.items = ui.items.map { item ->
                if (item is ArtistItem.TrackEntry && item.track.mediaStoreId == updated.mediaStoreId) {
                    ArtistItem.TrackEntry(updated)
                } else {
                    item
                }
            }
            finishSelection()
            host.refreshQueueAndTracks(updated)
        }
    }

    private fun askDelete() {
        ConfirmationDialog(host) {
            val albumIds = selectedAlbums().map { it.id }.toSet()
            withSelectedTracks { tracks ->
                val trackIds = tracks.map { it.mediaStoreId }.toSet()
                host.deleteTracks(tracks) {
                    host.runOnUiThread {
                        ui.items = ui.items.filter { item ->
                            when (item) {
                                is ArtistItem.TrackEntry -> !trackIds.contains(item.track.mediaStoreId)
                                is ArtistItem.AlbumEntry -> !albumIds.contains(item.album.id)
                                is ArtistItem.Header, is ArtistItem.Section, is ArtistItem.Entity -> true
                            }
                        }
                        finishSelection()
                    }
                }
            }
        }
    }

    override fun showMore(anchor: View) {
        host.showBarMenu(anchor, host.commonBarMenuItems())
    }

    override fun setTopInset(px: Int) {
        ui.topInset = px
    }

    override fun setBottomInset(px: Int) {
        ui.bottomInset = px
    }

    override fun applyStyle(style: BarStyle) {
        setBackgroundColor(host.getProperBackgroundColor())
        updateStyle()
    }
}
