package com.venx.player.model

/**
 * The fold the old application performed, reproduced exactly so the search
 * corpus still matches (A-11, W0 F-05).
 *
 * One pass, one character at a time, with no regex built per call: this runs on
 * every track at import and on every keystroke.
 *
 * Punctuation and spaces are deliberately left alone. The old app kept them, the
 * corpus pins that (`sq-04`: "hello" ranks "Hello" above "Hello, Goodbye"), and
 * changing it would change search results, which is a product decision.
 */
object ArabicNormaliser {

    fun normalise(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            val folded = fold(ch)
            if (folded != DROP) out.append(folded)
        }
        return out.toString()
    }

    private const val DROP = '\u0000'

    private fun fold(ch: Char): Char = when (ch) {
        // 2. diacritics: U+064B..U+065F, U+0670, U+06D6..U+06ED
        in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED' -> DROP
        // 3. tatweel
        '\u0640' -> DROP
        // 4. alef forms
        '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627'
        // 5. alef maqsura
        '\u0649' -> '\u064A'
        // 6. teh marbuta
        '\u0629' -> '\u0647'
        // 7. waw with hamza, yeh with hamza
        '\u0624' -> '\u0648'
        '\u0626' -> '\u064A'
        // 1. lowercase
        else -> ch.lowercaseChar()
    }
}
