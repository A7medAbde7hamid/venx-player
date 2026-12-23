package com.venx.player.data

import com.venx.player.model.ArabicNormaliser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * INV-D1 to INV-D9, each one written as an attempted invalid write that must fail,
 * except where the spec itself says the database cannot enforce the rule (D3 density).
 *
 * Units: the _ms/_at rule is a naming and declaration check (D9). PRAGMA table_info
 * cannot tell whether an integer was measured in seconds or milliseconds, so value
 * units are enforced by typed callers in core:model, not by this database.
 */
class SchemaConstraintTest {

    private fun seed(t: TestDatabase, id: String = "t1", origin: String = "local",
                    sourceId: String? = null, folderId: String? = "f1",
                    localUri: String? = "file:///music/a.mp3", artworkId: String? = null) {
        t.q.insertTrack(id, "Title " + id, ArabicNormaliser.normalise("Title " + id), 1000L,
            origin, sourceId, folderId, localUri, artworkId, 1L, 1L)
    }

    private fun base(t: TestDatabase) {
        t.q.insertFolder("f1", "/music")
        t.q.insertSource("s1", "Local", "local", 1L)
        t.q.insertArtwork("a1", "hash-1", "image/png", 1L)
    }

    // INV-D1: no track without an existing folder_id (or null) and artwork_id (or null).
    @Test fun d1_trackWithUnknownFolderIsRefused() {
        val t = TestDatabase(); base(t)
        expectRefused("FOREIGN KEY") { seed(t, folderId = "missing") }
        assertEquals(0L, t.q.countTracks().executeAsOne())
    }

    @Test fun d1_trackWithUnknownArtworkIsRefused() {
        val t = TestDatabase(); base(t)
        expectRefused("FOREIGN KEY") { seed(t, artworkId = "missing") }
        assertEquals(0L, t.q.countTracks().executeAsOne())
    }

    @Test fun d1_nullFolderAndNullArtworkAreAllowed() {
        val t = TestDatabase(); base(t)
        seed(t, folderId = null, artworkId = null)
        assertEquals(1L, t.q.countTracks().executeAsOne())
    }

    // INV-D2: origin and source_id agree; local_uri present for local tracks.
    @Test fun d2_localTrackWithSourceIsRefused() {
        val t = TestDatabase(); base(t)
        expectRefused("CHECK") { seed(t, origin = "local", sourceId = "s1") }
    }

    @Test fun d2_localTrackWithoutLocalUriIsRefused() {
        val t = TestDatabase(); base(t)
        expectRefused("CHECK") { seed(t, origin = "local", localUri = null) }
    }

    @Test fun d2_catalogueTrackWithoutSourceIsRefused() {
        val t = TestDatabase(); base(t)
        expectRefused("CHECK") { seed(t, origin = "catalogue", sourceId = null) }
    }

    @Test fun d2_bothValidShapesAreAccepted() {
        val t = TestDatabase(); base(t)
        seed(t, id = "local-1", origin = "local")
        seed(t, id = "cat-1", origin = "catalogue", sourceId = "s1", localUri = null)
        assertEquals(2L, t.q.countTracks().executeAsOne())
    }

    // INV-D3, as ruled: the schema allows the same track at distinct positions.
    // Density is a repository transaction rule and is deliberately not tested here.
    @Test fun d3_sameTrackTwiceAtDistinctPositionsIsAllowed() {
        val t = TestDatabase(); base(t); seed(t)
        t.q.insertQueue(1L, 1L)
        t.q.insertQueueItem("q1", 1L, "t1", 0L)
        t.q.insertQueueItem("q2", 1L, "t1", 1L)
        assertEquals(2L, t.q.countQueueItems().executeAsOne())
        assertEquals(2L, t.scalar("SELECT count(DISTINCT position) FROM queue_item"))
    }

    // INV-D4: exactly one row in queue.
    @Test fun d4_secondQueueRowIsRefused() {
        val t = TestDatabase()
        t.q.insertQueue(1L, 1L)
        expectRefused("CHECK") { t.q.insertQueue(2L, 1L) }
        expectRefused("UNIQUE") { t.q.insertQueue(1L, 2L) }
        assertEquals(1L, t.scalar("SELECT count(*) FROM queue"))
    }

    // INV-D5: a source with tracks cannot be deleted.
    @Test fun d5_sourceWithTracksCannotBeDeleted() {
        val t = TestDatabase(); base(t)
        seed(t, id = "cat-1", origin = "catalogue", sourceId = "s1", localUri = null)
        expectRefused("FOREIGN KEY") { t.driver.execute(null, "DELETE FROM source WHERE id = 's1'", 0) }
        assertEquals(1L, t.q.countSources().executeAsOne())
        assertEquals(1L, t.q.countTracks().executeAsOne())
    }

    // INV-D7: deleting a playlist deletes its entries, not its tracks.
    @Test fun d7_playlistDeleteCascadesToEntriesOnly() {
        val t = TestDatabase(); base(t); seed(t)
        t.q.insertPlaylist("p1", "List", 1L, 1L)
        t.q.insertPlaylistTrack("pt1", "p1", "t1", 0L, 1L)
        t.driver.execute(null, "DELETE FROM playlist WHERE id = 'p1'", 0)
        assertEquals(0L, t.q.countPlaylistTracks().executeAsOne())
        assertEquals(1L, t.q.countTracks().executeAsOne())
    }

    // INV-D8: deleting a track deletes its queue entries, lyric, stats and downloads.
    @Test fun d8_trackDeleteCascadesToDependents() {
        val t = TestDatabase(); base(t); seed(t, artworkId = "a1")
        t.q.insertQueue(1L, 1L)
        t.q.insertQueueItem("q1", 1L, "t1", 0L)
        t.q.insertLyric("t1", "[00:01]line", 1L)
        t.q.insertPlayStat("t1")
        t.q.insertDownload("d1", "t1", "queued", 1L, 1L)
        t.driver.execute(null, "DELETE FROM track WHERE id = 't1'", 0)
        assertEquals(0L, t.q.countQueueItems().executeAsOne())
        assertEquals(0L, t.q.countLyrics().executeAsOne())
        assertEquals(0L, t.q.countPlayStats().executeAsOne())
        assertEquals(0L, t.q.countDownloads().executeAsOne())
        assertEquals(1L, t.q.countArtworks().executeAsOne())
    }

    // Deliberately not cascaded: removing a folder marks tracks unreachable, it does
    // not delete them (DATABASE_SPEC section 4, FR-08).
    @Test fun folderDeleteSetsTrackFolderNullAndKeepsTrack() {
        val t = TestDatabase(); base(t); seed(t)
        t.driver.execute(null, "DELETE FROM folder WHERE id = 'f1'", 0)
        assertEquals(1L, t.q.countTracks().executeAsOne())
        assertNull(t.q.trackFolder("t1").executeAsOne().folder_id)
    }

    // INV-D9, as ruled: a column naming and declaration check, nothing more.
    @Test fun d9_columnNamesAndDeclaredTypes() {
        val t = TestDatabase()
        // FTS4 keeps its own shadow tables (track_fts_content, _segments, _segdir,
        // _docsize, _stat). They are the engine's, not the schema's.
        val tables = t.rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", 1)
            .map { it[0]!! }
            .filterNot { it.startsWith("track_fts_") }
        val expected = setOf("track", "artwork", "source", "folder", "playlist", "playlist_track",
            "queue", "queue_item", "lyric", "play_stat", "setting", "catalogue_health", "download",
            "track_fts")
        assertTrue("missing: " + (expected - tables.toSet()), tables.toSet().containsAll(expected))

        val problems = mutableListOf<String>()
        val suffixes = listOf("_sec", "_secs", "_seconds", "_millis", "_msec")
        for (table in expected - "track_fts") {
            for (row in t.rows("PRAGMA table_info(" + table + ")")) {
                val name = row[1]!!
                val type = (row[2] ?: "").uppercase()
                if ((name.endsWith("_ms") || name.endsWith("_at")) && type != "INTEGER") {
                    problems += table + "." + name + " ends with a unit suffix but is declared " + type
                }
                if (suffixes.any { name.endsWith(it) }) {
                    problems += table + "." + name + " uses a second-style suffix"
                }
                if (!Regex("^[a-z][a-z0-9_]*$").matches(name)) {
                    problems += table + "." + name + " is not snake_case"
                }
            }
        }
        assertTrue(problems.joinToString("; "), problems.isEmpty())
    }
}
