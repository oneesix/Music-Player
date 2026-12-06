package org.fossify.musicplayer.automix

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Keeps each track's analysis on disk so a track is only ever analysed once.
 *
 * A file is named after the track's URI and its size in bytes, so an edited or replaced file (which
 * changes size) is simply not found and gets analysed again.
 */
object AutomixAnalysisStore {

    private const val VERSION = 1

    private fun dir(context: Context) = File(context.filesDir, "automix/analysis").apply { mkdirs() }

    private fun prefix(uri: Uri): String =
        MessageDigest.getInstance("SHA-1").digest(uri.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun file(context: Context, uri: Uri, size: Long) = File(dir(context), "${prefix(uri)}_$size.json")

    /** The file's size in bytes, or -1 when it cannot be opened. */
    fun fileSize(context: Context, uri: Uri): Long =
        runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }
            .getOrNull() ?: -1L

    fun exists(context: Context, uri: Uri, size: Long): Boolean = file(context, uri, size).isFile

    fun save(context: Context, uri: Uri, size: Long, analysis: AutomixAnalysis) {
        runCatching {
            val root = JSONObject()
                .put("v", VERSION)
                .put("duration", analysis.durationSeconds)
                .put("analysed", analysis.analysedSeconds)
            analysis.featuresJson?.let { root.put("features", JSONObject(it)) }
            analysis.grid?.let { grid ->
                root.put(
                    "grid",
                    JSONObject()
                        .put("bpm", grid.bpm)
                        .put("beatInterval", grid.beatInterval)
                        .put("firstBeat", grid.firstBeat)
                        .put("confidence", grid.beatConfidence)
                        .put("beats", JSONArray(grid.beats))
                        .put("downbeats", JSONArray(grid.downbeats))
                )
            }
            // Older copies of the same track (different size) are no longer wanted.
            dir(context).listFiles { f -> f.name.startsWith(prefix(uri) + "_") }?.forEach { it.delete() }
            val target = file(context, uri, size)
            val part = File(target.path + ".part")
            part.writeText(root.toString())
            if (!part.renameTo(target)) part.delete()
        }.onFailure { AnalysisLog.warn("Could not save the analysis", it) }
    }

    fun load(context: Context, uri: Uri, size: Long): AutomixAnalysis? {
        val file = file(context, uri, size)
        if (!file.isFile) return null
        return runCatching {
            val root = JSONObject(file.readText())
            if (root.optInt("v") != VERSION) return null
            val features = root.optJSONObject("features")
            val grid = root.optJSONObject("grid")?.let { g ->
                BeatTracker.Grid(
                    beats = g.doubles("beats"),
                    downbeats = g.doubles("downbeats"),
                    bpm = g.getDouble("bpm"),
                    beatInterval = g.getDouble("beatInterval"),
                    firstBeat = g.getDouble("firstBeat"),
                    beatConfidence = g.getDouble("confidence"),
                )
            }
            AutomixAnalysis(
                durationSeconds = root.getDouble("duration"),
                analysedSeconds = root.getDouble("analysed"),
                features = features?.let { TrackFeatures.parse(it) },
                featuresJson = features?.toString(),
                grid = grid,
                tookMs = 0,
            )
        }.onFailure { AnalysisLog.warn("Could not read a saved analysis", it) }.getOrNull()
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    private fun JSONObject.doubles(name: String): List<Double> {
        val array = optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).map { array.getDouble(it) }
    }
}
