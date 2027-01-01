package com.venx.player.data

import com.venx.player.model.DurationMs
import com.venx.player.model.MatchKind
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uImportTest {

    private fun track(id: String, path: String, title: String) = Track(
        id = TrackId(id),
        title = title,
        artist = null,
        album = null,
        albumArtist = null,
        folder = null,
        relPath = path,
        duration = DurationMs(1_000),
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
        fileName = path.substringAfterLast('/'),
    )

    private val library = listOf(
        track("t1", "Music/Indila/Derniere danse.mp3", "Dernière danse"),
        track("t2", "Music/Wegz/اسياد الصوت.mp3", "أسياد الصوت"),
    )

    @Test
    fun aDirectiveDescribesTheLineUnderItAndIsNotItselfAnEntry() {
        val entries = M3uImport.parse("#EXTM3U\n#EXTINF:213,Dernière danse\nMusic/Indila/Derniere danse.mp3\n")
        assertEquals(1, entries.size)
        assertEquals("Music/Indila/Derniere danse.mp3", entries.single().path)
        assertEquals("Dernière danse", entries.single().title)
    }

    @Test
    fun theFileOrderIsThePlaylistOrder() {
        val entries = M3uImport.parse("b.mp3\na.mp3\n")
        assertEquals(listOf("b.mp3", "a.mp3"), entries.map { it.path })
    }

    @Test
    fun aPathFromAnotherPhoneStillFindsTheSong() {
        val entries = M3uImport.parse("/storage/emulated/0/Music/Indila/Derniere danse.mp3\n")
        val match = M3uImport.match(entries, library).single()
        assertEquals(MatchKind.PATH, match.kind)
        assertEquals("t1", match.track?.raw)
    }

    @Test
    fun aLineThatNamesNothingIsKeptWithItsLabelRatherThanDropped() {
        val entries = M3uImport.parse("#EXTINF:100,Gone\nMusic/Nobody/gone.mp3\n")
        val match = M3uImport.match(entries, library).single()
        assertNull(match.track)
        assertEquals(MatchKind.MISSING, match.kind)
        assertEquals("Gone", match.label)
    }

    @Test
    fun aBareFileNameFindsTheSongByItsName() {
        val entries = M3uImport.parse("derniere danse.mp3\n")
        val match = M3uImport.match(entries, library).single()
        assertEquals(MatchKind.EXACT, match.kind)
        assertEquals("t1", match.track?.raw)
    }

    @Test
    fun windowsSeparatorsAreTheSameAsUnixOnes() {
        val entries = M3uImport.parse("Music\\Indila\\Derniere danse.mp3\n")
        val match = M3uImport.match(entries, library).single()
        assertEquals(MatchKind.PATH, match.kind)
        assertEquals("t1", match.track?.raw)
    }

    @Test
    fun onlyTheEntriesThatNameATrackBecomeRows() {
        val entries = M3uImport.parse("Music/Indila/Derniere danse.mp3\nMusic/Nobody/gone.mp3\n")
        val rows = M3uImport.toPlaylistTracks(M3uImport.match(entries, library))
        assertEquals(1, rows.size)
        assertEquals("t1", rows.single().id.raw)
    }
}
