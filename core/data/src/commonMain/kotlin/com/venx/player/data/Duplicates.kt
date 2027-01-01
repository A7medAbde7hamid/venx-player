package com.venx.player.data

import com.venx.player.model.Track

/**
 * The same song, twice: what the library holds twice and which copy to keep.
 *
 * Two rows are the same song when they agree on the title and the artist, ignoring case and the
 * punctuation people type differently, and when their lengths are within [TOLERANCE_MS]. The
 * length is what stops "Intro" by one band matching "Intro" by another that happens to share a
 * name: two files of the same song are the same performance, so their lengths agree to within a
 * second or so; two different songs with one title almost never do.
 *
 * Nothing here deletes anything. The app's rule is that a file is never deleted, and this module
 * keeps to it: the only action a duplicate offers is removing a row from the library, which is
 * undoable and leaves the file where it is.
 */
object Duplicates {

    /** A second of slack: encoders disagree about the last frame, and nothing else does. */
    const val TOLERANCE_MS = 1_500L

    /** One song that appears more than once, with the copy to keep and the copies it keeps. */
    data class Group(
        val keep: Track,
        val others: List<Track>,
        /** Why this copy is the one to keep, in words a person can disagree with. */
        val reason: String,
    )

    /**
     * The groups, in the order the library lists them.
     *
     * The keeper is chosen by what a person has already put into a row, in this order: the copy
     * they have played most, then the one they marked a favourite, then the one that has been in
     * the library longest. Two rows with none of that are indistinguishable, and the oldest is
     * as good a rule as any - and it is a rule, which matters more than which one it is.
     */
    fun find(tracks: List<Track>): List<Group> {
        val buckets = tracks.groupBy { key(it) }
        val groups = mutableListOf<Group>()
        for ((_, bucket) in buckets) {
            if (bucket.size < 2) continue
            // Within a bucket, a length that is far off is a different recording with the same
            // name: split the bucket into runs of lengths that agree with each other.
            for (run in byLength(bucket)) {
                if (run.size < 2) continue
                val sorted = run.sortedWith(
                    compareByDescending<Track> { it.playCount }
                        .thenByDescending { it.favourite }
                        .thenBy { it.addedAtMs },
                )
                val keep = sorted.first()
                groups += Group(
                    keep = keep,
                    others = sorted.drop(1),
                    reason = reason(keep, sorted.drop(1)),
                )
            }
        }
        return groups.sortedBy { it.keep.title.lowercase() }
    }

    /** How many rows a duplicate pass would take out of the library. */
    fun removable(groups: List<Group>): Int = groups.sumOf { it.others.size }

    private fun key(track: Track): String {
        val title = fold(track.title)
        val artist = fold(track.artist.orEmpty())
        return "$title\u0000$artist"
    }

    /**
     * Case, spacing, punctuation and accents, because two rips of one song disagree about all
     * four: a file tagged by hand says "Dernière danse" and one tagged by a tool says
     * "Derniere Danse", and they are the same song. Folding is done by a table rather than by a
     * Unicode normaliser, because this module is shared code and the normaliser is a platform
     * class; the table covers the letters Latin-script tags actually use.
     */
    private fun fold(text: String): String =
        text.lowercase()
            .map { FOLDED[it] ?: it }
            .joinToString("")
            .filter { it.isLetterOrDigit() || it == ' ' }
            .trim()
            .replace(Regex(" +"), " ")

    /** The accented letters, to the plain ones they are written with when a keyboard is missing. */
    private val FOLDED: Map<Char, Char> = buildMap {
        "àáâãäå".forEach { put(it, 'a') }
        "èéêë".forEach { put(it, 'e') }
        "ìíîï".forEach { put(it, 'i') }
        "òóôõö".forEach { put(it, 'o') }
        "ùúûü".forEach { put(it, 'u') }
        "ç".forEach { put(it, 'c') }
        "ñ".forEach { put(it, 'n') }
        "ýÿ".forEach { put(it, 'y') }
        "æ".forEach { put(it, 'a') }
        "ø".forEach { put(it, 'o') }
        "ß".forEach { put(it, 's') }
    }

    /** Lengths that agree, chained: a run grows while each new row is within tolerance of it. */
    private fun byLength(bucket: List<Track>): List<List<Track>> {
        val sorted = bucket.sortedBy { it.duration.value }
        val runs = mutableListOf<MutableList<Track>>()
        for (track in sorted) {
            val current = runs.lastOrNull()
            val anchor = current?.lastOrNull()
            if (current != null && anchor != null && track.duration.value - anchor.duration.value <= TOLERANCE_MS) {
                current += track
            } else {
                runs += mutableListOf(track)
            }
        }
        return runs
    }

    private fun reason(keep: Track, others: List<Track>): String {
        if (keep.playCount > 0 && others.all { it.playCount < keep.playCount }) {
            return "kept because it has been played ${keep.playCount} times"
        }
        if (keep.favourite && others.none { it.favourite }) {
            return "kept because it is a favourite"
        }
        return "kept because it was in the library first"
    }
}
