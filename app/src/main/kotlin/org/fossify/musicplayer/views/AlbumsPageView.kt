package org.fossify.musicplayer.views

import org.fossify.musicplayer.helpers.runAfterTransition
import android.view.LayoutInflater
import android.view.View
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.adapters.AlbumsTracksAdapter
import org.fossify.musicplayer.databinding.ViewAlbumsPageBinding
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.helpers.BarStyle
import org.fossify.musicplayer.helpers.commonBarMenuItems
import org.fossify.musicplayer.helpers.showBarMenu
import org.fossify.musicplayer.models.*

// Artists -> Albums -> Tracks (the albums and tracks of one artist)
class AlbumsPageView(
    private val host: MainActivity,
    private val artist: Artist,
) : SubPageView(host) {

    private val binding = ViewAlbumsPageBinding.inflate(LayoutInflater.from(host), this)
    private var topInset = 0
    private var bottomInset = 0
    private var trackCount: Int? = null

    override val title: String
        get() = artist.title

    override val itemCount: Int?
        get() = trackCount

    init {
        setBackgroundColor(host.getProperBackgroundColor())
        binding.albumsFastscroller.updateColors(host.getProperPrimaryColor())
        loadItems()
    }

    private fun loadItems() {
        ensureBackgroundThread {
            val albums = host.audioHelper.getArtistAlbums(artist.id)
            val listItems = ArrayList<ListItem>()
            val albumsSectionLabel = resources.getQuantityString(R.plurals.albums_plural, albums.size, albums.size)
            listItems.add(AlbumSection(albumsSectionLabel))
            listItems.addAll(albums)

            val albumTracks = host.audioHelper.getAlbumTracks(albums)
            val trackFullDuration = albumTracks.sumOf { it.duration }
            trackCount = albumTracks.size

            var tracksSectionLabel = resources.getQuantityString(R.plurals.tracks_plural, albumTracks.size, albumTracks.size)
            tracksSectionLabel += " • ${trackFullDuration.getFormattedDuration(true)}"
            listItems.add(AlbumSection(tracksSectionLabel))
            listItems.addAll(albumTracks)

            host.runAfterTransition {
                AlbumsTracksAdapter(host, listItems, binding.albumsList) {
                    host.hideKeyboard()
                    if (it is Album) {
                        host.openTracksPage(album = it)
                    } else {
                        host.handleNotificationPermission { granted ->
                            if (granted) {
                                val startIndex = albumTracks.indexOf(it as Track)
                                host.prepareAndPlay(albumTracks, startIndex)
                            } else {
                                PermissionRequiredDialog(
                                    host,
                                    org.fossify.commons.R.string.allow_notifications_music_player,
                                    { host.openNotificationSettings() }
                                )
                            }
                        }
                    }
                }.apply {
                    binding.albumsList.adapter = this
                }

                if (host.areSystemAnimationsEnabled) {
                    binding.albumsList.scheduleLayoutAnimation()
                }
            }
        }
    }

    override fun showMore(anchor: View) {
        host.showBarMenu(anchor, host.commonBarMenuItems())
    }

    override fun setTopInset(px: Int) {
        topInset = px
        applyListPadding()
    }

    override fun setBottomInset(px: Int) {
        bottomInset = px
        applyListPadding()
    }

    private fun applyListPadding() {
        binding.albumsList.clipToPadding = false
        binding.albumsList.setPadding(binding.albumsList.paddingLeft, topInset, binding.albumsList.paddingRight, bottomInset)
    }

    override fun applyStyle(style: BarStyle) {
        setBackgroundColor(host.getProperBackgroundColor())
        binding.albumsFastscroller.updateColors(host.getProperPrimaryColor())
    }
}
