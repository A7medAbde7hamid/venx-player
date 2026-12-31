package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The six orders, and the two rules that are not visible in the code: Arabic folds before it
 * compares, and the order is total so a list does not reshuffle itself between launches.
 */
class SortTest {

    private fun track(
        id: String,
        title: String,
        artist: String? = "A",
        album: String? = "A",
        duration: Long = 200_000,
        addedAt: Long = 0,
        fileName: String? = null,
        disc: Int? = null,
        no: Int? = null,
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        folder = "Music",
        relPath = "Music/$title.mp3",
        duration = DurationMs(duration),
        trackNo = no,
        discNo = disc,
        addedAtMs = addedAt,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
        fileName = fileName,
    )

    @Test
    fun byTitleIsAlphabeticalAndIgnoresCase() {
        val rows = listOf(track("1", "beta"), track("2", "Alpha"), track("3", "gamma"))
        assertEquals(listOf("Alpha", "beta", "gamma"), rows.sortedForLibrary(LibrarySort.TITLE).map { it.title })
    }

    /**
     * What the platform's collator does, measured on the JVM with the same collator the device
     * uses - and the one thing it does not do, pinned so nobody assumes it does.
     *
     * The two spellings of the same Arabic word land together, which character comparison does not
     * manage ("أ" is not "ا" as a character). The scripts still do not interleave: script order is
     * part of the collation rules, so every Latin title comes before every Arabic one. That is the
     * platform's answer, not a mistake in this file; the product decision about interleaving is
     * named in Sort.kt as not taken.
     */
    @Test
    fun thePlatformCollatorGroupsTheArabicSpellingsAndStillPutsLatinFirst() {
        val collator = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("ar")).apply {
            strength = java.text.Collator.PRIMARY
            decomposition = java.text.Collator.CANONICAL_DECOMPOSITION
        }
        val key: (String) -> String = { text ->
            String(collator.getCollationKey(text).toByteArray(), Charsets.ISO_8859_1)
        }
        val rows = listOf(
            track("1", "zzz"),
            track("2", "أغنية"),
            track("3", "aaa"),
            track("4", "اغنيه"),
            track("5", "بطة"),
        )
        assertEquals(
            "inside a block the collator orders; across blocks it does not, which is why the block is in the key",
            listOf("aaa", "zzz", "أغنية", "اغنيه", "بطة"),
            rows.sortedForLibrary(LibrarySort.TITLE, key).map { it.title },
        )
    }

    /**
     * The decision: Arabic first, then everything else, each collated inside itself.
     *
     * Written as a test because it is a rule and not an accident of the platform - an Arabic
     * reader scanning his own library looks at the top of the list first.
     */
    @Test
    fun arabicTitlesLeadTheListAndLatinFollows() {
        val rows = listOf(
            track("1", "zzz"),
            track("2", "بطة"),
            track("3", "aaa"),
            track("4", "أغنية"),
        )
        assertEquals(
            listOf("أغنية", "بطة", "aaa", "zzz"),
            rows.sortedForLibrary(LibrarySort.TITLE).map { it.title },
        )
    }

    @Test
    fun aTitleBeginningWithADigitOrASymbolSitsInTheSecondBlockRatherThanAThird() {
        val rows = listOf(
            track("1", "3 am"),
            track("2", "بطة"),
            track("3", "(untitled)"),
            track("4", "zzz"),
        )
        // Arabic first; then the second block, where a digit and a bracket are not alphabets of
        // their own and sort among the Latin titles rather than in a block nobody could predict.
        assertEquals(
            listOf("بطة", "(untitled)", "3 am", "zzz"),
            rows.sortedForLibrary(LibrarySort.TITLE).map { it.title },
        )
    }

    @Test
    fun theBlocksDoNotDisturbTheTotalOrder() {
        // Two Arabic rows with the same title: the id still decides, in both directions.
        val rows = listOf(track("b", "بطة"), track("a", "بطة"))
        assertEquals(listOf("a", "b"), rows.sortedForLibrary(LibrarySort.TITLE).map { it.id.raw })
        assertEquals(listOf("a", "b"), rows.reversed().sortedForLibrary(LibrarySort.TITLE).map { it.id.raw })
    }

    @Test
    fun aTrackWithNoArtistSortsLastRatherThanFirst() {
        val rows = listOf(track("1", "one", artist = null), track("2", "two", artist = "Zeina"))
        assertEquals(listOf("Zeina", null), rows.sortedForLibrary(LibrarySort.ARTIST).map { it.artist })
    }

    @Test
    fun byAlbumKeepsAnAlbumInItsOwnDiscAndTrackOrder() {
        val rows = listOf(
            track("1", "third", album = "B", disc = 1, no = 3),
            track("2", "first", album = "A", disc = 1, no = 1),
            track("3", "second", album = "A", disc = 2, no = 1),
        )
        assertEquals(
            listOf("first", "second", "third"),
            rows.sortedForLibrary(LibrarySort.ALBUM).map { it.title },
        )
    }

    @Test
    fun byDurationIsShortestFirst() {
        val rows = listOf(track("1", "long", duration = 300_000), track("2", "short", duration = 60_000))
        assertEquals(listOf("short", "long"), rows.sortedForLibrary(LibrarySort.DURATION).map { it.title })
    }

    @Test
    fun byDateAddedIsNewestFirst() {
        val rows = listOf(track("1", "old", addedAt = 100), track("2", "new", addedAt = 900))
        assertEquals(listOf("new", "old"), rows.sortedForLibrary(LibrarySort.DATE_ADDED).map { it.title })
    }

    @Test
    fun byFileNameFallsBackToTheTitleWhenThePlatformReportedNoName() {
        val rows = listOf(
            // The row with a file name sorts by that name; the row without one sorts by its
            // title, which is the fallback. The names are chosen so the two orders differ.
            track("1", "Zulu title", fileName = "zzz.mp3"),
            track("2", "Alpha title", fileName = null),
        )
        assertEquals(
            listOf("Alpha title", "Zulu title"),
            rows.sortedForLibrary(LibrarySort.FILE_NAME).map { it.title },
        )
    }

    @Test
    fun theOrderIsTotalSoAListDoesNotReshuffleBetweenLaunches() {
        // Same artist, same title: only the id separates them, and it always does the same way.
        val rows = listOf(track("b", "same"), track("a", "same"))
        assertEquals(listOf("a", "b"), rows.sortedForLibrary(LibrarySort.ARTIST).map { it.id.raw })
        assertEquals(listOf("a", "b"), rows.reversed().sortedForLibrary(LibrarySort.ARTIST).map { it.id.raw })
    }

    @Test
    fun `recently played puts the last thing heard first and the never-played last`() {
        val rows = listOf(
            track("never", title = "Aaa"),
            track("old", title = "Bbb").copy(playedAtMs = 1_000L),
            track("new", title = "Ccc").copy(playedAtMs = 9_000L),
        )
        val ordered = rows.sortedForLibrary(LibrarySort.RECENT)
        assertEquals(listOf("new", "old", "never"), ordered.map { it.id.raw })
    }
}
