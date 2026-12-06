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
import android.content.Intent
import org.fossify.musicplayer.activities.ExcludedFoldersActivity
import org.fossify.musicplayer.databinding.FragmentFoldersBinding
import org.fossify.musicplayer.extensions.shareFiles
import org.fossify.musicplayer.helpers.TAB_FOLDERS
import org.fossify.musicplayer.models.Folder
import org.fossify.musicplayer.models.Track

// The list is drawn with Compose (see ArtistScreen). This class keeps the data, the search and the selection.
class FoldersFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    private var folders = ArrayList<Folder>()
    private val ui = ArtistUiState()
    private val binding by viewBinding(FragmentFoldersBinding::bind)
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
            activity.startActivity(Intent(activity, ExcludedFoldersActivity::class.java))
        }

        if (!contentSet) {
            contentSet = true
            ui.keyed = true
            ui.style = ArtistPageStyle.from(context)
            ui.emptyMessage = context.getString(R.string.loading_files)
            ui.bubble = { item ->
                ((item as? ArtistItem.Entity)?.payload as? Folder)?.getBubbleText(context.config.folderSorting).orEmpty()
            }
            binding.foldersCompose.setContent {
                ArtistScreen(ui, ::onItemClick, ::onItemLongClick)
            }
        }

        ensureBackgroundThread {
            val list = context.audioHelper.getAllFolders()
            activity.runOnUiThread {
                gotFolders(activity, list)
            }
        }
    }

    private fun gotFolders(activity: BaseSimpleActivity, list: ArrayList<Folder>) {
        val firstLoad = !loaded
        val changed = firstLoad || folders != list
        folders = list
        loaded = true
        ui.style = ArtistPageStyle.from(context)
        scanning = activity.mediaScanner.isScanning()
        message = if (scanning) {
            context.getString(R.string.loading_files)
        } else {
            context.getString(org.fossify.commons.R.string.no_items_found)
        }

        if (firstLoad && folders.isNotEmpty() && ui.style.animate && context.areSystemAnimationsEnabled) {
            ui.animateEntrance = true
            postDelayed({ ui.animateEntrance = false }, ui.style.totalMs)
        }

        if (changed) {
            showFolders()
        } else {
            updatePlaceholders(ui.items.size)
        }
    }

    private fun entityOf(folder: Folder): ArtistItem.Entity {
        return ArtistItem.Entity(
            key = "folder_${folder.path}",
            title = folder.title,
            subtitle = resources.getQuantityString(R.plurals.tracks_plural, folder.trackCount, folder.trackCount),
            bigPlaceholder = false,
            payload = folder
        )
    }

    private fun updatePlaceholders(shown: Int) {
        ui.emptyMessage = if (shown == 0) message else null
        ui.actionText = if (shown == 0 && context.config.excludedFolders.isNotEmpty() && !scanning) {
            context.getString(org.fossify.commons.R.string.manage_excluded_folders)
        } else {
            null
        }
    }

    private fun showFolders() {
        val query = ui.query
        val list = if (query.isEmpty()) {
            folders.toList()
        } else {
            val normalizedText = query.normalizeString()
            folders.filter { it.title.normalizeString().contains(normalizedText, true) }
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
        showFolders()
    }

    override fun onSearchClosed() {
        ui.query = ""
        showFolders()
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_FOLDERS) {
            folders.sortSafely(activity.config.folderSorting)
            showFolders()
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
        val folder = (item as? ArtistItem.Entity)?.payload as? Folder ?: return
        activity.hideKeyboard()
        (activity as MainActivity).openTracksPage(folder = folder.title)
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
                activity.menuInflater.inflate(R.menu.cab_folders, menu)
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(Color.WHITE)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    R.id.cab_exclude_folders -> excludeFolders()
                    R.id.cab_share -> share()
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

    private fun selectedFolders(): List<Folder> {
        return ui.items
            .filterIsInstance<ArtistItem.Entity>()
            .filter { ui.selected.contains(it.key) }
            .mapNotNull { it.payload as? Folder }
    }

    private fun excludeFolders() {
        selectedFolders().forEach {
            context.config.addExcludedFolder(it.path)
        }

        finishActMode()
        EventBus.getDefault().post(Events.RefreshFragments())
    }

    private fun share() {
        val activity = host as? SimpleControllerActivity ?: return
        val selected = selectedFolders()
        ensureBackgroundThread {
            val tracks = arrayListOf<Track>()
            selected.forEach {
                tracks += activity.audioHelper.getFolderTracks(it.title)
            }
            activity.shareFiles(tracks)
        }
    }
}
