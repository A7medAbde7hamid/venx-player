package com.venx.player.data

import com.venx.player.model.Playlist
import com.venx.player.model.PlaylistTrack
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The playlist rules, through the file store a person's playlists actually live in.
 *
 * What matters here is not that a list can be written and read - that is the store's job and
 * the round trip below covers it - but the four rules a playlist is easy to get wrong:
 * the same track may appear twice, a removal takes exactly one of them, a move lands where
 * the person dropped it, and a name a person typed survives a restart whatever is in it.
 */
class PlaylistBookTest {

    private val dir: File = Files.createTempDirectory("venx-playlists").toFile()
    private val file = File(dir, "playlists.txt")
    private var clock = 1_000L
    private var counter = 0

    private fun book(): PlaylistBook = PlaylistBook(
        store = FilePlaylistStore(file),
        now = { clock },
        newId = { "pl-${++counter}" },
    )

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aPlaylistIsStillThereAfterARestart() = runBlocking {
        val first = book()
        first.restore()
        val created = first.create("Late night")
        assertNotNull(created)
        first.add(created!!.id, listOf(PlaylistTrack(TrackId("a"), "A"), PlaylistTrack(TrackId("b"), "B")))

        val second = book()
        val loaded = second.restore()
        assertEquals(1, loaded.size)
        assertEquals("Late night", loaded[0].name)
        assertEquals(listOf(TrackId("a"), TrackId("b")), loaded[0].tracks.map { it.id })
        assertEquals("what each entry was called when it was added", listOf("A", "B"), loaded[0].tracks.map { it.label })
        assertEquals(created.id, loaded[0].id)
    }

    @Test
    fun aBlankNameIsRefusedAndChangesNothing() = runBlocking {
        val book = book()
        book.restore()
        assertNull(book.create("   "))
        assertNull(book.create(""))
        assertEquals(emptyList<Playlist>(), book.all())
        assertFalse(file.exists())
    }

    @Test
    fun theSameTrackTwiceIsKeptTwice() = runBlocking {
        val book = book()
        book.restore()
        val id = book.create("Repeat one")!!.id
        book.add(id, listOf(PlaylistTrack(TrackId("a")), PlaylistTrack(TrackId("a"))))
        assertEquals(listOf(TrackId("a"), TrackId("a")), book.byId(id)!!.tracks.map { it.id })

        // The second copy can go without the first: removal is by position, not by track.
        book.removeAt(id, 1)
        assertEquals(listOf(TrackId("a")), book.byId(id)!!.tracks.map { it.id })
    }

    @Test
    fun aMoveLandsWhereItWasDropped() = runBlocking {
        val book = book()
        book.restore()
        val id = book.create("Order")!!.id
        book.add(id, listOf(TrackId("a"), TrackId("b"), TrackId("c"), TrackId("d")).map { PlaylistTrack(it) })

        book.move(id, from = 0, to = 2)
        assertEquals(
            listOf(TrackId("b"), TrackId("c"), TrackId("a"), TrackId("d")),
            book.byId(id)!!.tracks.map { it.id },
        )
        book.move(id, from = 3, to = 0)
        assertEquals(
            listOf(TrackId("d"), TrackId("b"), TrackId("c"), TrackId("a")),
            book.byId(id)!!.tracks.map { it.id },
        )
        // Out of range is clamped, not thrown: a stale index from a screen must not crash.
        book.move(id, from = 0, to = 99)
        assertEquals(
            listOf(TrackId("b"), TrackId("c"), TrackId("a"), TrackId("d")),
            book.byId(id)!!.tracks.map { it.id },
        )
    }

    @Test
    fun addingAtAPositionInsertsThere() = runBlocking {
        val book = book()
        book.restore()
        val id = book.create("Insert")!!.id
        book.add(id, listOf(TrackId("a"), TrackId("c")).map { PlaylistTrack(it) })
        book.add(id, listOf(PlaylistTrack(TrackId("b"))), at = 1)
        assertEquals(listOf(TrackId("a"), TrackId("b"), TrackId("c")), book.byId(id)!!.tracks.map { it.id })
        book.add(id, listOf(PlaylistTrack(TrackId("z"))), at = 99)
        assertEquals(listOf(TrackId("a"), TrackId("b"), TrackId("c"), TrackId("z")), book.byId(id)!!.tracks.map { it.id })
    }

    @Test
    fun renameKeepsTheTracksAndMovesOnlyTheUpdatedStamp() = runBlocking {
        val book = book()
        book.restore()
        val created = book.create("Old name")!!
        book.add(created.id, listOf(PlaylistTrack(TrackId("a"))))
        clock = 5_000L
        val renamed = book.rename(created.id, "  New name  ")
        assertEquals("New name", renamed!!.name)
        assertEquals(listOf(TrackId("a")), renamed.tracks.map { it.id })
        assertEquals(1_000L, renamed.createdAtMs)
        assertEquals(5_000L, renamed.updatedAtMs)
    }

    @Test
    fun deletingOnePlaylistLeavesTheOthersWhole() = runBlocking {
        val book = book()
        book.restore()
        val one = book.create("One")!!.id
        val two = book.create("Two")!!.id
        book.add(one, listOf(PlaylistTrack(TrackId("a"))))
        book.add(two, listOf(PlaylistTrack(TrackId("b"))))
        assertTrue(book.delete(one))
        assertFalse(book.delete(one))
        assertEquals(listOf("Two"), book.all().map { it.name })
        assertEquals(listOf(TrackId("b")), book.byId(two)!!.tracks.map { it.id })
    }

    @Test
    fun aNameWithTabsNewlinesAndArabicSurvivesARestart() = runBlocking {
        val awkward = "ليلة\tهدوء\\nسطر\nnew line\r"
        val book = book()
        book.restore()
        val id = book.create(awkward)!!.id
        book.add(id, listOf(PlaylistTrack(TrackId("a"))))

        val reopened = book().restore().single()
        assertEquals(awkward.trim(), reopened.name)
        assertEquals(listOf(TrackId("a")), reopened.tracks.map { it.id })
    }

    @Test
    fun aMissingFileIsNoPlaylistsRatherThanAFailure() = runBlocking {
        assertEquals(emptyList<Playlist>(), book().restore())
    }

    @Test
    fun oneDamagedLineCostsOneEntryAndNotTheFile() = runBlocking {
        file.writeText(
            """
            playlist	pl-1	10	20	Good
            track	pl-1	a	A
            track	pl-1
            nonsense line
            playlist	pl-2	30	40	Also good
            track	pl-2	b
            """.trimIndent() + "\n",
        )
        val loaded = book().restore()
        assertEquals(listOf("Good", "Also good"), loaded.map { it.name })
        assertEquals(listOf(TrackId("a")), loaded[0].tracks.map { it.id })
        assertEquals(listOf(TrackId("b")), loaded[1].tracks.map { it.id })
    }
    // ---- the undo of a removal and of a delete ----

    @Test
    fun anUndoneRemovalPutsTheEntryBackAtItsIndexNotAtTheEnd() = runBlocking {
        val book = book()
        book.restore()
        val playlist = book.create("Night")!!
        val entries = listOf("a", "b", "c", "d").map { PlaylistTrack(TrackId(it), it) }
        book.add(playlist.id, entries)

        assertNotNull(book.removeAt(playlist.id, 1))
        assertEquals(listOf("a", "c", "d"), book.byId(playlist.id)!!.tracks.map { it.id.raw })

        assertTrue("the removal left something to undo", book.undo())
        assertEquals(
            "the entry is back where it was, not at the end of a list somebody ordered by hand",
            listOf("a", "b", "c", "d"),
            book.byId(playlist.id)!!.tracks.map { it.id.raw },
        )
        assertNull("and the undo is spent", book.undoable)
        assertFalse("a second undo has nothing to do", book.undo())
    }

    @Test
    fun anUndoneDeletePutsThePlaylistBackWhereItWasInTheList() = runBlocking {
        val book = book()
        book.restore()
        val first = book.create("First")!!
        val second = book.create("Second")!!
        book.create("Third")

        assertTrue(book.delete(second.id))
        assertEquals(listOf("First", "Third"), book.all().map { it.name })

        assertTrue(book.undo())
        assertEquals(
            "back in the middle, where it was, not at the end",
            listOf("First", "Second", "Third"),
            book.all().map { it.name },
        )
        assertEquals("and it is the same playlist", second.id, book.all()[1].id)
        assertEquals("including what was in it", second.tracks, book.all()[1].tracks)
    }

    @Test
    fun undoingNothingSaysSoRatherThanInventingAnEdit() = runBlocking {
        val book = book()
        book.restore()
        book.create("Only")
        assertFalse(book.undo())
        assertEquals(listOf("Only"), book.all().map { it.name })
    }
}
