package com.venx.player.data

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
 * The favourite flag: it flips, it is on disk before the call returns, and it survives a restart.
 *
 * The rest of the behaviour lives where the flag is used - the list is the flagged tracks in
 * library order, and the chip counts them in the surface it filters - so what is proven here is
 * the part a screen cannot check for itself: that a toggle is durable and that nothing about it
 * is order-dependent.
 */
class FavouritesBookTest {

    private val dir: File = Files.createTempDirectory("venx-favourites").toFile()
    private val file = File(dir, "favourites.txt")

    private fun book() = FavouritesBook(FileFavouritesStore(file))

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aToggleIsOnDiskBeforeTheCallReturns() = runBlocking {
        val first = book()
        first.restore()
        assertTrue(first.toggle(TrackId("a")))

        // A second book reads the file the first one wrote: this is the restart, without one.
        val second = book()
        assertEquals(setOf(TrackId("a")), second.restore())
        assertTrue(second.isFavourite(TrackId("a")))
    }

    @Test
    fun togglingTwiceLeavesNothingBehind() = runBlocking {
        val book = book()
        book.restore()
        assertTrue(book.toggle(TrackId("a")))
        assertFalse(book.toggle(TrackId("a")))
        assertEquals(emptySet<TrackId>(), book.all())
        assertEquals(emptySet<TrackId>(), book().restore())
    }

    @Test
    fun theOrderOfTheFlagsIsNotTheOrderOfTheList() = runBlocking {
        val book = book()
        book.restore()
        book.toggle(TrackId("c"))
        book.toggle(TrackId("a"))
        book.toggle(TrackId("b"))
        // A set, and a list order that comes from the library rather than from when a person
        // pressed the heart: nothing here may depend on the sequence.
        assertEquals(setOf(TrackId("a"), TrackId("b"), TrackId("c")), book().restore())
    }

    @Test
    fun settingTheSameValueWritesNothingNew() = runBlocking {
        val book = book()
        book.restore()
        book.set(TrackId("a"), true)
        val first = file.readText()
        book.set(TrackId("a"), true)
        assertEquals(first, file.readText())
        assertEquals(setOf(TrackId("a")), book().restore())
    }

    @Test
    fun aMissingFileIsNoFavouritesRatherThanAFailure() = runBlocking {
        assertEquals(emptySet<TrackId>(), book().restore())
    }

    @Test
    fun anIdWithAwkwardCharactersSurvives() = runBlocking {
        val awkward = TrackId("content://media/external/audio/media/42\tx\ny")
        val book = book()
        book.restore()
        book.toggle(awkward)
        assertEquals(setOf(awkward), book().restore())
    }

    @Test
    fun aDamagedLineIsSkippedAndTheRestSurvive() = runBlocking {
        file.writeText("fav\ta\nnonsense\nfav\t\nfav\tb\n")
        assertEquals(setOf(TrackId("a"), TrackId("b")), book().restore())
    }
}

/** A bulk change is one write, not one per row: half a selection on disk is not a state. */
class FavouritesBulkTest {

    private class CountingStore(private val inner: FavouritesStore = MemoryFavourites()) : FavouritesStore {
        var saves = 0
        override suspend fun load(): Set<TrackId> = inner.load()
        override suspend fun save(favourites: Set<TrackId>) {
            saves++
            inner.save(favourites)
        }
    }

    private class MemoryFavourites : FavouritesStore {
        private var set: Set<TrackId> = emptySet()
        override suspend fun load(): Set<TrackId> = set
        override suspend fun save(favourites: Set<TrackId>) { set = favourites }
    }

    @Test
    fun `many rows are flagged in one save`() = runBlocking {
        val store = CountingStore()
        val book = FavouritesBook(store)
        book.restore()
        val ids = (1..5).map { TrackId("media:$it") }
        book.setAll(ids, true)
        assertEquals(1, store.saves)
        assertEquals(ids.toSet(), book.all())
    }

    @Test
    fun `many rows are cleared in one save`() = runBlocking {
        val store = CountingStore()
        val book = FavouritesBook(store)
        book.restore()
        val ids = (1..5).map { TrackId("media:$it") }
        book.setAll(ids, true)
        val before = store.saves
        book.setAll(ids, false)
        assertEquals(before + 1, store.saves)
        assertTrue(book.all().isEmpty())
    }

    @Test
    fun `a bulk change that changes nothing does not write`() = runBlocking {
        val store = CountingStore()
        val book = FavouritesBook(store)
        book.restore()
        book.setAll((1..3).map { TrackId("media:$it") }, true)
        val before = store.saves
        book.setAll((1..3).map { TrackId("media:$it") }, true)
        assertEquals(before, store.saves)
    }
}
