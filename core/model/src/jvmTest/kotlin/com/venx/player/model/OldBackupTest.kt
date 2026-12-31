package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The browser build's backup, read.
 *
 * The shape is taken from that app's own `js/backup.js`: `app: "venx"`, `version: 1`, tracks keyed
 * by the path the browser saw, playlists as lists of those keys, and a settings object of short
 * enum names. Everything here is about refusing a file that is not one, and carrying across what
 * can be carried.
 */
class OldBackupTest {

    private val document = """
        {
          "app": "venx",
          "version": 1,
          "tracks": [
            {"key": "Music/Indila/01 Dernière danse.mp3", "title": "Dernière danse", "artist": "Indila", "fav": true, "playCount": 12},
            {"key": "Music/Indila/02 Tourner.mp3", "title": "Tourner dans le vide", "artist": "Indila", "fav": false, "playCount": 0}
          ],
          "playlists": [
            {"name": "Late night", "trackKeys": ["Music/Indila/01 Dernière danse.mp3", "Music/Indila/02 Tourner.mp3"]}
          ],
          "settings": {"theme": "amoled", "lang": "ar", "sort": "added", "seek": "ring", "accent": "art"}
        }
    """.trimIndent()

    @Test
    fun `a backup from the browser build reads as one`() {
        val read = OldBackup.parse(document)
        assertTrue("expected a backup, got $read", read is OldBackupRead.Read)
        val backup = (read as OldBackupRead.Read).backup
        assertEquals(1, backup.favourites.size)
        assertEquals("Dernière danse", backup.favourites.single().title)
        assertEquals(1, backup.playlists.size)
        assertEquals(2, backup.playlists.single().entries.size)
        assertEquals(12, backup.plays.single().count)
    }

    @Test
    fun `a row carries no length, because the old app never kept one`() {
        val backup = (OldBackup.parse(document) as OldBackupRead.Read).backup
        assertEquals(0L, backup.favourites.single().durationMs)
    }

    @Test
    fun `the settings that exist on both sides come across`() {
        val settings = (OldBackup.parse(document) as OldBackupRead.Read).backup.settings
        assertEquals(ThemeChoice.AMOLED, settings?.theme)
        assertEquals(LanguageChoice.ARABIC, settings?.language)
        assertEquals(LibrarySort.DATE_ADDED, settings?.librarySort)
        assertEquals(SeekStyle.Ring, settings?.seekStyle)
    }

    @Test
    fun `a seek shape this build does not have is left at the default rather than bent into one`() {
        val text = """{"app":"venx","version":1,"tracks":[],"settings":{"seek":"side"}}"""
        val settings = (OldBackup.parse(text) as OldBackupRead.Read).backup.settings
        assertEquals(SeekStyle.Bar, settings?.seekStyle)
    }

    @Test
    fun `a file from another app is refused`() {
        val read = OldBackup.parse("""{"app":"something","version":1,"tracks":[]}""")
        assertTrue(read is OldBackupRead.NotOne)
    }

    @Test
    fun `a version this build does not read is refused, with the version in the reason`() {
        val read = OldBackup.parse("""{"app":"venx","version":7,"tracks":[]}""")
        assertTrue(read is OldBackupRead.NotOne)
        assertTrue((read as OldBackupRead.NotOne).reason.contains("7"))
    }

    @Test
    fun `a broken document is refused rather than half read`() {
        assertTrue(OldBackup.parse("""{"app":"venx","version":1,"tracks":[""") is OldBackupRead.NotOne)
        assertTrue(OldBackup.parse("not json at all") is OldBackupRead.NotOne)
        assertTrue(OldBackup.parse("") is OldBackupRead.NotOne)
    }

    @Test
    fun `a playlist keeps the order of its keys`() {
        val backup = (OldBackup.parse(document) as OldBackupRead.Read).backup
        assertEquals(
            listOf("Dernière danse", "Tourner dans le vide"),
            backup.playlists.single().entries.map { it.title },
        )
    }

    @Test
    fun `a track with no title falls back to the name in its path`() {
        val text = """{"app":"venx","version":1,"tracks":[{"key":"Music/x/09 Unknown.mp3","fav":true}]}"""
        val backup = (OldBackup.parse(text) as OldBackupRead.Read).backup
        assertEquals("09 Unknown.mp3", backup.favourites.single().title)
        assertNull(backup.favourites.single().artist)
    }

    @Test
    fun `a file with no settings carries none`() {
        val text = """{"app":"venx","version":1,"tracks":[]}"""
        assertNull((OldBackup.parse(text) as OldBackupRead.Read).backup.settings)
    }
}
