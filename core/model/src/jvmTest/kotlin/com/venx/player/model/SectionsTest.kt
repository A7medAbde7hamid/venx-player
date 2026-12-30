package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The jump rail's stops: one per letter change, in the order the list is in, and never a stop
 * that the list does not have.
 */
class SectionsTest {

    private fun track(id: String, title: String) = Track(
        id = TrackId(id),
        title = title,
        artist = "A",
        album = "A",
        albumArtist = "A",
        folder = "Music",
        relPath = "Music/$title.mp3",
        duration = DurationMs(1_000),
        trackNo = null,
        discNo = null,
        addedAtMs = 0,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    @Test
    fun oneStopPerLetterChangeWithTheRowItLandsOn() {
        val rows = listOf(
            track("1", "Apple"),
            track("2", "Aurora"),
            track("3", "Blue"),
            track("4", "blue"),
        )
        assertEquals(
            listOf(LibrarySection("A", 0), LibrarySection("B", 2)),
            rows.sectionsForLibrary(),
        )
    }

    @Test
    fun arabicLettersAreTheirOwnStops() {
        val rows = listOf(
            track("1", "بطة"),
            track("2", "بيت"),
            track("3", "يا مسافر"),
            track("4", "Apple"),
        )
        assertEquals(
            listOf(
                LibrarySection("ب", 0),
                LibrarySection("ي", 2),
                LibrarySection("A", 3),
            ),
            rows.sectionsForLibrary(),
        )
    }

    @Test
    fun aDigitOrASymbolFilesUnderHashRatherThanALetterItDoesNotHave() {
        assertEquals("#", sectionLabelOf("3 am"))
        assertEquals("#", sectionLabelOf("(untitled)"))
        assertEquals("#", sectionLabelOf(""))
    }

    @Test
    fun aLowercaseTitleFilesUnderItsCapital() {
        assertEquals("B", sectionLabelOf("blue"))
        assertEquals("B", sectionLabelOf("  blue"))
    }

    @Test
    fun anEmptyListHasNoStops() {
        assertEquals(emptyList<LibrarySection>(), emptyList<Track>().sectionsForLibrary())
    }
}
