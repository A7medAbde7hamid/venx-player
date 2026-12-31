package com.venx.player.model

/**
 * How the library list is ordered.
 *
 * Seven keys. Six are what the old app offered; the seventh, [RECENT], is the first thing the
 * listening history is good for, and it is the order a person wants at the end of a day. Two of them are not obvious and are written down here because the code cannot say
 * it: [DATE_ADDED] is newest first, because "recently added" is a question about the top of the
 * list, and [FILE_NAME] falls back to the title for a file whose name the platform did not report.
 */
enum class LibrarySort {
    TITLE,
    ARTIST,
    ALBUM,
    DURATION,
    DATE_ADDED,
    FILE_NAME,

    /**
     * The last thing heard first. A row that has never been played sorts last rather than first:
     * "recently played" is a question about the top of the list, and a song nobody has played has
     * no place at the top of it.
     */
    RECENT;

    /** The words for the control. The one place the keys are named for a person. */
    val label: String
        get() = when (this) {
            TITLE -> "Title"
            ARTIST -> "Artist"
            ALBUM -> "Album"
            DURATION -> "Duration"
            DATE_ADDED -> "Date added"
            FILE_NAME -> "File name"
            RECENT -> "Recently played"
        }
}

/**
 * Which block a title belongs to: the Arabic one first, then everything else.
 *
 * Arabic leads because that is the library's first language and the reader's; a list whose most
 * read part is at the top is a list that opens where the eye already goes. Everything that is not
 * Arabic - Latin letters, digits, punctuation - shares the second block rather than getting a
 * third: a title beginning with "3" or "(" has no alphabet of its own, and a third block for it
 * would be a rule nobody could predict.
 */
fun librarySortBlock(text: String): Int = if (startsWithArabic(text)) 0 else 1

private fun startsWithArabic(text: String): Boolean {
    val first = text.firstOrNull { !it.isWhitespace() } ?: return false
    val code = first.code
    return code in 0x0600..0x06FF || // Arabic
        code in 0x0750..0x077F || // Arabic Supplement
        code in 0x08A0..0x08FF || // Arabic Extended-A
        code in 0xFB50..0xFDFF || // Arabic Presentation Forms-A
        code in 0xFE70..0xFEFF // Arabic Presentation Forms-B
}

/**
 * The key a sort compares: the block first, then the collated text.
 *
 * The block is a character below anything a collator produces, so the two blocks never interleave
 * however the text inside them compares. [collate] is the platform's collator on a device and the
 * folded text in a test.
 */
fun librarySortKey(text: String, collate: (String) -> String): String =
    librarySortBlock(text).toChar().toString() + collate(text)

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
 * because script order is part of the collation rules. So the two blocks are ordered here, before
 * the collation runs - [librarySortKey] - and this is a decision rather than a limitation: an
 * Arabic reader scanning his own library looks at the top of the list first, and transliterating
 * would file "بطة" under B where no Arabic reader would look for it.
 *
 * The tie-break is the title, then the id, so the order is total: two tracks by the same artist
 * never swap places between launches, which is what makes a list feel stable rather than shuffled.
 */
fun List<Track>.sortedForLibrary(
    sort: LibrarySort,
    textKey: (String) -> String = { text ->
        // The default: the same two blocks, with the fold standing in for the platform collator.
        librarySortKey(text) { ArabicNormaliser.normalise(it.lowercase()) }
    },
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
        LibrarySort.RECENT -> compareByDescending { it.playedAtMs ?: Long.MIN_VALUE }
    }
    return sortedWith(comparator.then(byTitle).thenBy { it.id.raw })
}
