package org.fossify.musicplayer.views

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.RelativeLayout
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.FilePickerDialog
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isQPlus
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_ALBUM
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_FOLDER
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_PLAYLIST
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_TRACKS
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.dialogs.EditDialog
import org.fossify.musicplayer.dialogs.ExportPlaylistDialog
import org.fossify.musicplayer.extensions.addTracksToPlaylist
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getFolderTracks
import org.fossify.musicplayer.extensions.getMediaStoreIdFromPath
import org.fossify.musicplayer.extensions.isSameMedia
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.extensions.showTrackProperties
import org.fossify.musicplayer.helpers.*
import org.fossify.musicplayer.helpers.M3uExporter.ExportResult
import org.fossify.musicplayer.models.*
import org.fossify.musicplayer.playback.PlaybackService
import org.greenrobot.eventbus.EventBus
import java.io.OutputStream
import java.util.Collections

// Shows Playlist, Folder, Genre tracks, also Album tracks with an album header at the top.
// The list is drawn with Compose (see ArtistScreen). This class keeps the data, the search and the selection.
class TracksPageView(
    private val host: MainActivity,
    private val playlist: Playlist?,
    private val album: Album?,
    private val genre: Genre?,
    private val folder: String?,
) : SubPageView(host) {

    companion object {
        const val PICK_EXPORT_FILE_INTENT = 2
    }

    private val ui = ArtistUiState()
    private val sourceType = when {
        playlist != null -> TYPE_PLAYLIST
        album != null -> TYPE_ALBUM
        genre != null -> TYPE_TRACKS
        else -> TYPE_FOLDER
    }

    // Only used as the source of the 3 dots menu items.
    private val moreMenu: Menu = PopupMenu(host, View(host)).let { popup ->
        popup.menuInflater.inflate(R.menu.menu_playlist, popup.menu)
        popup.menu
    }

    private var searchOpen = false
    private var loaded = false
    private var allTracks = ArrayList<Track>()
    private var albumHeader: AlbumHeader? = null
    private var selectionMode: ActionMode? = null
    private var lastFilePickerPath = ""
    private var contentReady = false
    private var readyCallback: (() -> Unit)? = null
    private val tagHelper by lazy { TagHelper(host) }

    override val handlesSearch: Boolean
        get() = sourceType != TYPE_ALBUM

    override val isSearchActive: Boolean
        get() = searchOpen

    override val title: String
        get() = playlist?.title
            ?: album?.title
            ?: genre?.title
            ?: folder.orEmpty().trimEnd('/').substringAfterLast('/').ifEmpty { folder.orEmpty() }

    override val itemCount: Int?
        get() = if (loaded) ui.items.count { it is ArtistItem.TrackEntry } else null

    override val hasSort: Boolean
        get() = sourceType != TYPE_ALBUM

    override fun showSort() = showSortingDialog()

    init {
        setBackgroundColor(host.getProperBackgroundColor())
        refreshMenuItems()
        updateStyle()

        ui.trackNumbers = sourceType == TYPE_ALBUM
        ui.fullTrackInfo = true
        ui.keyed = sourceType == TYPE_PLAYLIST
        ui.onAction = { addFolderToPlaylist() }
        ui.onMove = { from, to -> moveTrack(from, to) }
        ui.onMoveEnd = { saveOrder() }
        ui.bubble = { item ->
            when (item) {
                is ArtistItem.TrackEntry -> item.track.getBubbleText(bubbleSorting())
                is ArtistItem.Header -> item.header.title
                else -> ""
            }
        }

        val compose = ComposeView(host)
        compose.setContent {
            ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
        }
        addView(compose, RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        refreshTracks()
    }

    private fun updateStyle() {
        ui.textColor = host.getProperTextColor()
        ui.primaryColor = host.getProperPrimaryColor()
        ui.useSecondTextColor = host.config.useSecondTextColor
        ui.secondTextColor = host.config.secondTextColor
        ui.style = ArtistPageStyle.from(host)
    }

    private fun bubbleSorting(): Int {
        return if (sourceType == TYPE_PLAYLIST && playlist != null) {
            host.config.getProperPlaylistSorting(playlist.id)
        } else if (sourceType == TYPE_FOLDER && folder != null) {
            host.config.getProperFolderSorting(folder)
        } else {
            host.config.trackSorting
        }
    }

    override fun refresh() = refreshTracks()

    override fun consumeBack(): Boolean {
        return if (searchOpen) {
            closeSearchField()
            true
        } else {
            false
        }
    }

    override fun toggleSearch() {
        if (searchOpen) {
            closeSearchField()
        } else {
            openSearchField()
        }
    }

    private fun openSearchField() {
        if (sourceType == TYPE_ALBUM) {
            return
        }

        searchOpen = true
        host.showTopSearch(true)
        host.onSubPageStateChanged()
    }

    private fun closeSearchField() {
        searchOpen = false
        ui.query = ""
        rebuildItems()
        host.showTopSearch(false)
        host.onSubPageStateChanged()
    }

    override fun onSearchQuery(text: String) {
        if (searchOpen) {
            ui.query = text
            rebuildItems()
        }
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

    override fun showMore(anchor: View) {
        val menu = moreMenu
        val items = (0 until menu.size())
            .map { menu.getItem(it) }
            .filter { it.isVisible && it.itemId != R.id.search && it.itemId != R.id.sort }
            .map { item -> item.title.toString() to { onMoreMenuItem(item.itemId) } }

        host.showBarMenu(anchor, items + host.commonBarMenuItems())
    }

    private fun onMoreMenuItem(itemId: Int) {
        when (itemId) {
            R.id.sort -> showSortingDialog()
            R.id.add_file_to_playlist -> addFileToPlaylist()
            R.id.add_folder_to_playlist -> addFolderToPlaylist()
            R.id.export_playlist -> tryExportPlaylist()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_EXPORT_FILE_INTENT && resultCode == Activity.RESULT_OK && data != null && data.data != null) {
            try {
                val outputStream = host.contentResolver.openOutputStream(data.data!!)
                exportPlaylistTo(outputStream)
            } catch (e: Exception) {
                host.showErrorToast(e)
            }
        }
    }

    private fun refreshMenuItems() {
        moreMenu.apply {
            findItem(R.id.search)?.isVisible = sourceType != TYPE_ALBUM
            findItem(R.id.sort)?.isVisible = sourceType != TYPE_ALBUM
            findItem(R.id.add_file_to_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
            findItem(R.id.add_folder_to_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
            findItem(R.id.export_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
        }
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

    private fun refreshTracks() {
        ensureBackgroundThread {
            val tracks = ArrayList<Track>()
            var header: AlbumHeader? = null
            when (sourceType) {
                TYPE_PLAYLIST -> {
                    tracks.addAll(host.audioHelper.getPlaylistTracks(playlist!!.id))
                }

                TYPE_ALBUM -> {
                    tracks.addAll(host.audioHelper.getAlbumTracks(album!!.id))
                    header = AlbumHeader(album.id, album.title, album.coverArt, album.year, tracks.size, tracks.sumOf { it.duration }, album.artist)
                }

                TYPE_TRACKS -> {
                    tracks.addAll(host.audioHelper.getGenreTracks(genre!!.id))
                }

                else -> {
                    tracks.addAll(host.audioHelper.getFolderTracks(folder.orEmpty()))
                }
            }

            host.runOnUiThread {
                gotTracks(tracks, header)
            }
        }
    }

    private fun gotTracks(tracks: ArrayList<Track>, header: AlbumHeader?) {
        val firstLoad = !loaded
        val changed = firstLoad || allTracks != tracks || albumHeader != header
        loaded = true
        allTracks = tracks
        albumHeader = header

        if (firstLoad) {
            val style = ui.style
            if (style.animate && tracks.isNotEmpty() && host.areSystemAnimationsEnabled) {
                ui.animateEntrance = true
                postDelayed({ ui.animateEntrance = false }, style.totalMs)
            }
        }

        if (changed) {
            rebuildItems()
        }

        markContentReady()
    }

    /** The tracks that match the search. Without a search it is all of them. */
    private fun displayedTracks(): List<Track> {
        val query = ui.query
        if (query.isEmpty()) {
            return allTracks
        }

        val normalizedText = query.normalizeString()
        return allTracks.filter {
            it.title.normalizeString().contains(normalizedText, true)
                || ("${it.artist} - ${it.album}").normalizeString().contains(query, true)
        }
    }

    private fun rebuildItems(keepSelection: Boolean = false) {
        val tracks = displayedTracks()
        val items = ArrayList<ArtistItem>()
        albumHeader?.let { items.add(ArtistItem.Header(it)) }
        tracks.forEach { items.add(ArtistItem.TrackEntry(it)) }

        if (!keepSelection) {
            finishSelection()
        }

        ui.items = items
        ui.reorderable = sourceType == TYPE_PLAYLIST && ui.query.isEmpty()
        ui.emptyMessage = if (loaded && sourceType != TYPE_ALBUM && tracks.isEmpty()) {
            host.getString(org.fossify.commons.R.string.no_items_found)
        } else {
            null
        }
        ui.actionText = if (loaded && sourceType == TYPE_PLAYLIST && allTracks.isEmpty()) {
            host.getString(R.string.add_folder_to_playlist)
        } else {
            null
        }
    }

    private fun showSortingDialog() {
        ChangeSortingDialog(host, ACTIVITY_PLAYLIST_FOLDER, playlist, folder) {
            val sorting = when (sourceType) {
                TYPE_PLAYLIST -> host.config.getProperPlaylistSorting(playlist?.id ?: -1)
                TYPE_TRACKS -> host.config.trackSorting
                else -> host.config.getProperFolderSorting(folder ?: "")
            }

            allTracks.sortSafely(sorting)
            rebuildItems()

            if (sourceType == TYPE_TRACKS) {
                EventBus.getDefault().post(Events.RefreshTracks())
            }
        }
    }

    private fun moveTrack(from: Int, to: Int) {
        val items = ui.items.toMutableList()
        if (from !in items.indices || to !in items.indices || allTracks.size != items.size) {
            return
        }

        host.config.saveCustomPlaylistSorting(playlist!!.id, PLAYER_SORT_BY_CUSTOM)
        Collections.swap(items, from, to)
        Collections.swap(allTracks, from, to)
        ui.items = items
    }

    private fun saveOrder() {
        val tracks = ArrayList(allTracks)
        ensureBackgroundThread {
            var index = 0
            tracks.forEach {
                it.orderInPlaylist = index++
                host.audioHelper.updateOrderInPlaylist(index, it.id)
            }
        }
    }

    private fun addFileToPlaylist() {
        FilePickerDialog(host, lastFilePickerPath, enforceStorageRestrictions = false) { path ->
            ensureBackgroundThread {
                lastFilePickerPath = path
                if (path.isAudioFast()) {
                    addTrackFromPath(path, true)
                } else {
                    host.toast(org.fossify.commons.R.string.invalid_file_format)
                }
            }
        }
    }

    private fun addTrackFromPath(path: String, rescanWrongPath: Boolean) {
        val mediaStoreId = host.getMediaStoreIdFromPath(path)
        if (mediaStoreId == 0L) {
            if (rescanWrongPath) {
                host.rescanPaths(arrayListOf(path)) {
                    addTrackFromPath(path, false)
                }
            } else {
                host.toast(org.fossify.commons.R.string.unknown_error_occurred)
            }
        } else {
            var track = host.audioHelper.getTrack(mediaStoreId)
            if (track == null) {
                track = RoomHelper(host).getTrackFromPath(path)
            }

            if (track != null) {
                track.id = 0
                track.playListId = playlist!!.id
                host.audioHelper.insertTracks(listOf(track))
                refreshPlaylist()
            }
        }
    }

    private fun addFolderToPlaylist() {
        FilePickerDialog(host, pickFile = false, enforceStorageRestrictions = false) {
            ensureBackgroundThread {
                host.getFolderTracks(it, true) { tracks ->
                    tracks.forEach { track ->
                        track.playListId = playlist!!.id
                    }

                    host.audioHelper.insertTracks(tracks)
                    refreshPlaylist()
                }
            }
        }
    }

    private fun refreshPlaylist() {
        EventBus.getDefault().post(Events.PlaylistsUpdated())

        val newTracks = host.audioHelper.getPlaylistTracks(playlist!!.id)
        host.runOnUiThread {
            allTracks = newTracks
            rebuildItems()
        }
    }

    private fun onItemClick(item: ArtistItem) {
        if (selectionMode != null) {
            toggleSelection(item)
            return
        }

        if (item is ArtistItem.TrackEntry) {
            playTrack(item.track)
        }
    }

    private fun playTrack(track: Track) {
        val tracks = displayedTracks()
        host.handleNotificationPermission { granted ->
            if (granted) {
                val startIndex = tracks.indexOf(track)
                host.prepareAndPlay(tracks, startIndex.coerceAtLeast(0))
            } else {
                PermissionRequiredDialog(host, org.fossify.commons.R.string.allow_notifications_music_player, { host.openNotificationSettings() })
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
                val menuId = if (sourceType == TYPE_ALBUM) R.menu.cab_tracks_header else R.menu.cab_tracks
                host.menuInflater.inflate(menuId, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.findItem(R.id.cab_remove_from_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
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
                    R.id.cab_remove_from_playlist -> removeFromPlaylist()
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
    }

    private fun selectedTracks(): List<Track> {
        return ui.items
            .filterIsInstance<ArtistItem.TrackEntry>()
            .filter { entry -> entry.selectionKey()?.let { key -> ui.selected.contains(key) } == true }
            .map { it.track }
    }

    private fun shouldShowPlayNext(): Boolean {
        val tracks = selectedTracks()
        if (tracks.size != 1) {
            return false
        }

        val currentMedia = PlaybackService.currentMediaItem ?: return false
        return !currentMedia.isSameMedia(tracks.first())
    }

    private fun shouldShowRename(): Boolean {
        val tracks = selectedTracks()
        if (tracks.size != 1) {
            return false
        }

        val track = tracks.first()
        return !track.path.startsWith("content://") && tagHelper.isEditTagSupported(track)
    }

    private fun selectAll() {
        ui.selected = ui.items.mapNotNull { it.selectionKey() }.toSet()
        val selectable = ui.selected.size
        selectionMode?.title = "$selectable / $selectable"
        selectionMode?.invalidate()
    }

    private fun addToQueue() {
        host.addTracksToQueue(selectedTracks()) { finishSelection() }
    }

    private fun addToPlaylist() {
        host.addTracksToPlaylist(selectedTracks()) { finishSelection() }
    }

    private fun playNext() {
        selectedTracks().firstOrNull()?.let { track ->
            host.playNextInQueue(track) { finishSelection() }
        }
    }

    private fun share() {
        val tracks = selectedTracks()
        ensureBackgroundThread {
            host.shareFiles(tracks)
        }
    }

    private fun showProperties() {
        val tracks = selectedTracks()
        if (tracks.isNotEmpty()) {
            host.showTrackProperties(tracks)
        }
    }

    private fun rename() {
        val track = selectedTracks().firstOrNull() ?: return
        EditDialog(host, track) { updated ->
            val index = allTracks.indexOfFirst { it.mediaStoreId == updated.mediaStoreId }
            if (index != -1) {
                allTracks[index] = updated
                rebuildItems()
            }

            host.refreshQueueAndTracks(updated)
        }
    }

    private fun removeFromPlaylist() {
        val playlist = playlist ?: return
        val selected = selectedTracks()
        ensureBackgroundThread {
            val mediaIds = selected.map { it.mediaStoreId }
            host.audioHelper.removeTracksFromPlaylist(playlist.id, mediaIds)
            // this is to make sure these tracks aren't automatically re-added to the 'All tracks' playlist on rescan
            val removedTrackIds = selected.filter { it.playListId == ALL_TRACKS_PLAYLIST_ID }.map { it.mediaStoreId.toString() }
            if (removedTrackIds.isNotEmpty()) {
                val config = host.config
                config.tracksRemovedFromAllTracksPlaylist = config.tracksRemovedFromAllTracksPlaylist.apply {
                    addAll(removedTrackIds)
                }
            }

            EventBus.getDefault().post(Events.PlaylistsUpdated())
            host.runOnUiThread {
                val ids = mediaIds.toSet()
                allTracks.removeAll { ids.contains(it.mediaStoreId) }
                rebuildItems()
            }
        }
    }

    private fun askDelete() {
        ConfirmationDialog(host) {
            val selected = selectedTracks()
            ensureBackgroundThread {
                host.deleteTracks(selected) {
                    host.runOnUiThread {
                        val ids = selected.map { it.mediaStoreId }.toSet()
                        allTracks.removeAll { ids.contains(it.mediaStoreId) }
                        rebuildItems()
                    }
                }
            }
        }
    }

    private fun tryExportPlaylist() {
        if (isQPlus()) {
            ExportPlaylistDialog(host, host.config.lastExportPath, true) { file ->
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = MIME_TYPE_M3U
                    putExtra(Intent.EXTRA_TITLE, file.name)
                    addCategory(Intent.CATEGORY_OPENABLE)
                }

                try {
                    host.startActivityForResult(intent, PICK_EXPORT_FILE_INTENT)
                } catch (e: ActivityNotFoundException) {
                    host.toast(org.fossify.commons.R.string.system_service_disabled, Toast.LENGTH_LONG)
                } catch (e: Exception) {
                    host.showErrorToast(e)
                }
            }
        } else {
            host.handlePermission(getPermissionToRequest()) { granted ->
                if (granted) {
                    ExportPlaylistDialog(host, host.config.lastExportPath, false) { file ->
                        host.getFileOutputStream(file.toFileDirItem(host), true) { outputStream ->
                            exportPlaylistTo(outputStream)
                        }
                    }
                }
            }
        }
    }

    private fun exportPlaylistTo(outputStream: OutputStream?) {
        val tracks = displayedTracks()
        if (tracks.isEmpty()) {
            host.toast(org.fossify.commons.R.string.no_entries_for_exporting)
            return
        }

        M3uExporter(host).exportPlaylist(outputStream, ArrayList(tracks)) { result ->
            host.toast(
                when (result) {
                    ExportResult.EXPORT_OK -> org.fossify.commons.R.string.exporting_successful
                    ExportResult.EXPORT_PARTIAL -> org.fossify.commons.R.string.exporting_some_entries_failed
                    else -> org.fossify.commons.R.string.exporting_failed
                }
            )
        }
    }
}
