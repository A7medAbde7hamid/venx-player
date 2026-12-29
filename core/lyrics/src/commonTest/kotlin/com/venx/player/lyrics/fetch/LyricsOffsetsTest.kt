package com.venx.player.lyrics.fetch

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

/** The person's own timing adjustment: kept, clamped, and cleared when it is set back to zero. */
class LyricsOffsetsTest {

    private val key = LyricsQuery("Dernière danse", "Indila", "Mini World").key

    @Test
    fun anUntouchedSongIsZero() {
        val dir = Files.createTempDirectory("venx-offsets").toFile()
        try {
            assertEquals(0L, FileLyricsOffsets(java.io.File(dir, "offsets.txt")).offsetFor(key))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun anOffsetSurvivesARestart() {
        val dir = Files.createTempDirectory("venx-offsets").toFile()
        try {
            val file = java.io.File(dir, "offsets.txt")
            FileLyricsOffsets(file).setOffset(key, 300L)

            assertEquals(300L, FileLyricsOffsets(file).offsetFor(key))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun anOffsetIsClampedToFiveSeconds() {
        val dir = Files.createTempDirectory("venx-offsets").toFile()
        try {
            val file = java.io.File(dir, "offsets.txt")
            val offsets = FileLyricsOffsets(file)
            offsets.setOffset(key, 99_000L)

            assertEquals(MAX_LYRICS_OFFSET_MS, offsets.offsetFor(key))
            assertEquals(MAX_LYRICS_OFFSET_MS, FileLyricsOffsets(file).offsetFor(key))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun settingItBackToZeroForgetsIt() {
        val dir = Files.createTempDirectory("venx-offsets").toFile()
        try {
            val file = java.io.File(dir, "offsets.txt")
            val offsets = FileLyricsOffsets(file)
            offsets.setOffset(key, -400L)
            offsets.setOffset(key, 0L)

            assertEquals(0L, FileLyricsOffsets(file).offsetFor(key))
            assertEquals("", file.readText().trim())
        } finally {
            dir.deleteRecursively()
        }
    }
}
