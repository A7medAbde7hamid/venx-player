package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the app says about a file that has gone.
 *
 * The rule that matters: a row is missing only when the snapshot had it and this scan did not
 * return it. A new file is not missing, a file that came back is not missing, and an empty
 * snapshot means the app has nothing to compare and must say nothing rather than call the whole
 * library missing.
 */
class LibrarySnapshotTest {

    private fun entry(id: String, title: String) = LibrarySnapshotEntry(TrackId(id), title, "Indila")

    @Test
    fun aRowTheScanNoLongerReturnsIsMissing() {
        val snapshot = listOf(entry("a", "One"), entry("b", "Two"), entry("c", "Three"))
        val missing = missingFrom(snapshot, listOf(TrackId("a"), TrackId("c")))
        assertEquals(listOf("Two"), missing.map { it.title })
    }

    @Test
    fun aFileThatCameBackIsNotMissing() {
        val snapshot = listOf(entry("a", "One"))
        assertTrue(missingFrom(snapshot, listOf(TrackId("a"))).isEmpty())
    }

    @Test
    fun aNewFileIsNotMissing() {
        val snapshot = listOf(entry("a", "One"))
        assertTrue(missingFrom(snapshot, listOf(TrackId("a"), TrackId("b"))).isEmpty())
    }

    @Test
    fun anEmptySnapshotSaysNothingRatherThanCallingTheLibraryMissing() {
        assertTrue("a first launch has nothing to compare", missingFrom(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun theSnapshotKeepsTheNamesTheRowsHad() {
        val track = Track(
            id = TrackId("a"),
            title = "Dernière danse",
            artist = "Indila",
            album = null,
            albumArtist = null,
            folder = null,
            relPath = "Music/a.mp3",
            duration = DurationMs(1_000),
            trackNo = null,
            discNo = null,
            addedAtMs = 0,
            playCount = 0,
            playedAtMs = null,
            favourite = false,
        )
        assertEquals(listOf(LibrarySnapshotEntry(TrackId("a"), "Dernière danse", "Indila")), snapshotOf(listOf(track)))
    }
}
