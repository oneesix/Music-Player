package org.fossify.musicplayer.helpers

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Automix's two ONNX models (Beat This! for beats and downbeats, open-unmix for the vocal mask).
 * They are fetched once, the first time Automix is turned on, instead of riding in the APK.
 * Each file is checked against a pinned size and SHA-256 before it is kept.
 *
 * Ported from the way BitChord handles the same two models.
 */
object AutomixModels {

    class Model(val fileName: String, val bytes: Long, val sha256: String)

    // Hosted on BitChord's release page for now. Point this at your own release to be independent of it:
    // attach both files there as "model_<file name>".
    private const val RELEASE_URL =
        "https://github.com/kushagrasinghx/BitChord/releases/latest/download/model_"

    val BEAT = Model(
        "beat_this_final0_q8.onnx",
        23_138_816L,
        "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd"
    )
    val VOCALS = Model(
        "vocals_umxhq_int8.onnx",
        9_054_206L,
        "a2be987b55a29bc149d3a6ae99b08175d81f85ee292a8ea21f96c3a473bc94cb"
    )
    private val ALL = listOf(BEAT, VOCALS)

    val totalBytes: Long = ALL.sumOf { it.bytes }

    sealed interface State {
        object Missing : State
        class Downloading(val percent: Int) : State
        object Ready : State
        object Failed : State
    }

    @Volatile
    var state: State = State.Missing
        private set

    @Volatile
    private var downloading = false

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<(State) -> Unit>()

    /** Listeners are always called on the main thread. */
    fun addListener(listener: (State) -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: (State) -> Unit) {
        listeners.remove(listener)
    }

    fun modelFile(context: Context, model: Model): File =
        File(File(context.filesDir, "automix").apply { mkdirs() }, model.fileName)

    fun isReady(context: Context): Boolean = ALL.all {
        val file = modelFile(context, it)
        file.isFile && file.length() == it.bytes
    }

    /** Re-reads what is on disk. A download in progress keeps its own state. */
    fun refresh(context: Context) {
        if (downloading) return
        publish(if (isReady(context)) State.Ready else State.Missing)
    }

    fun delete(context: Context) {
        ALL.forEach {
            val file = modelFile(context, it)
            file.delete()
            File(file.path + ".part").delete()
        }
        refresh(context)
    }

    fun download(context: Context) {
        val app = context.applicationContext
        if (downloading) return
        if (isReady(app)) {
            publish(State.Ready)
            return
        }
        downloading = true
        publish(State.Downloading(0))
        Thread {
            val ok = try {
                fetchAll(app)
                true
            } catch (e: Exception) {
                false
            }
            downloading = false
            if (!ok) {
                ALL.forEach { File(modelFile(app, it).path + ".part").delete() }
            }
            publish(if (ok && isReady(app)) State.Ready else State.Failed)
        }.start()
    }

    private fun fetchAll(context: Context) {
        var done = 0L
        var lastPercent = -1
        for (model in ALL) {
            val target = modelFile(context, model)
            if (target.isFile && target.length() == model.bytes) {
                done += model.bytes
                continue
            }
            val part = File(target.path + ".part")
            val connection = URL(RELEASE_URL + model.fileName).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.instanceFollowRedirects = true
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("HTTP ${connection.responseCode}")
                }
                val digest = MessageDigest.getInstance("SHA-256")
                connection.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = input.read(buffer)
                        while (read >= 0) {
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            val percent = (done * 100 / totalBytes).toInt().coerceIn(0, 99)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                publish(State.Downloading(percent))
                            }
                            read = input.read(buffer)
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (part.length() != model.bytes || hash != model.sha256) {
                    throw IOException("Checksum mismatch for ${model.fileName}")
                }
                target.delete()
                if (!part.renameTo(target)) throw IOException("Could not save ${model.fileName}")
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun publish(newState: State) {
        state = newState
        main.post { listeners.forEach { it(newState) } }
    }
}
