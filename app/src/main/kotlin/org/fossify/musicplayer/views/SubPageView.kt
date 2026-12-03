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

    abstract fun showMore(anchor: View)

    open fun toggleSearch() {}

    abstract fun setBottomInset(px: Int)

    abstract fun applyStyle(style: BarStyle)

    open fun refresh() {}

    open fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}
}
