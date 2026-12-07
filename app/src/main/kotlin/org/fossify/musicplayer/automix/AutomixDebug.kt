package org.fossify.musicplayer.automix

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.net.Uri
import android.os.Build
import org.fossify.musicplayer.helpers.AutomixModels

/** Collects what is worth knowing about a failed analysis, as text that can be copied and pasted. */
object AutomixDebug {

    /** Adds what Android itself says about [uri] to the log: type, size, tracks and available decoders. */
    fun describe(context: Context, uri: Uri) {
        val resolver = context.contentResolver
        AnalysisLog.note("File: $uri, type ${runCatching { resolver.getType(uri) }.getOrNull()}")
        runCatching { resolver.openFileDescriptor(uri, "r")?.use { AnalysisLog.note("File size: ${it.statSize} bytes") } }
            .onFailure { AnalysisLog.warn("Cannot open the file", it) }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            AnalysisLog.note("Extractor sees ${extractor.trackCount} track(s)")
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                AnalysisLog.note("Track $index: $format, decoder ${codecs.findDecoderForFormat(format) ?: "NONE"}")
            }
        } catch (error: Exception) {
            AnalysisLog.warn("The extractor cannot read this file from its URI", error)
        } finally {
            runCatching { extractor.release() }
        }
    }

    /** Everything needed to understand a run: the device, what is installed, and the step-by-step log. */
    fun report(context: Context): String = buildString {
        appendLine("Automix debug")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("Native library loaded: ${NativeAnalysisLibrary.available}")
        appendLine("Models downloaded: ${AutomixModels.isReady(context)}")
        appendLine()
        appendLine("Handover decisions (kept between runs, newest last):")
        appendLine(AnalysisLog.dumpDecisions().ifEmpty { "(none yet)" })
        appendLine()
        appendLine("Step log:")
        append(AnalysisLog.dump())
    }
}
