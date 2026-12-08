package org.fossify.musicplayer.helpers

/** LRC goes through [LrcParser]; TTML and YRC reuse the AMLL parsers and keep their word times. */
object TimedLyrics {
    fun parse(text: String): List<LrcLine> {
        if (LrcParser.looksLikeLrc(text)) return LrcParser.parse(text)
        val document = LyricsReader.toDocument(text) ?: return emptyList()
        // Backing vocals are left out for now: only one line can be active.
        return document.lines.filter { !it.isBackground }.mapNotNull { line ->
            val builder = StringBuilder()
            val spans = ArrayList<WordSpan>()
            line.words.forEach { word ->
                val start = builder.length
                builder.append(word.text)
                val lead = word.text.length - word.text.trimStart().length
                val trimmed = word.text.trim()
                if (trimmed.isNotEmpty()) {
                    spans.add(WordSpan(start + lead, start + lead + trimmed.length, word.startTimeMs, word.endTimeMs))
                }
            }
            val shown = if (builder.isEmpty()) line.mainText else builder.toString()
            if (shown.isBlank()) return@mapNotNull null
            // One word for a whole line means the source has no real word timing.
            val timed = if (line.words.size > 1) spans else emptyList()
            LrcLine(spans.firstOrNull()?.from ?: line.startTimeMs, shown, timed)
        }.sortedBy { it.timeMs }
    }
}
