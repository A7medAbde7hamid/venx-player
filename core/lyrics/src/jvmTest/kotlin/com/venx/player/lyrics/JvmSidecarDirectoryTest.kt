package com.venx.player.lyrics

import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The same reading against a real folder on disk: an Arabic file name with diacritics, and a
 * sidecar written in the encoding Arabic `.lrc` files usually arrive in.
 */
class JvmSidecarDirectoryTest {

    private lateinit var folder: Path
    private val reader = SidecarLyricsReader()

    @Before
    fun setUp() {
        folder = Files.createTempDirectory("venx-lyrics-")
    }

    @After
    fun tearDown() {
        Files.walk(folder).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }

    @Test
    fun readsASidecarBesideAnArabicNamedTrack() {
        Files.write(folder.resolve("03 - يا مسافر.m4a"), ByteArray(0))
        val sidecar = "[ti:يا مسافر]\n[ar:عمرو دياب]\n[length:04:02]\n[00:12.30]أول سطر\n[00:18.05]تاني سطر"
        Files.write(folder.resolve("03 - يَا مْسَافِر.lrc"), sidecar.toByteArray(Charset.forName("windows-1256")))

        val request = LyricsRequest("03 - يا مسافر.m4a", "يا مسافر", "عمرو دياب", 242_000L)
        val result = reader.read(request, JvmSidecarDirectory(folder))

        val lyrics = (result as? LyricsResult.Available)?.lyrics ?: throw AssertionError("expected lyrics, got $result")
        assertEquals("03 - يَا مْسَافِر.lrc", lyrics.sidecarName)
        assertEquals(Timing.SYNCED, lyrics.timing)
        assertEquals("أول سطر", lyrics.lines[0].text)
        assertEquals(12_300L, lyrics.lines[0].startMs)
    }

    @Test
    fun readsAUtf8SidecarWithByteOrderMark() {
        Files.write(folder.resolve("song.mp3"), ByteArray(0))
        val body = "\uFEFF[00:03.00]first"
        Files.write(folder.resolve("song.lrc"), body.toByteArray(Charsets.UTF_8))

        val result = reader.read(LyricsRequest("song.mp3"), JvmSidecarDirectory(folder))

        val lyrics = (result as? LyricsResult.Available)?.lyrics ?: throw AssertionError("expected lyrics, got $result")
        assertEquals("first", lyrics.lines.single().text)
        assertEquals(3_000L, lyrics.lines.single().startMs)
    }

    @Test
    fun aTrackWithNoSidecarIsAnEmptyResult() {
        Files.write(folder.resolve("song.mp3"), ByteArray(0))

        val result = reader.read(LyricsRequest("song.mp3"), JvmSidecarDirectory(folder))

        assertEquals(UnavailableReason.NO_SIDECAR, (result as LyricsResult.Unavailable).reason)
    }

    @Test
    fun aMissingFolderIsAnEmptyResult() {
        val result = reader.read(LyricsRequest("song.mp3"), JvmSidecarDirectory(folder.resolve("gone")))

        assertEquals(UnavailableReason.NO_SIDECAR, (result as LyricsResult.Unavailable).reason)
    }

    @Test
    fun aBinaryFileBesideTheTrackIsNotLyrics() {
        Files.write(folder.resolve("song.mp3"), ByteArray(0))
        Files.write(folder.resolve("song.lrc"), byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x00, 0x04))

        val result = reader.read(LyricsRequest("song.mp3"), JvmSidecarDirectory(folder))

        assertEquals(UnavailableReason.SIDECAR_UNREADABLE, (result as LyricsResult.Unavailable).reason)
    }

    @Test
    fun anEntryNameWithAPathSeparatorIsRefused() {
        Files.write(folder.resolve("song.mp3"), ByteArray(0))
        Files.write(folder.resolve("song.lrc"), "[00:01.00]x".toByteArray(Charsets.UTF_8))
        val directory = JvmSidecarDirectory(folder)

        assertNull(directory.readText("../song.lrc"))
        assertNull(directory.readText("sub/song.lrc"))
        assertTrue(directory.entries().contains("song.lrc"))
    }
}
