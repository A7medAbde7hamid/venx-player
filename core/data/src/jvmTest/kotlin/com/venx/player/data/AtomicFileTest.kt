package com.venx.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The whole-file write, under the thing that actually happens on a phone: two saves of the same
 * file at once.
 *
 * The first version of this wrote through one fixed `<file>.tmp`, so two writers shared it and
 * the loser's rename threw `NoSuchFileException`. It cost ten instrumented tests before anyone
 * looked, which is the reason this test exists rather than a comment.
 */
class AtomicFileTest {

    private fun tempFile(): File =
        File(Files.createTempDirectory("venx-atomic").toFile(), "store.txt")

    @Test
    fun `two writers at once leave one of the two texts and no debris`() = runBlocking {
        val file = tempFile()
        val texts = (1..16).map { "writer-$it" }
        texts.map { text ->
            async(Dispatchers.IO) {
                repeat(20) { AtomicFile.write(file, text) }
            }
        }.awaitAll()

        val finalText = file.readText()
        assertTrue("the file holds one writer's text, got '$finalText'", finalText in texts)
        val leftovers = file.parentFile!!.listFiles()!!.filter { it.name.contains(".tmp.") }
        assertEquals("no temporary file survives a successful write", 0, leftovers.size)
    }

    @Test
    fun `a plain write still lands whole`() {
        val file = tempFile()
        AtomicFile.write(file, "one")
        assertEquals("one", file.readText())
        AtomicFile.write(file, "two")
        assertEquals("two", file.readText())
    }
}
