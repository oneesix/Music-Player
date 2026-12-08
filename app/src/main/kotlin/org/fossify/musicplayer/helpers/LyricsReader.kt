package org.fossify.musicplayer.helpers

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.leejlredstar.amll.compose.AmllLyricDocument
import com.leejlredstar.amll.compose.buildAmllLyricDocument
import com.leejlredstar.amll.compose.lyric.TtmlLyricParser
import org.fossify.musicplayer.models.Track
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/** Reads lyrics embedded in the audio file (ID3 USLT, Vorbis LYRICS, MP4 lyrics) and turns them into an AMLL document. */
object LyricsReader {
    private val yrcLine = Regex("""^\[\d+,\d+]\(\d+,\d+,\d+\)""", RegexOption.MULTILINE)

    fun readEmbedded(context: Context, track: Track): String? {
        val direct = File(track.path).takeIf { it.isFile && it.canRead() }
        val temp = if (direct == null) copyToCache(context, track) else null
        val file = direct ?: temp ?: return null
        return try {
            val tag = AudioFileIO.read(file).tag ?: return null
            // Some taggers store lyrics under other keys (same list as SPICaMusic).
            val others = listOf("UNSYNCEDLYRICS", "USLT").asSequence().map { key -> runCatching { tag.getFirst(key) }.getOrNull() }
            (sequenceOf(runCatching { tag.getFirst(FieldKey.LYRICS) }.getOrNull()) + others)
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .firstOrNull()
        } catch (e: Exception) {
            null
        } finally {
            temp?.delete()
        }
    }

    /** Timed lyrics only: TTML, YRC or LRC. Plain text without timestamps gives null (shown as "No lyrics"). */
    fun toDocument(text: String): AmllLyricDocument? {
        val body = text.trim()
        return try {
            val doc = when {
                body.startsWith("<") && body.contains("<tt", ignoreCase = true) ->
                    buildAmllLyricDocument(lyricMap = emptyMap(), wordLines = TtmlLyricParser.parse(body))
                yrcLine.containsMatchIn(body) ->
                    buildAmllLyricDocument(lyricMap = emptyMap(), wordLines = emptyList(), rawYrc = body)
                else ->
                    buildAmllLyricDocument(lyricMap = emptyMap(), wordLines = emptyList(), rawLrc = body)
            }
            doc.takeIf { it.lines.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    private fun copyToCache(context: Context, track: Track): File? {
        return try {
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track.mediaStoreId)
            val ext = track.path.substringAfterLast('.', "")
            val temp = File.createTempFile("lyrics", if (ext.isEmpty()) "" else ".$ext", context.cacheDir)
            context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
                ?: return null
            temp
        } catch (e: Exception) {
            null
        }
    }
}
