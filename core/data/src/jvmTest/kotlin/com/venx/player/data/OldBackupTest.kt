package com.venx.player.data

import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OldBackupTest {

    private fun track(id: String, path: String, title: String) = Track(
        id = TrackId(id), title = title, artist = null, album = null, albumArtist = null,
        folder = null, relPath = path, duration = DurationMs(1_000), trackNo = null, discNo = null,
        addedAtMs = 0L, playCount = 0, playedAtMs = null, favourite = false,
        fileName = path.substringAfterLast('/'),
    )

    private val library = listOf(
        track("t1", "Music/Indila/Derniere danse.mp3", "Dernière danse"),
        track("t2", "Music/Wegz/asyaad.mp3", "أسياد الصوت"),
    )

    private val file = """
        {"app":"venx","version":1,
         "tracks":[
           {"key":"Music/Indila/Derniere danse.mp3","title":"Dernière danse","fav":true},
           {"key":"Music/Wegz/asyaad.mp3","title":"أسياد الصوت"},
           {"key":"Music/Gone/lost.mp3","title":"Lost"}
         ],
         "playlists":[{"name":"Late night","trackKeys":["Music/Wegz/asyaad.mp3","Music/Gone/lost.mp3"]}],
         "settings":{"theme":"ink"}}
    """.trimIndent()

    @Test
    fun aVersionOneVenxBackupIsRead() {
        val backup = OldBackupImport.read(file)
        assertEquals(listOf("Music/Indila/Derniere danse.mp3"), backup?.favouriteKeys)
        assertEquals(1, backup?.playlists?.size)
        assertEquals("Late night", backup?.playlists?.first()?.name)
        assertEquals(3, backup?.trackRows)
    }

    @Test
    fun aFileThatIsNotAVenxBackupIsRefusedRatherThanGuessedAt() {
        assertNull(OldBackupImport.read("""{"app":"other","version":1,"tracks":[]}"""))
        assertNull(OldBackupImport.read("""{"app":"venx","version":2,"tracks":[]}"""))
        assertNull(OldBackupImport.read("not json at all"))
        assertNull(OldBackupImport.read("""{"app":"venx","version":1}"""))
    }

    @Test
    fun thePlanSaysWhatItWouldDoBeforeItDoesIt() {
        val backup = OldBackupImport.read(file)!!
        val plan = OldBackupImport.plan(backup, library)
        assertEquals(listOf("t1"), plan.favourites.map { it.raw })
        assertEquals(1, plan.playlists.size)
        assertEquals(1, plan.playlists.first().entries.size)
        assertEquals(1, plan.missingEntries)
    }

    @Test
    fun aPlaylistWhoseFilesAreAllGoneIsNotCreatedEmpty() {
        val backup = OldBackupImport.read(
            """{"app":"venx","version":1,"tracks":[],"playlists":[{"name":"Gone","trackKeys":["nope/x.mp3"]}]}""",
        )!!
        val plan = OldBackupImport.plan(backup, library)
        assertTrue(plan.playlists.isEmpty())
        assertEquals(1, plan.missingEntries)
    }

    @Test
    fun theReaderHandlesEscapesAndNesting() {
        val parsed = Json.parse("""{"a":"line\nbreak \"quoted\" \u0041","b":[1,2,{"c":true}],"d":null}""")
        assertEquals("line\nbreak \"quoted\" A", parsed?.string("a"))
        assertEquals(3, parsed?.array("b")?.size)
        assertEquals(true, parsed?.array("b")?.get(2)?.bool("c"))
    }
}
