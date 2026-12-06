package org.fossify.musicplayer.helpers

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.Choreographer
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.TrackActivity
import org.fossify.musicplayer.extensions.audioHelper
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * The automatic animation test (Settings - Appearance - Window animation - Run auto test).
 * It opens a page, goes back, shows a pop-up and opens the player by itself, records every frame
 * and copies the result to the clipboard. The same test exists in SPICaMusic, with the same output.
 */
object AnimTest {
    /** Set by the settings screen. MainActivity starts the test when it is in front again. */
    @Volatile
    var requested = false

    /** The open player screen, so the test can close it. */
    @Volatile
    var player: WeakReference<Activity>? = null

    private var running = false

    fun start(activity: MainActivity) {
        if (running) {
            return
        }

        requested = false
        running = true
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            try {
                run(activity)
            } catch (e: Exception) {
                AnimProbe.end()
                AnimProbe.note("TEST STOPPED: ${e.javaClass.simpleName} ${e.message}")
                finish(activity)
            } finally {
                running = false
            }
        }
    }

    private suspend fun nextFrame() = suspendCancellableCoroutine<Unit> { cont ->
        val callback = Choreographer.FrameCallback { cont.resume(Unit) }
        Choreographer.getInstance().postFrameCallback(callback)
        cont.invokeOnCancellation { Choreographer.getInstance().removeFrameCallback(callback) }
    }

    /** Reads [value] on every frame until it stays at [target] for 3 frames, or [maxMs] is over. Then the series ends. */
    private suspend fun watch(name: String, target: Float, maxMs: Long, value: () -> Float) {
        val startedAt = android.os.SystemClock.uptimeMillis()
        var still = 0
        while (android.os.SystemClock.uptimeMillis() - startedAt < maxMs) {
            nextFrame()
            val v = value()
            AnimProbe.add(name, v)
            still = if (Math.abs(v - target) < 0.002f) still + 1 else 0
            if (still >= 3) {
                break
            }
        }
        AnimProbe.end()
    }

    private suspend fun run(a: MainActivity) {
        AnimProbe.clear()
        WindowAnimLog.clear()
        Toast.makeText(a, "Animation test starts. Do not touch the screen.", Toast.LENGTH_LONG).show()
        delay(900)

        val style = WindowAnimStyle.from(a)
        if (!style.enabled) {
            AnimProbe.note("Window animation is switched OFF in settings, so most steps are not animated.")
        }

        // 1 and 2: a real page opens and goes back (the same path as the back button).
        val album = withContext(Dispatchers.IO) { a.audioHelper.getAllAlbums().firstOrNull() }
        if (album == null) {
            AnimProbe.note("PAGE steps skipped: there are no albums in the library.")
        } else {
            AnimProbe.begin("PUSH page")
            a.openTracksPage(album = album)
            watch("PUSH page", 1f, 3000) { a.animTestPageProgress() }
            delay(800)

            AnimProbe.begin("POP page")
            a.animTestGoBack()
            watch("POP page", 0f, 3000) { a.animTestPageProgress() }
            delay(800)
        }

        // 3: a pop-up opens and closes.
        AnimProbe.begin("POPUP open")
        val dialog = AlertDialog.Builder(a)
            .setTitle("Animation test")
            .setMessage("This pop-up closes by itself.")
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.show()
        dialog.applyPopupAnimation(a)
        delay(style.popupMs + 600)
        AnimProbe.end()

        AnimProbe.begin("POPUP close")
        dialog.dismiss()
        delay(style.popupMs + 600)
        AnimProbe.end()
        delay(500)

        // 4: the player opens and closes (needs a song in the queue).
        var queued = 0
        a.withPlayer { queued = if (currentMediaItem != null) 1 else 0 }
        delay(600)
        if (queued != 1) {
            AnimProbe.note("PLAYER steps skipped: there is no song in the queue. Play a song, then run the test again.")
        } else {
            AnimProbe.begin("PLAYER open")
            a.startPlayer(Intent(a, TrackActivity::class.java))
            delay(style.openMs + 2000)
            AnimProbe.end()

            val opened = player?.get()
            if (opened == null || opened.isFinishing) {
                AnimProbe.note("PLAYER close skipped: the player screen was not found.")
            } else {
                AnimProbe.begin("PLAYER close")
                opened.finish()
                delay(style.closeMs + 1500)
                AnimProbe.end()
            }
        }

        finish(a)
    }

    private fun finish(a: Activity) {
        val text = buildString {
            append("ANIMATION TEST - my app (Fossify fork)\n")
            append(AnimProbe.deviceInfo(a))
            append("Times are in ms from the moment the step was triggered.\n\n")
            append(AnimProbe.report())
            append("---- window animation log ----\n")
            append(WindowAnimLog.dump(a))
        }
        val clipboard = a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("animation test", text))
        Toast.makeText(a, "Test finished. The result is copied. Paste it in the chat.", Toast.LENGTH_LONG).show()
    }
}
