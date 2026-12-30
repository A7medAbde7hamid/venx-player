package com.venx.player.data

import com.venx.player.model.LibrarySnapshotEntry
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The snapshot file: what a scan leaves behind for the next one to compare against.
 *
 * Two rules: a missing file is an empty snapshot rather than a failure - a first launch has
 * nothing to compare - and a name with a tab or a newline in it cannot break the file's shape.
 */
class LibrarySnapshotStoreTest {

    private val dir: File = Files.createTempDirectory("venx-snapshot").toFile()
    private val file = File(dir, "library.tsv")

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun whatWasSavedIsWhatComesBack() = runBlocking {
        val store = FileLibrarySnapshotStore(file)
        val entries = listOf(
            LibrarySnapshotEntry(TrackId("a"), "Dernière danse", "Indila"),
            LibrarySnapshotEntry(TrackId("b"), "بطة", null),
        )
        store.save(entries)
        assertEquals(entries, store.load())
    }

    @Test
    fun aMissingFileIsAnEmptySnapshotRatherThanAFailure() = runBlocking {
        assertTrue(FileLibrarySnapshotStore(File(dir, "nothing-here")).load().isEmpty())
    }

    @Test
    fun aNameWithATabOrANewlineCannotBreakTheShape() = runBlocking {
        val store = FileLibrarySnapshotStore(file)
        store.save(listOf(LibrarySnapshotEntry(TrackId("a"), "one\ttwo\nthree", "artist\twith\ttabs")))
        val loaded = store.load()
        assertEquals("one row, not three", 1, loaded.size)
        assertEquals("the id is intact", TrackId("a"), loaded[0].id)
        assertEquals("and the name is flattened rather than lost", "one two three", loaded[0].title)
    }

    @Test
    fun savingAgainReplacesTheSnapshotRatherThanAppendingToIt() = runBlocking {
        val store = FileLibrarySnapshotStore(file)
        store.save(listOf(LibrarySnapshotEntry(TrackId("a"), "One", null)))
        store.save(listOf(LibrarySnapshotEntry(TrackId("b"), "Two", null)))
        assertEquals(listOf(TrackId("b")), store.load().map { it.id })
    }
}
