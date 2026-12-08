package org.fossify.musicplayer.helpers

/** One timed lyric line. [timeMs] is when the line starts, already corrected by the [offset] tag. */
data class LrcLine(
    val timeMs: Long,
    val text: String,
    val words: List<WordSpan> = emptyList(),
    val translation: String? = null,
    val romanization: String? = null
)

/**
 * Plain LRC reader (stage 1): pure Kotlin, no Android classes, nothing is drawn.
 * Handles `[mm:ss.xx]`, several time tags on one line, `[offset:+/-ms]`, a BOM and CRLF.
 * Word timing (`<mm:ss.xx>`) is stripped, tags like `[ti:]` / `[ar:]` are ignored.
 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val wordTag = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    /** True when the text has at least one `[mm:ss.xx]` tag, i.e. it is worth parsing as LRC. */
    fun looksLikeLrc(text: String) = timeTag.containsMatchIn(text)

    /** Returns lines sorted by time. Lines without a time tag are skipped. Equal times keep their order. */
    fun parse(text: String): List<LrcLine> {
        val body = text.removePrefix("\uFEFF")
        // Per the LRC convention a positive offset makes the lyrics appear sooner.
        val offset = offsetTag.find(body)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val result = ArrayList<LrcLine>()
        for (raw in body.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || !line.startsWith("[")) continue
            val times = ArrayList<Long>()
            var end = 0
            while (true) {
                val m = timeTag.matchAt(line, end) ?: break
                times.add(toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]))
                end = m.range.last + 1
            }
            if (times.isEmpty()) continue
            val content = wordTag.replace(line.substring(end), "").trim()
            for (t in times) result.add(LrcLine((t - offset).coerceAtLeast(0L), content))
        }
        return result.sortedBy { it.timeMs }
    }

    /** Index of the line that is active at [positionMs] (last line whose time is <= position), or -1 before the first. */
    fun indexAt(lines: List<LrcLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    private fun toMs(min: String, sec: String, fraction: String): Long {
        val frac = if (fraction.isEmpty()) 0L else fraction.padEnd(3, '0').toLong()
        return min.toLong() * 60_000L + sec.toLong() * 1_000L + frac
    }
}
