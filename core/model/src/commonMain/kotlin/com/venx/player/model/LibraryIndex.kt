package com.venx.player.model

/**
 * The library, indexed once and searched many times (FR-05, AC-05).
 *
 * The fold is [ArabicNormaliser]'s, the same one the corpus pins, and it is applied to the
 * tracks when the index is built rather than on every keystroke: AC-05 asks for 100 searches
 * over 10,000 tracks at p95 of 150 ms, and normalising ten thousand titles per query is how a
 * search feels slow without looking slow in code.
 *
 * Ranking is what makes a search usable rather than merely correct. The corpus records the
 * expectation (`sq-04`: searching "hello" ranks "Hello" above "Hello, Goodbye"), so a whole-field
 * match beats a prefix, a prefix beats a word start, and a word start beats a match in the middle
 * of a word. Ties keep the library's own order, so the same query always answers the same way.
 *
 * A query with several words is an AND: every word has to appear somewhere in the row's title,
 * artist or album. A row's score is the worst of its words, which is what stops a row that matches
 * one word exactly from outranking a row that matches all of them well.
 */
class LibraryIndex private constructor(private val entries: List<Entry>) {

    private class Entry(
        val track: Track,
        val title: String,
        val artist: String,
        val album: String,
    )

    /** The rows that match, best first. An empty or blank query is not a search. */
    fun search(query: String): List<Track> {
        val tokens = tokenise(query)
        if (tokens.isEmpty()) return emptyList()

        val scored = ArrayList<Scored>(minOf(entries.size, INITIAL_CAPACITY))
        entries.forEachIndexed { index, entry ->
            var worst = -1
            for (token in tokens) {
                val score = scoreOf(entry, token)
                if (score == NO_MATCH) {
                    worst = NO_MATCH
                    break
                }
                if (score > worst) worst = score
            }
            if (worst != NO_MATCH) scored += Scored(entry.track, worst, index)
        }

        scored.sortWith(compareBy({ it.score }, { it.index }))
        return scored.map { it.track }
    }

    private class Scored(val track: Track, val score: Int, val index: Int)

    /**
     * The best of the three fields, ignoring the ones that did not match.
     *
     * `minOf` was the first version and it was wrong in a way worth writing down: a row with no
     * artist scored NO_MATCH from that field, and NO_MATCH is -1, so the minimum of a perfect
     * title match and two absent fields was "no match" - every search over a track without an
     * album returned nothing. The absent field is skipped rather than compared.
     */
    private fun scoreOf(entry: Entry, token: String): Int {
        var best = NO_MATCH
        for (score in intArrayOf(
            fieldScore(entry.title, token),
            fieldScore(entry.artist, token),
            fieldScore(entry.album, token),
        )) {
            if (score == NO_MATCH) continue
            if (best == NO_MATCH || score < best) best = score
        }
        return best
    }

    private fun fieldScore(field: String, token: String): Int {
        if (field.isEmpty()) return NO_MATCH
        if (field == token) return EXACT
        if (field.startsWith(token)) return PREFIX

        val at = field.indexOf(token)
        if (at < 0) return NO_MATCH
        // A word start outranks the middle of a word: "danse" finding "Dernière danse" is a
        // better answer than "danse" finding "Dancedance".
        return if (at == 0 || field[at - 1] == ' ' || field[at - 1] == '-') WORD_START else CONTAINS
    }

    private fun tokenise(query: String): List<String> =
        ArabicNormaliser.normalise(query)
            .split(' ')
            .filter { it.isNotBlank() }

    companion object {
        private const val NO_MATCH = -1
        private const val EXACT = 0
        private const val PREFIX = 1
        private const val WORD_START = 2
        private const val CONTAINS = 3
        private const val INITIAL_CAPACITY = 32

        /** Builds the index once per library, so a keystroke never folds ten thousand titles. */
        fun of(tracks: List<Track>): LibraryIndex = LibraryIndex(
            tracks.map { track ->
                Entry(
                    track = track,
                    title = ArabicNormaliser.normalise(track.title),
                    artist = ArabicNormaliser.normalise(track.artist ?: ""),
                    album = ArabicNormaliser.normalise(track.album ?: ""),
                )
            }
        )
    }
}
