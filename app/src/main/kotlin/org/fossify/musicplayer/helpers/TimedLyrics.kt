package org.fossify.musicplayer.helpers

import org.fossify.musicplayer.helpers.spica.AmllParser
import org.fossify.musicplayer.helpers.spica.LyricItem
import org.fossify.musicplayer.helpers.spica.YrcParser
import org.fossify.musicplayer.helpers.spica.getSentenceContent
import org.fossify.musicplayer.helpers.spica.LrcParser as SpicaLrcParser

/** Turns TTML, YRC or LRC text into the lines of the plain lyrics view, using the SPICaMusic parsers. */
object TimedLyrics {
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val leadingTags = Regex("""^\s*((?:\[\d{1,3}:\d{2}(?:\.\d{1,6})?]\s*){2,})(.*)$""")
    private val timeTag = Regex("""\[\d{1,3}:\d{2}(?:\.\d{1,6})?]""")
    private val spaces = Regex("""\s+""")

    fun parse(raw: String): List<LrcLine> {
        val text = raw.removePrefix("\uFEFF").trim()
        val ttml = AmllParser.parse(text)
        if (ttml.isNotEmpty()) return ttml.mapNotNull { toLine(it, 0L) }.sortedBy { it.timeMs }

        val yrc = if (text.lineSequence().any { it.startsWith("[") && it.contains("](") }) {
            YrcParser.parseToLyricItems(text)
        } else {
            emptyList()
        }
        if (yrc.isNotEmpty()) return yrc.mapNotNull { toLine(it, 0L) }.sortedBy { it.timeMs }

        // Kept from our old parser: [offset:] (positive = earlier) and several time tags on one line.
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val expanded = text.lines().joinToString("\n") { line ->
            val match = leadingTags.find(line) ?: return@joinToString line
            val content = match.groupValues[2]
            timeTag.findAll(match.groupValues[1]).joinToString("\n") { it.value + content }
        }
        return SpicaLrcParser.parse(expanded).mapNotNull { toLine(it, offset) }.sortedBy { it.timeMs }
    }

    private fun toLine(item: LyricItem, offset: Long): LrcLine? = when (item) {
        is LyricItem.NormalLyric -> if (item.content.isBlank()) {
            null
        } else {
            LrcLine(
                timeMs = (item.time - offset).coerceAtLeast(0L),
                text = item.content.trim(),
                translation = clean(item.translation),
                romanization = clean(item.phonetic)
            )
        }

        // Backing vocals are parsed but not shown yet.
        is LyricItem.WordsLyric -> wordsLine(item, offset)
    }

    private fun wordsLine(item: LyricItem.WordsLyric, offset: Long): LrcLine? {
        val sentence = item.getSentenceContent().trim()
        if (sentence.isEmpty()) return null
        val builder = StringBuilder()
        val spans = ArrayList<WordSpan>()
        item.words.forEach { word ->
            val clean = word.content.trim()
            if (clean.isNotEmpty()) {
                if (word.content.first().isWhitespace() && builder.isNotEmpty() && !builder.last().isWhitespace()) builder.append(' ')
                val start = builder.length
                builder.append(clean)
                spans.add(
                    WordSpan(start, builder.length, (word.startTime - offset).coerceAtLeast(0L), (word.endTime - offset).coerceAtLeast(0L))
                )
            }
            if (word.content.lastOrNull()?.isWhitespace() == true) builder.append(' ')
        }
        return LrcLine(
            timeMs = (item.startTime - offset).coerceAtLeast(0L),
            text = if (spans.isEmpty()) sentence else builder.toString().trimEnd(),
            words = if (spans.size > 1) spans else emptyList(),
            translation = clean(item.translation.firstOrNull()?.content),
            romanization = clean(item.phonetic)
        )
    }

    private fun clean(value: String?) = value?.replace(spaces, " ")?.trim()?.takeIf { it.isNotEmpty() }
}
