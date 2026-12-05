package org.fossify.musicplayer.helpers

/** One button, or one group of buttons, of the bottom bar, and the side of the bar it sits on. */
class BarUnit(val items: List<String>, val pos: Int)

/**
 * Where the bottom bar buttons are and which of them are joined in one group.
 * Saved as text, for example "aiku|0;more|0;home+library+search|2" (pos 0 = left, 1 = middle, 2 = right).
 */
object BarLayout {
    const val LEFT = 0
    const val CENTER = 1
    const val RIGHT = 2
    const val AIKU = "aiku"
    const val MAX_GROUP = 4
    const val DEFAULT = "aiku|0;more|0;home+library+search|2"

    val ORDER = listOf(AIKU, BarIcons.MORE, BarIcons.HOME, BarIcons.LIBRARY, BarIcons.SEARCH)

    private fun orderOf(id: String) = ORDER.indexOf(id)

    fun sorted(units: List<BarUnit>): List<BarUnit> {
        return units.map { BarUnit(it.items.sortedBy(::orderOf), it.pos) }.sortedBy { orderOf(it.items.first()) }
    }

    private fun read(raw: String): List<BarUnit> {
        return raw.split(";").map { part ->
            val pieces = part.split("|")
            BarUnit(pieces[0].split("+"), pieces[1].toInt())
        }
    }

    fun parse(raw: String?): List<BarUnit> {
        val parsed = try {
            read(raw ?: DEFAULT)
        } catch (e: Exception) {
            null
        }

        val valid = parsed != null &&
            parsed.flatMap { it.items }.sortedBy(::orderOf) == ORDER &&
            parsed.all { unit ->
                unit.pos in LEFT..RIGHT &&
                    unit.items.size <= MAX_GROUP &&
                    (unit.items.size == 1 || AIKU !in unit.items)
            }

        return sorted(if (valid) parsed!! else read(DEFAULT))
    }

    fun serialize(units: List<BarUnit>): String {
        return sorted(units).joinToString(";") { "${it.items.joinToString("+")}|${it.pos}" }
    }
}
