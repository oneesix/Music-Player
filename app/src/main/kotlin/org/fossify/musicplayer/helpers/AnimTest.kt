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

    /** Set by the settings screen for the script test (the steps you chose). */
    @Volatile
    var requestedScript = false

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

    fun startScript(activity: MainActivity) {
        if (running) {
            return
        }

        requestedScript = false
        running = true
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            val results = ArrayList<String>()
            var failed = false
            try {
                failed = !runScript(activity, results)
            } catch (e: Exception) {
                AnimProbe.end()
                results.add("TEST STOPPED: ${e.javaClass.simpleName} ${e.message}")
                failed = true
            } finally {
                AnimMonitor.stop()
                running = false
            }
            finishScript(activity, results, failed)
        }
    }

    /** Runs the steps you chose. Returns false when a step could not be done (the test stops there). */
    private suspend fun runScript(a: MainActivity, results: ArrayList<String>): Boolean {
        val script = AnimScript.steps(a)
        if (script.isEmpty()) {
            results.add("The script has no steps. Add steps in the settings first.")
            return false
        }

        AnimProbe.clear()
        WindowAnimLog.clear()
        Toast.makeText(a, "Script test starts. Do not touch the screen.", Toast.LENGTH_LONG).show()
        delay(900)

        val startError = a.animTestPrepareStart()
        if (startError != null) {
            results.add("FAILED at the starting window: $startError")
            return false
        }
        delay(1500)

        val pause = AnimScript.pauseMs(a).toLong()
        AnimMonitor.start(a)
        for ((index, step) in script.withIndex()) {
            val number = index + 1
            val label = AnimScript.label(step)
            val name = "Step $number: $label"
            val kind = step.firstOrNull()
            val value = step.drop(1).toIntOrNull() ?: 0
            val closing = kind == 'B'
            val depthBefore = a.animTestDepth()
            var follow: () -> Float = if (closing) a.animTestFollowTop() else { { 0f } }

            AnimProbe.begin(name)
            AnimMonitor.mark(name)
            val error = when (kind) {
                'A' -> a.animTestOpenArtist(value)
                'L' -> a.animTestOpenAlbum(value)
                'B' -> a.animTestBack()
                else -> "unknown step '$step'"
            }
            val expectedDepth = if (closing) depthBefore - 1 else depthBefore + 1
            val problem = error ?: if (a.animTestDepth() != expectedDepth) "the tap did not open or close a page" else null
            if (problem != null) {
                AnimProbe.end()
                AnimMonitor.pause()
                results.add("$number. $label: FAILED - $problem")
                return false
            }

            if (!closing) {
                follow = a.animTestFollowTop()
            }
            watch(name, if (closing) 0f else 1f, 3500) { follow() }
            AnimMonitor.pause()
            results.add("$number. $label: ok")

            delay(pause)
            var waited = 0
            while (a.animTestBusy() && waited < 3000) {
                delay(100)
                waited += 100
            }
        }
        return true
    }

    private fun finishScript(a: Activity, results: List<String>, failed: Boolean) {
        val steps = AnimScript.steps(a).joinToString(", ") { AnimScript.label(it) }
        val text = buildString {
            append("ANIMATION SCRIPT TEST - my app (Fossify fork)\n")
            append(if (failed) "RESULT: FAILED\n" else "RESULT: all steps done\n")
            append("Starting window: Artist page. Pause after each step: ${AnimScript.pauseMs(a)} ms\n")
            append("Script: $steps\n\n")
            results.forEach { append(it).append('\n') }
            append('\n')
            append(AnimProbe.deviceInfo(a))
            append("Curve times are in ms from the moment the step was triggered.\n\n")
            append(AnimProbe.report())
            append(AnimMonitor.report())
            append("\n---- window animation log ----\n")
            append(WindowAnimLog.dump(a))
        }
        val clipboard = a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("animation script test", text))
        val message = if (failed) "Test FAILED (see the first lines). Result copied." else "Test finished. Result copied."
        Toast.makeText(a, "$message Paste it in the chat.", Toast.LENGTH_LONG).show()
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
            delay(style.playerMs + 2000)
            AnimProbe.end()

            val opened = player?.get()
            if (opened == null || opened.isFinishing) {
                AnimProbe.note("PLAYER close skipped: the player screen was not found.")
            } else {
                AnimProbe.begin("PLAYER close")
                opened.finish()
                delay(style.playerMs + 1500)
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
