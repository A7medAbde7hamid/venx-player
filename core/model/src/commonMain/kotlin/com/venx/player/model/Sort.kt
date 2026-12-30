package com.venx.player.model

/**
 * How the library list is ordered.
 *
 * Six keys, which is what the old app offered and what a person can actually tell apart in a list
 * of hundreds. Two of them are not obvious and are written down here because the code cannot say
 * it: [DATE_ADDED] is newest first, because "recently added" is a question about the top of the
 * list, and [FILE_NAME] falls back to the title for a file whose name the platform did not report.
 */
enum class LibrarySort {
    TITLE,
    ARTIST,
    ALBUM,
    DURATION,
    DATE_ADDED,
    FILE_NAME;

    /** The words for the control. The one place the six are named for a person. */
    val label: String
        get() = when (this) {
            TITLE -> "Title"
            ARTIST -> "Artist"
            ALBUM -> "Album"
            DURATION -> "Duration"
            DATE_ADDED -> "Date added"
            FILE_NAME -> "File name"
        }
}

/**
 * The library, in the order asked for.
 *
 * Text is compared through [textKey], which the caller supplies. Two reasons it is a parameter
 * rather than a private choice:
 *
 * - on a device, the key comes from the platform's collator, which knows that "أغنية" and "اغنيه"
 *   are the same word, that case does not matter, and that digits are numbers rather than letters.
 *   Building that key per row per sort is slow over a few thousand tracks, so the device builds it
 *   once per track and caches it - the whole point of handing the key in;
 * - in a test with no platform under it, the default folds through [ArabicNormaliser], the same
 *   fold search uses, so the orders can be proven without a collator.
 *
 * What neither the fold nor the platform collator does, measured rather than assumed: interleave
 * the two scripts. A collator for Arabic still puts every Latin title before every Arabic one,
 * because script order is part of the collation rules. Making Arabic and Latin sit in one
 * alphabet is a product decision - Arabic first, or Arabic transliterated under its Latin letter -
 * and it is not taken here.
 *
 * The tie-break is the title, then the id, so the order is total: two tracks by the same artist
 * never swap places between launches, which is what makes a list feel stable rather than shuffled.
 */
fun List<Track>.sortedForLibrary(
    sort: LibrarySort,
    textKey: (String) -> String = { ArabicNormaliser.normalise(it.lowercase()) },
): List<Track> {
    val byTitle = compareBy<Track> { textKey(it.title) }
    val comparator: Comparator<Track> = when (sort) {
        LibrarySort.TITLE -> byTitle
        LibrarySort.ARTIST -> compareBy(
            // A track with no artist sorts last rather than first: an empty string at the top of
            // an artist list is a gap where a name should be.
            { if (it.artist.isNullOrBlank()) 1 else 0 },
            { textKey(it.artist ?: "") },
            { textKey(it.album ?: "") },
            { it.discNo ?: Int.MAX_VALUE },
            { it.trackNo ?: Int.MAX_VALUE },
        )
        LibrarySort.ALBUM -> compareBy(
            { if (it.album.isNullOrBlank()) 1 else 0 },
            { textKey(it.album ?: "") },
            { it.discNo ?: Int.MAX_VALUE },
            { it.trackNo ?: Int.MAX_VALUE },
        )
        LibrarySort.DURATION -> compareBy { it.duration.value }
        // Newest first: the question this key answers is "what did I just add".
        LibrarySort.DATE_ADDED -> compareByDescending { it.addedAtMs }
        LibrarySort.FILE_NAME -> compareBy { textKey(it.fileName ?: it.title) }
    }
    return sortedWith(comparator.then(byTitle).thenBy { it.id.raw })
}
