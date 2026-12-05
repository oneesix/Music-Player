package org.fossify.musicplayer

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import org.fossify.commons.extensions.checkUseEnglish
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AikuLog
import org.fossify.musicplayer.helpers.AikuStyle
import org.fossify.musicplayer.helpers.SimpleMediaController

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AikuLog.save(this, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
        migrateAikuShapes()
        checkUseEnglish()
        initController()
    }

    /** Squircle, Tall pill and Tile are gone, so anyone who had one saved goes back to Cube, once. */
    private fun migrateAikuShapes() {
        try {
            val settings = config
            if (settings.getAikuValue(AikuStyle.KEY_SHAPE_FIX, 0) == 1) {
                return
            }
            listOf(AikuStyle.KEY_SHAPE, AikuStyle.key(AikuStyle.KEY_SHAPE, true)).forEach {
                if (settings.getAikuValue(it, 0) > 3) {
                    settings.setAikuValue(it, 0)
                }
            }
            settings.setAikuValue(AikuStyle.KEY_SHAPE_FIX, 1)
        } catch (t: Throwable) {
            AikuLog.save(this, t)
        }
    }

    private fun initController() {
        SimpleMediaController.getInstance(applicationContext).createControllerAsync()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    SimpleMediaController.destroyInstance()
                }
            }
        )
    }
}
