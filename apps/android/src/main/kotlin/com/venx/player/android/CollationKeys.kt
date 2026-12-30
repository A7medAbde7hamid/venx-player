package com.venx.player.android

import java.text.Collator
import java.util.Locale

/**
 * The platform's collator, as a key that can be compared as bytes.
 *
 * A `Collator` knows things a character comparison does not: that "أغنية" and "اغنيه" are the same
 * word, that "Banana" belongs beside "apple", and that a digit is a number rather than a letter.
 * Comparing two strings through it on every row of every sort is slow, so each string's
 * `CollationKey` is built once and kept - that is what makes a collated sort of a few thousand
 * tracks cost the same as a character comparison.
 *
 * The locale is Arabic because that is the app's second language and the library's first: the
 * rules it applies are the ones an Arabic reader expects inside the Arabic rows. What it does not
 * do, measured rather than assumed, is put Arabic and Latin in one alphabet: script order is part
 * of the collation rules, so on its own every Latin title sorts before every Arabic one. The two
 * blocks are therefore ordered before the collation runs, in `librarySortKey` - Arabic first, then
 * everything else - and this class is only the inside of a block.
 */
object CollationKeys {

    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        // Weak rather than identical: "أغنية" and "اغنيه" are the same word to a reader, and the
        // list should not separate them because one file's tags spell it with a hamza.
        strength = Collator.PRIMARY
        decomposition = Collator.CANONICAL_DECOMPOSITION
    }

    /**
     * The sort key for one string, as characters.
     *
     * `CollationKey`'s bytes are compared as unsigned bytes; mapping each byte to one character
     * keeps that order, because a character comparison of the same values is the same ordering.
     */
    fun of(text: String): String {
        val bytes = collator.getCollationKey(text).toByteArray()
        return buildString(bytes.size) {
            for (byte in bytes) append((byte.toInt() and 0xFF).toChar())
        }
    }
}
