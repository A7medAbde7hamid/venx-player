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
 * Every comparison folds its text through [ArabicNormaliser] before comparing. The fold is the one
 * search uses, deliberately: two orderings of the same corpus that disagree is a bug a person sees
 * every day.
 *
 * What the fold does *not* do, and this is the honest limit of this file: it does not interleave
 * Arabic with Latin. Folding "أغنية" gives "اغنيه", whose first character is U+0627, and every
 * Arabic letter is above every ASCII letter in code-point order, so an Arabic title sorts after
 * "zzz". Ordering the two scripts together needs collation - a rule that says where one alphabet
 * sits against another - and this app does not have one yet. Within each script the order is
 * correct; across them it is "all the Latin, then all the Arabic", which is what a code-point
 * comparison gives and what the test below pins so nobody assumes otherwise.
 *
 * The tie-break is the title, then the id, so the order is total: two tracks by the same artist
 * never swap places between launches, which is what makes a list feel stable rather than shuffled.
 */
fun List<Track>.sortedForLibrary(sort: LibrarySort): List<Track> {
    val byTitle = compareBy<Track> { ArabicNormaliser.normalise(it.title.lowercase()) }
    val comparator: Comparator<Track> = when (sort) {
        LibrarySort.TITLE -> byTitle
        LibrarySort.ARTIST -> compareBy(
            // A track with no artist sorts last rather than first: an empty string at the top of
            // an artist list is a gap where a name should be.
            { if (it.artist.isNullOrBlank()) 1 else 0 },
            { ArabicNormaliser.normalise((it.artist ?: "").lowercase()) },
            { ArabicNormaliser.normalise((it.album ?: "").lowercase()) },
            { it.discNo ?: Int.MAX_VALUE },
            { it.trackNo ?: Int.MAX_VALUE },
        )
        LibrarySort.ALBUM -> compareBy(
            { if (it.album.isNullOrBlank()) 1 else 0 },
            { ArabicNormaliser.normalise((it.album ?: "").lowercase()) },
            { it.discNo ?: Int.MAX_VALUE },
            { it.trackNo ?: Int.MAX_VALUE },
        )
        LibrarySort.DURATION -> compareBy { it.duration.value }
        // Newest first: the question this key answers is "what did I just add".
        LibrarySort.DATE_ADDED -> compareByDescending { it.addedAtMs }
        LibrarySort.FILE_NAME -> compareBy { ArabicNormaliser.normalise((it.fileName ?: it.title).lowercase()) }
    }
    return sortedWith(comparator.then(byTitle).thenBy { it.id.raw })
}
