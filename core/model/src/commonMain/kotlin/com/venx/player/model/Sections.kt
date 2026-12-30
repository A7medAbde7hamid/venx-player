package com.venx.player.model

/**
 * One stop on the jump rail: the letter a person sees, and the row it takes them to.
 *
 * [firstIndex] is a position in the list the rail was built from, not in the library: the rail
 * describes the list on the screen, and a rail that pointed at positions from a different ordering
 * would land a screenful away from where it said it would.
 */
data class LibrarySection(val label: String, val firstIndex: Int)

/**
 * The letters the jump rail offers, in the order the list is in.
 *
 * Built from the same ordering the screen is showing, so a rail can never disagree with the list:
 * the Arabic block comes first with its own letters, then the Latin block with A to Z, and
 * everything that is neither - a digit, a bracket, a title in a third script - is "#" at the start
 * of its block rather than a letter invented for it.
 *
 * Consecutive rows with the same letter are one stop. A rail with a stop per row is a scrollbar
 * with letters drawn on it.
 */
fun List<Track>.sectionsForLibrary(): List<LibrarySection> = sectionsBy { it.title }

/**
 * The same rail over any list: the screen holds a projection of the library, not the library, and
 * a rail that could only be built from one of the two types would have to be written twice.
 */
fun <T> List<T>.sectionsBy(title: (T) -> String): List<LibrarySection> {
    val sections = ArrayList<LibrarySection>()
    var previous: String? = null
    forEachIndexed { index, item ->
        val label = sectionLabelOf(title(item))
        if (label != previous) {
            sections += LibrarySection(label, index)
            previous = label
        }
    }
    return sections
}

/**
 * The letter a title files under.
 *
 * Arabic letters are their own stops because the Arabic block leads the list; a Latin title files
 * under its capital; and a title that begins with a digit, a symbol or anything else files under
 * "#" so the rail has no stops nobody can predict.
 */
fun sectionLabelOf(title: String): String {
    val first = title.firstOrNull { !it.isWhitespace() } ?: return "#"
    if (isArabicLetter(first)) return first.toString()
    if (first.isLetter() && first.code < 0x0250) return first.uppercase()
    return "#"
}

private fun isArabicLetter(ch: Char): Boolean {
    val code = ch.code
    val inArabic = code in 0x0621..0x064A || // the Arabic letters proper
        code in 0x0671..0x06D3 ||
        code in 0x0750..0x077F ||
        code in 0x08A0..0x08FF
    return inArabic && ch.isLetter()
}
