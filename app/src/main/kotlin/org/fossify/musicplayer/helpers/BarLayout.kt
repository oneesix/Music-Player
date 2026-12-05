package org.fossify.musicplayer.helpers

/** One button, one group of buttons, or one flexible space of the bottom bar. */
class BarUnit(val items: List<String>)

/**
 * The order of the bottom bar buttons, from left to right, and which of them are joined in one group.
 * Saved as text, for example "aiku;more;space;space;home+library+search".
 * A space pushes the buttons next to it apart.
 */
object BarLayout {
    const val AIKU = "aiku"
    const val SPACE = "space"
    const val MAX_GROUP = 4
    const val SPACES = 2
    const val DEFAULT = "aiku;more;space;space;home+library+search"

    /** The buttons that can be put in a group, in the order they have inside a group. */
    private val BUTTONS = listOf(BarIcons.MORE, BarIcons.HOME, BarIcons.LIBRARY, BarIcons.SEARCH)
    private val ALL = listOf(AIKU) + BUTTONS

    fun isFixed(unit: BarUnit) = unit.items.first() == AIKU || unit.items.first() == SPACE

    fun sortGroup(items: List<String>) = items.sortedBy { BUTTONS.indexOf(it) }

    private fun read(raw: String): List<BarUnit> {
        if (raw.contains("|")) {
            /* The first version saved a side for every unit: left, middle or right */
            val sides = List(3) { ArrayList<BarUnit>() }
            raw.split(";").forEach { part ->
                val pieces = part.split("|")
                sides[pieces[1].toInt()].add(BarUnit(pieces[0].split("+")))
            }
            return sides[0] + BarUnit(listOf(SPACE)) + sides[1] + BarUnit(listOf(SPACE)) + sides[2]
        }

        return raw.split(";").map { BarUnit(it.split("+")) }
    }

    fun parse(raw: String?): List<BarUnit> {
        val parsed = try {
            read(raw ?: DEFAULT)
        } catch (e: Exception) {
            null
        }

        val valid = parsed != null &&
            parsed.flatMap { it.items }.filter { it != SPACE }.sortedBy { ALL.indexOf(it) } == ALL &&
            parsed.count { it.items.first() == SPACE } == SPACES &&
            parsed.all { unit ->
                unit.items.size <= MAX_GROUP &&
                    (unit.items.size == 1 || (AIKU !in unit.items && SPACE !in unit.items))
            }

        return (if (valid) parsed!! else read(DEFAULT)).map { BarUnit(sortGroup(it.items)) }
    }

    fun serialize(units: List<BarUnit>): String {
        return units.joinToString(";") { it.items.joinToString("+") }
    }
}
