package com.venx.player.lyrics

import kotlin.math.max

/**
 * How two pieces of text are compared.
 *
 * Everything is folded first: Unicode letter forms, case, Arabic diacritics (tashkeel), tatweel,
 * the alef/ya/ta-marbuta/waw variants, Arabic-Indic digits, and punctuation. A folded comparison is
 * what lets "يَا مْسَافِر" and "يا مسافر" be the same title, and "٢" and "2" the same number.
 *
 * When the two sides are in different scripts, the folded comparison is joined by a transliteration
 * key: Arabic letters are mapped to Latin consonants and vowels are dropped from both sides, so
 * "يا مسافر" and "Ya Msafer" meet on "msfr". That key is deliberately approximate. It is only ever
 * used to keep a sidecar from being thrown out as a different track, and it is capped below an exact
 * match, so it can never make two different strings look identical.
 */
internal object TextKeys {

    private const val ACCENTED = "àáâãäåçèéêëìíîïñòóôõöøùúûüýÿÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖØÙÚÛÜÝ"
    private const val PLAIN = "aaaaaaceeeeiiiinoooooouuuuyyAAAAAACEEEEIIIINOOOOOOUUUUY"

    private val LATIN_FOLD: Map<Char, Char> = run {
        require(ACCENTED.length == PLAIN.length) { "accent table is not aligned" }
        ACCENTED.indices.associate { ACCENTED[it] to PLAIN[it] }
    }

    /** The key a file's base name is compared on. */
    fun nameKey(raw: String): String = fold(raw)

    /** The key a title or artist is compared on. */
    fun compareKey(raw: String): String = fold(raw)

    /** 0.0 to 1.0. Both sides blank counts as identical; one side blank counts as nothing alike. */
    fun similarity(a: String?, b: String?): Double {
        val left = a ?: ""
        val right = b ?: ""
        val keyA = compareKey(left)
        val keyB = compareKey(right)
        if (keyA.isEmpty() && keyB.isEmpty()) return 1.0
        if (keyA.isEmpty() || keyB.isEmpty()) return 0.0
        val direct = levenshteinRatio(keyA, keyB)
        if (direct >= 1.0) return 1.0
        if (hasArabic(left) == hasArabic(right)) return direct
        val transliterated = levenshteinRatio(transliterationKey(left), transliterationKey(right))
        return max(direct, TRANSLITERATION_WEIGHT * transliterated)
    }

    fun hasArabic(raw: String): Boolean = raw.any { it in '\u0600'..'\u06FF' }

    /**
     * Arabic consonants as Latin, vowels and the long-vowel letters (ا و ي) dropped, spaces kept.
     * Latin input is lowercased and stripped of vowels the same way, so the two scripts meet.
     */
    fun transliterationKey(raw: String): String {
        val latin = StringBuilder(raw.length)
        var lastWasSpace = true
        for (original in raw) {
            val mapped: Char? = when (original) {
                in 'a'..'z', in 'A'..'Z' -> original.lowercaseChar()
                '\u0627', '\u0623', '\u0625', '\u0622', '\u0671', '\u0649', '\u0621',
                '\u0624', '\u0626', '\u0629', '\u0648', '\u064A',
                -> null
                '\u0628' -> 'b'
                '\u062A' -> 't'
                '\u062B' -> 't'
                '\u062C' -> 'j'
                '\u062D' -> 'h'
                '\u062E' -> 'k'
                '\u062F' -> 'd'
                '\u0630' -> 'd'
                '\u0631' -> 'r'
                '\u0632' -> 'z'
                '\u0633' -> 's'
                '\u0634' -> 's'
                '\u0635' -> 's'
                '\u0636' -> 'd'
                '\u0637' -> 't'
                '\u0638' -> 'z'
                '\u0639' -> null
                '\u063A' -> 'g'
                '\u0641' -> 'f'
                '\u0642' -> 'q'
                '\u0643' -> 'k'
                '\u0644' -> 'l'
                '\u0645' -> 'm'
                '\u0646' -> 'n'
                '\u0647' -> 'h'
                else -> null
            }
            val isLetter = original in '\u0600'..'\u06FF' || original in 'a'..'z' || original in 'A'..'Z'
            if (isLetter) {
                // A letter that maps to nothing (a long vowel, a hamza carrier) leaves no gap in the
                // word; only a separator does.
                if (mapped != null) {
                    latin.append(mapped)
                    lastWasSpace = false
                }
            } else if (!lastWasSpace) {
                latin.append(' ')
                lastWasSpace = true
            }
        }
        val out = StringBuilder(latin.length)
        for (ch in latin) {
            if (ch == ' ') {
                if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
            } else if (ch !in VOWELS) {
                out.append(ch)
            }
        }
        return out.toString().trim()
    }

    fun levenshteinRatio(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val distance = levenshtein(a, b)
        return 1.0 - distance.toDouble() / max(a.length, b.length).toDouble()
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, substitution)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /**
     * Case, letter forms, diacritics, digits and punctuation folded; every run of non-letter,
     * non-digit characters becomes a single space; ends trimmed.
     */
    fun fold(raw: String): String {
        val out = StringBuilder(raw.length)
        var lastWasSpace = true
        for (original in raw) {
            if (isArabicMark(original) || original == '\u0640') continue
            var ch = when (original) {
                '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627'
                '\u0649' -> '\u064A'
                '\u0629' -> '\u0647'
                '\u0624' -> '\u0648'
                '\u0626' -> '\u064A'
                '\u06A9' -> '\u0643'
                '\u06CC' -> '\u064A'
                else -> original
            }
            if (ch in '\u0660'..'\u0669') ch = '0' + (ch - '\u0660')
            if (ch in '\u06F0'..'\u06F9') ch = '0' + (ch - '\u06F0')
            val folded = LATIN_FOLD[ch] ?: ch
            val lower = folded.lowercaseChar()
            if (lower.isLetterOrDigit()) {
                out.append(lower)
                lastWasSpace = false
            } else if (!lastWasSpace) {
                out.append(' ')
                lastWasSpace = true
            }
        }
        return out.toString().trim()
    }

    private fun isArabicMark(ch: Char): Boolean =
        ch in '\u0610'..'\u061A' ||
            ch in '\u064B'..'\u065F' ||
            ch == '\u0670' ||
            ch in '\u06D6'..'\u06DC' ||
            ch in '\u06DF'..'\u06E8' ||
            ch in '\u06EA'..'\u06ED'

    private const val VOWELS = "aeiouy"
    private const val TRANSLITERATION_WEIGHT = 0.9
}
