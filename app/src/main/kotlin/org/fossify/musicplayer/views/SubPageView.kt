package org.fossify.musicplayer.views

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RelativeLayout
import org.fossify.musicplayer.helpers.BarStyle

/**
 * A page (album, artist, folder, playlist, genre) shown inside the main screen,
 * above the library, so the bottom bars never get replaced.
 */
abstract class SubPageView(context: Context) : RelativeLayout(context) {
    /** True when the search button of the bar should search inside this page. */
    open val handlesSearch = false

    /** True while this page shows its own search field. */
    open val isSearchActive = false

    /** Return true if the back press was used up by the page (for example closing search). */
    open fun consumeBack(): Boolean = false

    /** Calls [onReady] once the first content of the page is in place. Pages with nothing to load call it at once. */
    open fun whenContentReady(onReady: () -> Unit) {
        onReady()
    }

    /** Text shown in the middle of the top bar. */
    open val title: String = ""

    /** Number shown in the right circle of the top bar, or null to hide it. */
    open val itemCount: Int? = null

    /** True when the sort button of the top bar works on this page. */
    open val hasSort = false

    open fun showSort() {}

    /** Called with the text of the top bar search field while this page is searching. */
    open fun onSearchQuery(text: String) {}

    abstract fun showMore(anchor: View)

    open fun toggleSearch() {}

    /** Space at the top that the top glass covers, so the list can scroll behind it. */
    open fun setTopInset(px: Int) {}

    abstract fun setBottomInset(px: Int)

    abstract fun applyStyle(style: BarStyle)

    open fun refresh() {}

    open fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}
}
