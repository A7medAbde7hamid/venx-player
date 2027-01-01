package com.venx.player.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PastedLyricsTest {

    private fun store(): Pair<FilePastedLyricsStore, File> {
        val dir = File.createTempFile("pasted", "").let { it.delete(); it.mkdirs(); it }
        return FilePastedLyricsStore(File(dir, "pasted")) to dir
    }

    @Test
    fun whatWasPastedIsWhatComesBack() {
        val (store, _) = store()
        store.write("track-1", "[00:01]first line\n[00:05]second line\n")
        assertEquals("[00:01]first line\n[00:05]second line\n", store.read("track-1"))
    }

    @Test
    fun aSongNobodyPastedForHasNothing() {
        val (store, _) = store()
        assertNull(store.read("never-pasted"))
    }

    @Test
    fun deletingIsWhatForgettingIs() {
        val (store, _) = store()
        store.write("track-2", "words")
        store.delete("track-2")
        assertNull(store.read("track-2"))
    }

    @Test
    fun anIdCannotWalkOutOfTheFolder() {
        val (store, root) = store()
        store.write("../../etc/passwd", "words")
        val files = File(root, "pasted").listFiles().orEmpty().map { it.name }
        assertEquals(1, files.size)
        assertTrue(files.single().endsWith(".txt"))
        assertTrue(!files.single().contains("/"))
    }
}
