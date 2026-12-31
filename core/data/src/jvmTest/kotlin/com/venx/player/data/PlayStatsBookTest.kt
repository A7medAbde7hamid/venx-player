package com.venx.player.data

import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The play counts on disk: the first play, a second play of the same song, a reload, and a file
 * somebody has edited.
 */
class PlayStatsBookTest {

    private fun tempFile(): File =
        File(Files.createTempDirectory("venx-playstats").toFile(), "playstats.txt")

    @Test
    fun `a first play is one, and the second is two`() = runBlocking {
        val file = tempFile()
        val book = PlayStatsBook(FilePlayStatsStore(file))
        book.restore()
        assertEquals(1, book.record(TrackId("media:1"), 1_000L).count)
        val second = book.record(TrackId("media:1"), 2_000L)
        assertEquals(2, second.count)
        assertEquals(2_000L, second.lastPlayedMs)
    }

    @Test
    fun `a count survives being reloaded`() = runBlocking {
        val file = tempFile()
        PlayStatsBook(FilePlayStatsStore(file)).apply {
            restore()
            record(TrackId("media:1"), 5_000L)
            record(TrackId("media:1"), 6_000L)
            record(TrackId("media:2"), 7_000L)
        }
        val reopened = PlayStatsBook(FilePlayStatsStore(file))
        val stats = reopened.restore().associateBy { it.trackId }
        assertEquals(2, stats.getValue(TrackId("media:1")).count)
        assertEquals(6_000L, stats.getValue(TrackId("media:1")).lastPlayedMs)
        assertEquals(1, stats.getValue(TrackId("media:2")).count)
    }

    @Test
    fun `a line nobody can read is skipped, not fatal`() = runBlocking {
        val file = tempFile()
        file.writeText(
            """
            play	media:1	3	1000
            this line is nonsense
            play	media:2	notanumber	1000
            play	media:3	0	1000

            """.trimIndent(),
        )
        val stats = PlayStatsBook(FilePlayStatsStore(file)).restore()
        assertEquals(listOf(TrackId("media:1")), stats.map { it.trackId })
        assertNull(stats.firstOrNull { it.trackId == TrackId("media:2") })
    }
}
