package com.venx.player.data

import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HiddenTracksTest {

    private fun tempFile(): File = File.createTempFile("hidden", ".txt").also { it.deleteOnExit() }

    @Test
    fun aRemovedRowIsGoneAndComesBackWhenItIsPutBack() = runBlocking {
        val book = HiddenTracksBook(FileHiddenTracksStore(tempFile()))
        book.restore()
        assertTrue(book.hide(TrackId("a")))
        assertTrue(book.isHidden(TrackId("a")))
        assertTrue(book.unhide(TrackId("a")))
        assertFalse(book.isHidden(TrackId("a")))
    }

    @Test
    fun whatWasRemovedSurvivesARestart() = runBlocking {
        val file = tempFile()
        val first = HiddenTracksBook(FileHiddenTracksStore(file))
        first.restore()
        first.hide(TrackId("a"))
        first.hide(TrackId("b"))

        val second = HiddenTracksBook(FileHiddenTracksStore(file))
        assertEquals(setOf(TrackId("a"), TrackId("b")), second.restore())
    }

    @Test
    fun hidingTwiceIsNotAnErrorAndUndoingTwiceIsNotEither() = runBlocking {
        val book = HiddenTracksBook(FileHiddenTracksStore(tempFile()))
        book.restore()
        assertTrue(book.hide(TrackId("a")))
        assertFalse(book.hide(TrackId("a")))
        assertTrue(book.unhide(TrackId("a")))
        assertFalse(book.unhide(TrackId("a")))
    }

    @Test
    fun anIdWithAwkwardCharactersRoundTrips() = runBlocking {
        val file = tempFile()
        val awkward = TrackId("content://media/external/audio/media/42\twith tab")
        HiddenTracksBook(FileHiddenTracksStore(file)).apply {
            restore()
            hide(awkward)
        }
        val reopened = HiddenTracksBook(FileHiddenTracksStore(file))
        assertEquals(setOf(awkward), reopened.restore())
    }
}
