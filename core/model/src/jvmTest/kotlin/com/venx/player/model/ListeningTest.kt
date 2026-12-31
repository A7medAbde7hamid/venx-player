package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the play counts add up to: which rows count, how ties break, and what an artist's total is. */
class ListeningTest {

    private fun track(id: String, title: String = id, artist: String? = "Indila") = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = "Mini World",
        albumArtist = null,
        folder = "Music/",
        relPath = "content://media/audio/$id",
        duration = DurationMs(200_000L),
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    private fun stat(id: String, count: Int, last: Long?) = PlayStat(TrackId(id), count, last)

    @Test
    fun `a row nobody has played is not in the statistics`() {
        val rows = Listening.played(
            listOf(track("a"), track("b")),
            listOf(stat("a", 2, 1_000L)),
        )
        assertEquals(listOf("a"), rows.map { it.track.id.raw })
    }

    @Test
    fun `most played first, and a tie goes to the one heard most recently`() {
        val rows = Listening.played(
            listOf(track("a"), track("b"), track("c")),
            listOf(stat("a", 1, 1_000L), stat("b", 3, 500L), stat("c", 1, 9_000L)),
        )
        assertEquals(listOf("b", "c", "a"), rows.map { it.track.id.raw })
    }

    @Test
    fun `an artist's plays are every play of every row they wrote`() {
        val rows = Listening.played(
            listOf(track("a"), track("b"), track("c", artist = "Fairuz")),
            listOf(stat("a", 2, 1L), stat("b", 3, 2L), stat("c", 4, 3L)),
        )
        val artists = Listening.artists(rows)
        // Indila: 2 + 3 across two rows. Fairuz: 4 on one. The artist with the most plays leads.
        assertEquals(listOf("Indila", "Fairuz"), artists.map { it.artist })
        assertEquals(5, artists.first().plays)
        assertEquals(2, artists.first().trackCount)
        assertEquals(4, artists.last().plays)
    }

    @Test
    fun `a row with no artist adds to nobody`() {
        val rows = Listening.played(
            listOf(track("a", artist = null), track("b", artist = "   ")),
            listOf(stat("a", 5, 1L), stat("b", 5, 2L)),
        )
        assertTrue(Listening.artists(rows).isEmpty())
    }

    @Test
    fun `the total is every play of every row`() {
        val rows = Listening.played(
            listOf(track("a"), track("b")),
            listOf(stat("a", 2, 1L), stat("b", 3, 2L)),
        )
        assertEquals(5, Listening.totalPlays(rows))
    }
}
