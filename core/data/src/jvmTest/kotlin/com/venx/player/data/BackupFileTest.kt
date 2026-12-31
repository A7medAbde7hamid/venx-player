package com.venx.player.data

import com.venx.player.model.Backup
import com.venx.player.model.BackupFile
import com.venx.player.model.BackupPlay
import com.venx.player.model.BackupPlaylist
import com.venx.player.model.BackupRead
import com.venx.player.model.BackupTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The backup file: what it writes comes back, and what is not a backup is refused with a reason.
 *
 * The round trip is the whole contract, because the file outlives the app that wrote it. The
 * refusals matter as much: a restore that reads half of a file from a future version and calls it
 * success is worse than one that says no.
 */
class BackupFileTest {

    private val row = BackupTrack(
        path = "Music/Indila/Mini World/01 Dernière danse.mp3",
        title = "Dernière danse",
        artist = "Indila",
        durationMs = 215_000L,
    )

    private fun backup() = Backup(
        createdAtMs = 1_767_000_000_000L,
        settings = com.venx.player.model.AppSettings(
            theme = com.venx.player.model.ThemeChoice.AMOLED,
            language = com.venx.player.model.LanguageChoice.ARABIC,
            reduceMotion = true,
            librarySort = com.venx.player.model.LibrarySort.DATE_ADDED,
            seekStyle = com.venx.player.model.SeekStyle.Ring,
        ),
        favourites = listOf(row),
        playlists = listOf(
            BackupPlaylist(
                id = "p1",
                name = "Late night",
                createdAtMs = 1L,
                updatedAtMs = 2L,
                entries = listOf(row),
            ),
        ),
        plays = listOf(BackupPlay(row, count = 7, lastPlayedMs = 99L)),
        accents = mapOf("mini world\u0000indila" to 0xFFCC2200.toInt()),
    )

    @Test
    fun `a backup comes back as it went in`() {
        val read = BackupFile.parse(BackupFile.write(backup()))
        assertTrue("expected a backup, got $read", read is BackupRead.Read)
        assertEquals(backup(), (read as BackupRead.Read).backup)
    }

    @Test
    fun `the first line says what it is and which version`() {
        val text = BackupFile.write(backup())
        assertEquals("venx-backup\t1", text.lineSequence().first())
    }

    @Test
    fun `a tab or a newline in a name does not break the file`() {
        val awkward = BackupTrack(
            path = "Music/a\tb/c\nd.mp3",
            title = "a\tb",
            artist = "c\nd",
            durationMs = 1L,
        )
        val read = BackupFile.parse(
            BackupFile.write(backup().copy(favourites = listOf(awkward), playlists = emptyList(), plays = emptyList())),
        )
        assertEquals(awkward, (read as BackupRead.Read).backup.favourites.single())
    }

    @Test
    fun `a file that is not a backup is refused, and says why`() {
        val read = BackupFile.parse("hello\nthis is not one\n")
        assertTrue(read is BackupRead.NotABackup)
        assertTrue((read as BackupRead.NotABackup).reason.contains("venx-backup"))
    }

    @Test
    fun `a backup from a newer version is refused rather than half read`() {
        val text = "venx-backup\t2\ncreated\t1\n"
        val read = BackupFile.parse(text)
        assertTrue(read is BackupRead.NotABackup)
        assertTrue((read as BackupRead.NotABackup).reason.contains("newer"))
    }

    @Test
    fun `an empty file is not a backup`() {
        assertTrue(BackupFile.parse("") is BackupRead.NotABackup)
    }

    @Test
    fun `one damaged line costs that line, not the file`() {
        val text = BackupFile.write(backup()) + "fav\tbroken\n" + "nonsense\tline\n"
        val read = BackupFile.parse(text)
        assertTrue(read is BackupRead.Read)
        assertEquals(listOf(row), (read as BackupRead.Read).backup.favourites)
    }

    @Test
    fun `a backup with no settings carries none rather than defaults`() {
        val read = BackupFile.parse(BackupFile.write(backup().copy(settings = null)))
        assertNull((read as BackupRead.Read).backup.settings)
    }
}

/**
 * An entry a playlist still shows although its file is gone.
 *
 * The playlist keeps the label so the gap is visible. A backup that dropped it would make the
 * playlist look shorter than it is, and the person would have no way to tell what had gone.
 */
class BackupKeepsAnEntryWhoseFileIsGone {

    @Test
    fun `an entry with no path keeps its label through the file`() {
        val label = com.venx.player.model.BackupTrack(path = "", title = "Gone", artist = null, durationMs = 0L)
        val backup = Backup(
            createdAtMs = 1L,
            settings = null,
            favourites = emptyList(),
            playlists = listOf(
                BackupPlaylist("p1", "Late night", 1L, 2L, listOf(label)),
            ),
            plays = emptyList(),
            accents = emptyMap(),
        )
        val read = BackupFile.parse(BackupFile.write(backup))
        assertEquals(
            listOf(label),
            (read as BackupRead.Read).backup.playlists.single().entries,
        )
    }
}
