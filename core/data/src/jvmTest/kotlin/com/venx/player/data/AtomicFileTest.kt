package com.venx.player.data

import com.venx.player.model.PlaylistTrack
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The write every store in this module goes through.
 *
 * What a test can prove here is the shape of the write, not the durability of it: a power loss
 * is not something a unit test can stage. What it can prove is that the temporary file is gone
 * once the write returns, that the named file holds exactly the new text and none of the old
 * one, and that a temporary file left behind by a killed process is never read as data.
 */
class AtomicFileTest {

    private val dir: File = Files.createTempDirectory("venx-atomic").toFile()

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun theTemporaryFileIsGoneWhenTheWriteReturns() {
        val file = File(dir, "data.txt")
        AtomicFile.write(file, "one\n")
        assertTrue(file.isFile)
        assertFalse("no half-written file is left beside it", File(file.path + ".tmp").exists())
        assertEquals("one\n", file.readText())
    }

    @Test
    fun aShorterWriteLeavesNoTailOfTheLongerOne() {
        val file = File(dir, "data.txt")
        AtomicFile.write(file, "a very long first version of the file\n")
        AtomicFile.write(file, "short\n")
        assertEquals("short\n", file.readText())
    }

    @Test
    fun aTemporaryFileLeftByAKilledWriteIsNeverRead() = runBlocking {
        val file = File(dir, "playlists.txt")
        val store = FilePlaylistStore(file)
        store.save(
            listOf(
                com.venx.player.model.Playlist(
                    id = "pl-1",
                    name = "Landed",
                    tracks = listOf(PlaylistTrack(TrackId("a"), "A")),
                    createdAtMs = 1L,
                    updatedAtMs = 1L,
                ),
            ),
        )
        File(file.path + ".tmp").writeText("playlist\tpl-9\t0\t0\tNever written")

        val loaded = store.load()
        assertEquals(listOf("Landed"), loaded.map { it.name })
        assertEquals(listOf(TrackId("a")), loaded.single().tracks.map { it.id })
    }
}
