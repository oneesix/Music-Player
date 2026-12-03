package org.fossify.musicplayer.views

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.dialogs.FilePickerDialog
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isQPlus
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.adapters.TracksAdapter
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_ALBUM
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_FOLDER
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_PLAYLIST
import org.fossify.musicplayer.adapters.TracksAdapter.Companion.TYPE_TRACKS
import org.fossify.musicplayer.adapters.TracksHeaderAdapter
import org.fossify.musicplayer.databinding.ViewTracksPageBinding
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.dialogs.ExportPlaylistDialog
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getFolderTracks
import org.fossify.musicplayer.extensions.getMediaStoreIdFromPath
import org.fossify.musicplayer.helpers.*
import org.fossify.musicplayer.helpers.M3uExporter.ExportResult
import org.fossify.musicplayer.models.*
import org.greenrobot.eventbus.EventBus
import java.io.OutputStream

// Shows Playlist, Folder, Genre tracks, also Album tracks with an album header at the top.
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

    private val binding = ViewTracksPageBinding.inflate(LayoutInflater.from(host), this)
    private val sourceType = when {
        playlist != null -> TYPE_PLAYLIST
        album != null -> TYPE_ALBUM
        genre != null -> TYPE_TRACKS
        else -> TYPE_FOLDER
    }

    private var searchOpen = false
    private var tracksIgnoringSearch = ArrayList<Track>()
    private var lastFilePickerPath = ""
    private var topInset = 0
    private var bottomInset = 0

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
        get() = if (sourceType == TYPE_ALBUM) {
            (binding.tracksList.adapter as? TracksHeaderAdapter)?.items?.filterIsInstance<Track>()?.size
        } else {
            getTracksAdapter()?.items?.size
        }

    override val hasSort: Boolean
        get() = sourceType != TYPE_ALBUM

    override fun showSort() = showSortingDialog()

    init {
        setBackgroundColor(host.getProperBackgroundColor())
        refreshMenuItems()

        binding.tracksFastscroller.updateColors(host.getProperPrimaryColor())
        binding.tracksPlaceholder.setTextColor(host.getProperTextColor())
        binding.tracksPlaceholder2.setTextColor(host.getProperPrimaryColor())
        binding.tracksPlaceholder2.underlineText()
        binding.tracksPlaceholder2.setOnClickListener {
            addFolderToPlaylist()
        }

        binding.searchField.doAfterTextChanged { text ->
            if (searchOpen) {
                onSearchQueryChanged(text?.toString().orEmpty())
            }
        }

        refreshTracks()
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

        onSearchOpened()
        searchOpen = true
        binding.searchField.visibility = View.VISIBLE
        binding.searchField.requestFocus()
        host.getSystemService(InputMethodManager::class.java)
            ?.showSoftInput(binding.searchField, InputMethodManager.SHOW_IMPLICIT)
        topInset = (64 * resources.displayMetrics.density).toInt()
        applyListPadding()
        host.onSubPageStateChanged()
    }

    private fun closeSearchField() {
        host.hideKeyboard()
        searchOpen = false
        binding.searchField.setText("")
        binding.searchField.visibility = View.GONE
        onSearchClosed()
        topInset = 0
        applyListPadding()
        host.onSubPageStateChanged()
    }

    private fun applyListPadding() {
        binding.tracksList.clipToPadding = false
        binding.tracksList.setPadding(binding.tracksList.paddingLeft, topInset, binding.tracksList.paddingRight, bottomInset)
    }

    override fun setBottomInset(px: Int) {
        bottomInset = px
        applyListPadding()
    }

    override fun applyStyle(style: BarStyle) {
        setBackgroundColor(host.getProperBackgroundColor())
        val textColor = host.getProperTextColor()
        binding.searchField.setTextColor(textColor)
        binding.searchField.setHintTextColor(textColor.adjustAlpha(0.6f))
        binding.searchField.background = style.backgroundDrawable(host)
        binding.tracksPlaceholder.setTextColor(textColor)
        binding.tracksFastscroller.updateColors(host.getProperPrimaryColor())
    }

    override fun showMore(anchor: View) {
        val menu = binding.tracksToolbar.menu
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
        binding.tracksToolbar.menu.apply {
            findItem(R.id.search)?.isVisible = sourceType != TYPE_ALBUM
            findItem(R.id.sort)?.isVisible = sourceType != TYPE_ALBUM
            findItem(R.id.add_file_to_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
            findItem(R.id.add_folder_to_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
            findItem(R.id.export_playlist)?.isVisible = sourceType == TYPE_PLAYLIST
        }
    }

    private fun refreshTracks() {
        if (folder != null) {
            binding.tracksPlaceholder2.beGone()
        }

        ensureBackgroundThread {
            val tracks = ArrayList<Track>()
            val listItems = ArrayList<ListItem>()
            when (sourceType) {
                TYPE_PLAYLIST -> {
                    val playlistTracks = host.audioHelper.getPlaylistTracks(playlist!!.id)
                    host.runOnUiThread {
                        binding.tracksPlaceholder.beVisibleIf(playlistTracks.isEmpty())
                        binding.tracksPlaceholder2.beVisibleIf(playlistTracks.isEmpty())
                    }

                    tracks.addAll(playlistTracks)
                    listItems.addAll(tracks)
                }

                TYPE_ALBUM -> {
                    val albumTracks = host.audioHelper.getAlbumTracks(album!!.id)
                    tracks.addAll(albumTracks)

                    val header = AlbumHeader(album.id, album.title, album.coverArt, album.year, tracks.size, tracks.sumOf { it.duration }, album.artist)
                    listItems.add(header)
                    listItems.addAll(tracks)
                }

                TYPE_TRACKS -> {
                    val genreTracks = host.audioHelper.getGenreTracks(genre!!.id)
                    tracks.addAll(genreTracks)
                }

                else -> {
                    val folderTracks = host.audioHelper.getFolderTracks(folder.orEmpty())
                    host.runOnUiThread {
                        binding.tracksPlaceholder.beVisibleIf(folderTracks.isEmpty())
                    }

                    tracks.addAll(folderTracks)
                    listItems.addAll(tracks)
                }
            }

            host.runOnUiThread {
                if (sourceType == TYPE_ALBUM) {
                    val currAdapter = binding.tracksList.adapter
                    if (currAdapter == null) {
                        TracksHeaderAdapter(host, listItems, binding.tracksList) {
                            itemClicked(it as Track)
                        }.apply {
                            binding.tracksList.adapter = this
                        }

                        if (host.areSystemAnimationsEnabled) {
                            binding.tracksList.scheduleLayoutAnimation()
                        }
                    } else {
                        (currAdapter as TracksHeaderAdapter).updateItems(listItems)
                    }
                } else {
                    val currAdapter = binding.tracksList.adapter
                    if (currAdapter == null) {
                        TracksAdapter(
                            activity = host,
                            recyclerView = binding.tracksList,
                            sourceType = sourceType,
                            folder = folder,
                            playlist = playlist,
                            items = tracks
                        ) {
                            itemClicked(it as Track)
                        }.apply {
                            binding.tracksList.adapter = this
                        }

                        if (host.areSystemAnimationsEnabled) {
                            binding.tracksList.scheduleLayoutAnimation()
                        }
                    } else {
                        (currAdapter as TracksAdapter).updateItems(tracks)
                    }
                }
            }
        }
    }

    private fun getTracksAdapter() = binding.tracksList.adapter as? TracksAdapter

    private fun showSortingDialog() {
        ChangeSortingDialog(host, ACTIVITY_PLAYLIST_FOLDER, playlist, folder) {
            val adapter = getTracksAdapter() ?: return@ChangeSortingDialog
            val tracks = adapter.items
            val sorting = when (sourceType) {
                TYPE_PLAYLIST -> host.config.getProperPlaylistSorting(playlist?.id ?: -1)
                TYPE_TRACKS -> host.config.trackSorting
                else -> host.config.getProperFolderSorting(folder ?: "")
            }

            tracks.sortSafely(sorting)
            adapter.updateItems(tracks, forceUpdate = true)

            if (sourceType == TYPE_TRACKS) {
                EventBus.getDefault().post(Events.RefreshTracks())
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

    private fun onSearchOpened() {
        tracksIgnoringSearch = getTracksAdapter()?.items ?: return
    }

    private fun onSearchClosed() {
        getTracksAdapter()?.updateItems(tracksIgnoringSearch)
        binding.tracksPlaceholder.beGoneIf(tracksIgnoringSearch.isNotEmpty())
    }

    private fun onSearchQueryChanged(text: String) {
        val normalizedText = text.normalizeString()
        val filtered = tracksIgnoringSearch.filter {
            it.title.normalizeString().contains(normalizedText, true)
                || ("${it.artist} - ${it.album}").normalizeString().contains(text, true)
        }.toMutableList() as ArrayList<Track>
        getTracksAdapter()?.updateItems(filtered, text)
        binding.tracksPlaceholder.beGoneIf(filtered.isNotEmpty())
    }

    private fun refreshPlaylist() {
        EventBus.getDefault().post(Events.PlaylistsUpdated())

        val newTracks = host.audioHelper.getPlaylistTracks(playlist!!.id)
        host.runOnUiThread {
            getTracksAdapter()?.updateItems(newTracks)
            binding.tracksPlaceholder.beVisibleIf(newTracks.isEmpty())
            binding.tracksPlaceholder2.beVisibleIf(newTracks.isEmpty())
        }
    }

    private fun itemClicked(track: Track) {
        val tracks = when (sourceType) {
            TYPE_ALBUM -> (binding.tracksList.adapter as? TracksHeaderAdapter)?.items?.filterIsInstance<Track>()
            else -> getTracksAdapter()?.items
        } ?: ArrayList()

        host.handleNotificationPermission { granted ->
            if (granted) {
                val startIndex = tracks.indexOf(track)
                host.prepareAndPlay(tracks, startIndex)
            } else {
                PermissionRequiredDialog(host, org.fossify.commons.R.string.allow_notifications_music_player, { host.openNotificationSettings() })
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
        val tracks = getTracksAdapter()?.items
        if (tracks.isNullOrEmpty()) {
            host.toast(org.fossify.commons.R.string.no_entries_for_exporting)
            return
        }

        M3uExporter(host).exportPlaylist(outputStream, tracks) { result ->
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
