package com.venx.player.data

import com.venx.player.model.Backup
import com.venx.player.model.BackupPlay
import com.venx.player.model.BackupPlaylist
import com.venx.player.model.BackupTrack
import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a restore adds, and what it leaves alone.
 *
 * Every test here is about not losing something. The backup is from another phone, so its rows
 * carry that phone's ids and its paths; the library here is this phone's, and finding the row is
 * the whole job.
 */
class RestoreTest {

    private fun track(id: String, title: String, artist: String?, durationMs: Long, path: String) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = "Mini World",
        albumArtist = artist,
        folder = "Music",
        relPath = path,
        duration = DurationMs(durationMs),
        trackNo = 1,
        discNo = 1,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    private val here = track(
        id = "media:41",
        title = "Dernière danse",
        artist = "Indila",
        durationMs = 215_000L,
        path = "Music/Indila/01 Dernière danse.mp3",
    )

    private fun row(path: String = "Music/Indila/01 Dernière danse.mp3") = BackupTrack(
        path = path,
        title = "Dernière danse",
        artist = "Indila",
        durationMs = 215_000L,
    )

    private fun backup(
        favourites: List<BackupTrack> = listOf(row()),
        playlists: List<BackupPlaylist> = emptyList(),
        plays: List<BackupPlay> = emptyList(),
        accents: Map<String, Int> = emptyMap(),
    ) = Backup(
        createdAtMs = 1L,
        settings = null,
        favourites = favourites,
        playlists = playlists,
        plays = plays,
        accents = accents,
    )

    @Test
    fun `a row is found by the path it had on the other phone`() {
        val plan = Restore.plan(backup(), listOf(here), emptySet(), emptyList(), emptyMap(), emptyMap())
        assertEquals(listOf(here.id), plan.favourites)
    }

    @Test
    fun `a row moved to another folder is found by its title, artist and length`() {
        val moved = row(path = "SD/backup/Indila - Dernière danse.mp3")
        val plan = Restore.plan(backup(favourites = listOf(moved)), listOf(here), emptySet(), emptyList(), emptyMap(), emptyMap())
        assertEquals(listOf(here.id), plan.favourites)
    }

    @Test
    fun `a row with no length is found by title and artist alone`() {
        // Every row in the browser build's backup is like this: the old app never kept a length.
        val fromOldApp = row(path = "Music/old/whatever.mp3").copy(durationMs = 0L)
        val plan = Restore.plan(
            backup(favourites = listOf(fromOldApp)),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            emptyMap(),
        )
        assertEquals(listOf(here.id), plan.favourites)
    }

    @Test
    fun `a row that is not on this phone is not ticked and does not throw`() {
        val absent = row(path = "Music/Someone Else/02 Other song.mp3").copy(title = "Other song")
        val plan = Restore.plan(backup(favourites = listOf(absent)), listOf(here), emptySet(), emptyList(), emptyMap(), emptyMap())
        assertTrue(plan.favourites.isEmpty())
    }

    @Test
    fun `a favourite already ticked is not ticked twice`() {
        val plan = Restore.plan(backup(), listOf(here), setOf(here.id), emptyList(), emptyMap(), emptyMap())
        assertTrue(plan.favourites.isEmpty())
    }

    @Test
    fun `a playlist already here by name is left alone rather than merged into`() {
        val playlist = BackupPlaylist("p1", "Late night", 1L, 2L, listOf(row()))
        val plan = Restore.plan(
            backup(favourites = emptyList(), playlists = listOf(playlist)),
            listOf(here),
            emptySet(),
            listOf("late night"),
            emptyMap(),
            emptyMap(),
        )
        assertTrue(plan.playlists.isEmpty())
        assertEquals(listOf("Late night"), plan.playlistsAlreadyHere)
    }

    @Test
    fun `a new playlist keeps its order and its entries that were not found keep their labels`() {
        val missing = row(path = "Music/Gone/99 Gone.mp3").copy(title = "Gone")
        val playlist = BackupPlaylist("p1", "Late night", 1L, 2L, listOf(row(), missing, row()))
        val plan = Restore.plan(
            backup(favourites = emptyList(), playlists = listOf(playlist)),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            emptyMap(),
        )
        val planned = plan.playlists.single()
        assertEquals(listOf(here.id, here.id), planned.entries)
        assertEquals(listOf("Gone"), planned.unplaced)
        assertEquals(1, plan.entriesUnplaced)
    }

    @Test
    fun `a play count only moves up`() {
        val plays = listOf(BackupPlay(row(), 3, 10L), BackupPlay(row().copy(path = "x", title = "Dernière danse"), 9, 20L))
        val plan = Restore.plan(
            backup(favourites = emptyList(), plays = plays),
            listOf(here),
            emptySet(),
            emptyList(),
            mapOf(here.id to 5),
            emptyMap(),
        )
        assertEquals(listOf(PlannedPlay(here.id, 9, 20L)), plan.plays)
    }

    @Test
    fun `an album colour already here is not replaced`() {
        val plan = Restore.plan(
            backup(favourites = emptyList(), accents = mapOf("a" to 1, "b" to 2)),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            mapOf("a" to 99),
        )
        assertEquals(mapOf("b" to 2), plan.accents)
    }

    @Test
    fun `settings that are already here are not in the plan`() {
        val settings = com.venx.player.model.AppSettings(theme = com.venx.player.model.ThemeChoice.INK)
        val plan = Restore.plan(
            backup(favourites = emptyList()).copy(settings = settings),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            emptyMap(),
            currentSettings = settings,
        )
        assertNull(plan.settings)
        assertTrue("a restore of this phone's own backup has nothing to do", plan.isEmpty)
    }

    @Test
    fun `settings that differ are in the plan`() {
        val mine = com.venx.player.model.AppSettings(theme = com.venx.player.model.ThemeChoice.INK)
        val theirs = com.venx.player.model.AppSettings(theme = com.venx.player.model.ThemeChoice.AMOLED)
        val plan = Restore.plan(
            backup(favourites = emptyList()).copy(settings = theirs),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            emptyMap(),
            currentSettings = mine,
        )
        assertEquals(theirs, plan.settings)
    }

    @Test
    fun `the summary says what will be added and that nothing is removed`() {
        val playlist = BackupPlaylist("p1", "Late night", 1L, 2L, listOf(row()))
        val plan = Restore.plan(
            backup(playlists = listOf(playlist)),
            listOf(here),
            emptySet(),
            emptyList(),
            emptyMap(),
            emptyMap(),
        )
        assertEquals("This will add 1 favourite, 1 playlist. Nothing is removed.", plan.summary())
    }

    @Test
    fun `a backup with nothing new says so`() {
        val plan = Restore.plan(backup(), listOf(here), setOf(here.id), emptyList(), emptyMap(), emptyMap())
        assertTrue(plan.isEmpty)
        assertEquals("Nothing to restore: this phone already has all of it.", plan.summary())
    }
}
