package org.fossify.musicplayer.activities

import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.musicplayer.R
import org.fossify.musicplayer.helpers.applyAppFontToTree
import org.fossify.musicplayer.helpers.REPOSITORY_NAME
import org.fossify.musicplayer.helpers.WindowAnim

open class SimpleActivity : BaseSimpleActivity() {
    private var fontEpoch = 0
    private var fontWalkerAdded = false

    override fun onResume() {
        super.onResume()
        // A new round, so a font changed in the settings reaches every text again.
        fontEpoch++
        if (!fontWalkerAdded) {
            fontWalkerAdded = true
            // New texts (list rows, pages, bars) get the app font when they are laid out.
            window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
                applyAppFontToTree(window.decorView, fontEpoch)
            }
        }
        applyAppFontToTree(window.decorView, fontEpoch)
        // A window that was closed on top of this one can leave it shrunk or blurred.
        WindowAnim.clearEffects(this)
    }

    override fun onPause() {
        super.onPause()
        WindowAnim.notePaused(this)
    }

    override fun getAppIconIDs() = arrayListOf(
        R.mipmap.ic_launcher_red,
        R.mipmap.ic_launcher_pink,
        R.mipmap.ic_launcher_purple,
        R.mipmap.ic_launcher_deep_purple,
        R.mipmap.ic_launcher_indigo,
        R.mipmap.ic_launcher_blue,
        R.mipmap.ic_launcher_light_blue,
        R.mipmap.ic_launcher_cyan,
        R.mipmap.ic_launcher_teal,
        R.mipmap.ic_launcher,
        R.mipmap.ic_launcher_light_green,
        R.mipmap.ic_launcher_lime,
        R.mipmap.ic_launcher_yellow,
        R.mipmap.ic_launcher_amber,
        R.mipmap.ic_launcher_orange,
        R.mipmap.ic_launcher_deep_orange,
        R.mipmap.ic_launcher_brown,
        R.mipmap.ic_launcher_blue_grey,
        R.mipmap.ic_launcher_grey_black
    )

    override fun getAppLauncherName() = getString(R.string.app_launcher_name)

    override fun getRepositoryName() = REPOSITORY_NAME
}
