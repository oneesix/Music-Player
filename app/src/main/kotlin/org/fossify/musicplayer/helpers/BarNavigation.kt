package org.fossify.musicplayer.helpers

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.PopupMenu
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.EqualizerActivity
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SettingsActivity
import org.fossify.musicplayer.activities.SimpleMusicActivity
import org.fossify.musicplayer.databinding.ViewBottomBarsBinding
import org.fossify.musicplayer.extensions.getVisibleTabs

const val EXTRA_NAV = "bar_nav"
const val EXTRA_TAB = "bar_tab"

/**
 * Opens the main screen on the given bottom bar page and closes the pages above it.
 */
fun Activity.openMainNav(nav: Int, tab: Int = -1) {
    val intent = Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(EXTRA_NAV, nav)
        if (tab >= 0) {
            putExtra(EXTRA_TAB, tab)
        }
    }
    startActivity(intent)
}

fun Context.barTabLabel(tab: Int): String {
    val stringId = when (tab) {
        TAB_PLAYLISTS -> R.string.playlists
        TAB_FOLDERS -> R.string.folders
        TAB_ARTISTS -> R.string.artists
        TAB_ALBUMS -> R.string.albums
        TAB_GENRES -> R.string.genres
        else -> R.string.tracks
    }

    return getString(stringId)
}

private fun Activity.mainMenuTitle(itemId: Int): String {
    val menu = PopupMenu(this, View(this)).menu
    menuInflater.inflate(R.menu.menu_main, menu)
    return menu.findItem(itemId).title.toString()
}

/**
 * Equalizer and Settings entries that every page shows in its 3 dots menu.
 */
fun Activity.commonBarMenuItems(): List<Pair<String, () -> Unit>> {
    return listOf(
        mainMenuTitle(R.id.equalizer) to {
            startActivity(Intent(applicationContext, EqualizerActivity::class.java))
        },
        mainMenuTitle(R.id.settings) to {
            startActivity(Intent(applicationContext, SettingsActivity::class.java))
        },
    )
}

/**
 * Connects the two bottom bars to a page that is opened from the main screen
 * (album, artist, folder, playlist and genre pages).
 */
class SubPageBars(
    private val activity: SimpleMusicActivity,
    private val bars: ViewBottomBarsBinding,
    private val list: RecyclerView,
    private val onBack: () -> Unit,
    private val onMore: (View) -> Unit,
    private val onSearch: (() -> Unit)? = null,
) {
    private var topInset = 0
    private var lastBarsHeight = -1

    fun setup() {
        bars.barBack.setOnClickListener { onBack() }
        bars.barMore.setOnClickListener { onMore(it) }
        bars.navHome.setOnClickListener { activity.openMainNav(NAV_HOME) }
        bars.navLibrary.setOnClickListener { activity.openMainNav(NAV_LIBRARY) }
        bars.navLibrary.setOnLongClickListener {
            showTabsMenu(it)
            true
        }
        bars.navSearch.setOnClickListener {
            val searchAction = onSearch
            if (searchAction != null) {
                searchAction()
            } else {
                activity.openMainNav(NAV_SEARCH)
            }
        }

        bars.currentTrackBar.root.setNextClickListener {
            activity.withPlayer {
                seekToNext()
            }
        }

        bars.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height != lastBarsHeight) {
                lastBarsHeight = height
                updateInsets()
            }
        }
    }

    fun applyStyle(selectedNav: Int? = null, searchField: EditText? = null) {
        val style = BarStyle.from(activity)
        bars.applyBarStyle(style, selectedNav)

        searchField?.let {
            val textColor = activity.getProperTextColor()
            it.setTextColor(textColor)
            it.setHintTextColor(textColor.adjustAlpha(0.6f))
            it.background = style.backgroundDrawable(activity)
        }

        bars.root.post { updateInsets() }
    }

    fun setTopInset(px: Int) {
        topInset = px
        updateInsets()
    }

    private fun updateInsets() {
        val params = bars.root.layoutParams as? ViewGroup.MarginLayoutParams
        val bottomInset = bars.root.height + (params?.bottomMargin ?: 0)
        list.clipToPadding = false
        list.setPadding(list.paddingLeft, topInset, list.paddingRight, bottomInset)
    }

    private fun showTabsMenu(anchor: View) {
        val items = activity.getVisibleTabs().mapIndexed { index, tab ->
            activity.barTabLabel(tab) to {
                activity.openMainNav(NAV_LIBRARY, index)
            }
        }

        activity.showBarMenu(anchor, items)
    }
}
