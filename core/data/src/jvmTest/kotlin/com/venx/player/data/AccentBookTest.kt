package com.venx.player.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The accents on disk: one colour per album, found again after a reload, and a file somebody has
 * edited.
 *
 * The point of the store is that the extraction runs once per album rather than once per play, so
 * the thing worth testing is that the colour comes back exactly - a colour that comes back
 * different is a theme that changes for no reason when the app restarts.
 */
class AccentBookTest {

    private fun tempFile(): File =
        File(Files.createTempDirectory("venx-accents").toFile(), "accents.txt")

    private val red = 0xFFCC2200.toInt()
    private val blue = 0xFF2244CC.toInt()

    @Test
    fun `a colour put for an album comes back after a reload`() = runBlocking {
        val file = tempFile()
        AccentBook(FileAccentStore(file)).apply {
            restore()
            put("abbey road\u0000the beatles", red)
        }
        val reopened = AccentBook(FileAccentStore(file))
        assertEquals(mapOf("abbey road\u0000the beatles" to red), reopened.restore())
    }

    @Test
    fun `an album that has no colour yet is null rather than a guess`() = runBlocking {
        val book = AccentBook(FileAccentStore(tempFile()))
        book.restore()
        assertNull(book.get("abbey road\u0000the beatles"))
    }

    @Test
    fun `two albums keep their own colours`() = runBlocking {
        val file = tempFile()
        AccentBook(FileAccentStore(file)).apply {
            restore()
            put("one\u0000artist", red)
            put("two\u0000artist", blue)
        }
        val reopened = AccentBook(FileAccentStore(file))
        reopened.restore()
        assertEquals(red, reopened.get("one\u0000artist"))
        assertEquals(blue, reopened.get("two\u0000artist"))
    }

    @Test
    fun `a tab or a newline in an album name does not split the line`() = runBlocking {
        val file = tempFile()
        val awkward = "songs\twith\nboth\u0000an artist"
        AccentBook(FileAccentStore(file)).apply {
            restore()
            put(awkward, red)
        }
        val reopened = AccentBook(FileAccentStore(file))
        assertEquals(mapOf(awkward to red), reopened.restore())
    }

    @Test
    fun `a line that is not an accent is ignored, not fatal`() = runBlocking {
        val file = tempFile()
        file.parentFile?.mkdirs()
        file.writeText("accent\talbum\u0000artist\t$red\nnot an accent line\naccent\tbroken\n")
        val book = AccentBook(FileAccentStore(file))
        assertEquals(mapOf("album\u0000artist" to red), book.restore())
    }

    @Test
    fun `putting the same colour twice writes nothing new`() = runBlocking {
        val file = tempFile()
        val book = AccentBook(FileAccentStore(file))
        book.restore()
        book.put("album\u0000artist", red)
        val afterFirst = file.readText()
        book.put("album\u0000artist", red)
        assertEquals(afterFirst, file.readText())
    }
}
