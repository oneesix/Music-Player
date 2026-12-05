package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config

/**
 * The words Aiku says when it is tapped as the play/pause button in the player: one list for play and
 * one for pause. The user can add, remove and paste words in Settings - Feature - Aiku space.
 */
object AikuVocab {
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val MAX_LEN = 30

    private val last = HashMap<String, String>()

    /** One clean word or short phrase, or null when the line is empty or too long. */
    fun clean(raw: String): String? {
        val text = raw.trim()
            .replace(Regex("^(?:[-*\u2022]|\\d+[.)])\\s*"), "")
            .trim()
            .trim('"', '\u201C', '\u201D', '\'')
            .trim()
        return text.takeIf { it.isNotEmpty() && it.length <= MAX_LEN }
    }

    fun add(context: Context, kind: String, raw: String): Boolean {
        val word = clean(raw) ?: return false
        val list = context.config.getAikuVocab(kind).toMutableList()
        if (list.any { it.equals(word, ignoreCase = true) }) {
            return false
        }
        list.add(word)
        context.config.setAikuVocab(kind, list)
        return true
    }

    /** Adds every line of [text] to [startKind]. A line that says PLAY or PAUSE switches the list. Returns how many were added. */
    fun import(context: Context, text: String, startKind: String): Int {
        var kind = startKind
        var added = 0
        text.lines().forEach { line ->
            when (line.trim().trimEnd(':', '\uFF1A').lowercase()) {
                PLAY -> kind = PLAY
                PAUSE -> kind = PAUSE
                else -> if (add(context, kind, line)) {
                    added++
                }
            }
        }
        return added
    }

    /** A random word of the list, never the same one twice in a row. An empty list says Play or Pause. */
    fun pick(context: Context, kind: String): String {
        val words = context.config.getAikuVocab(kind).ifEmpty {
            listOf(context.getString(if (kind == PLAY) R.string.ai_default_play else R.string.ai_default_pause))
        }
        val pool = words.filter { it != last[kind] }.ifEmpty { words }
        return pool.random().also { last[kind] = it }
    }
}
