package com.venx.player.data

import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicatesTest {

    private fun track(
        id: String,
        title: String,
        artist: String?,
        ms: Long,
        plays: Int = 0,
        favourite: Boolean = false,
        addedAt: Long = 0L,
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = null,
        albumArtist = null,
        folder = null,
        relPath = "Music/$id.mp3",
        duration = DurationMs(ms),
        trackNo = null,
        discNo = null,
        addedAtMs = addedAt,
        playCount = plays,
        playedAtMs = null,
        favourite = favourite,
        fileName = "$id.mp3",
    )

    @Test
    fun theSameSongTwiceIsOneGroup() {
        val groups = Duplicates.find(
            listOf(
                track("a", "Dernière danse", "Indila", 200_000),
                track("b", "Derniere Danse", "INDILA", 200_400),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(1, Duplicates.removable(groups))
    }

    @Test
    fun twoDifferentSongsWithOneNameAreNotDuplicates() {
        val groups = Duplicates.find(
            listOf(
                track("a", "Intro", "Band One", 30_000),
                track("b", "Intro", "Band Two", 30_000),
                track("c", "Intro", "Band One", 200_000),
            ),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun theCopyWithTheMostPlaysIsKept() {
        val groups = Duplicates.find(
            listOf(
                track("a", "Song", "Artist", 100_000, plays = 0),
                track("b", "Song", "Artist", 100_000, plays = 12),
            ),
        )
        assertEquals("b", groups.single().keep.id.raw)
        assertTrue(groups.single().reason.contains("played 12"))
    }

    @Test
    fun aFavouriteIsKeptOverOneThatIsNot() {
        val groups = Duplicates.find(
            listOf(
                track("a", "Song", "Artist", 100_000, addedAt = 1L),
                track("b", "Song", "Artist", 100_000, favourite = true, addedAt = 5L),
            ),
        )
        assertEquals("b", groups.single().keep.id.raw)
        assertTrue(groups.single().reason.contains("favourite"))
    }

    @Test
    fun withNothingToChooseBetweenThemTheOldestIsKept() {
        val groups = Duplicates.find(
            listOf(
                track("new", "Song", "Artist", 100_000, addedAt = 900L),
                track("old", "Song", "Artist", 100_000, addedAt = 100L),
            ),
        )
        assertEquals("old", groups.single().keep.id.raw)
        assertTrue(groups.single().reason.contains("first"))
    }

    @Test
    fun aLibraryWithNoDuplicatesProducesNothing() {
        val groups = Duplicates.find(
            listOf(
                track("a", "One", "Artist", 100_000),
                track("b", "Two", "Artist", 100_000),
            ),
        )
        assertTrue(groups.isEmpty())
        assertEquals(0, Duplicates.removable(groups))
    }
}
