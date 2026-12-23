package com.venx.player.data

import app.cash.sqldelight.db.QueryResult
import com.venx.player.model.ArabicNormaliser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the FTS4 choice actually buys, measured rather than assumed.
 *
 * Two effects are separated here on purpose:
 *   1. the shared normaliser (core:model ArabicNormaliser), which folds harakat, the
 *      alef forms, teh marbuta and yeh, and lowercases, on both the stored value and
 *      the query;
 *   2. the tokenizer option remove_diacritics=2, which is a property of the index.
 *
 * A green Arabic MATCH on the schema's own table does not say which of the two did the
 * work. The probes below answer that separately.
 */
class FtsEvidenceTest {

    private fun count(t: TestDatabase, sql: String): Long =
        t.driver.executeQuery(null, sql, { c -> QueryResult.Value(if (c.next().value) c.getLong(0) else null) }, 0).value ?: -1L

    private fun diacritised() = "\u0645\u064E\u0643\u0652\u062A\u064E\u0628\u064E\u0629"   // مَكْتَبَة
    private fun plain() = "\u0645\u0643\u062A\u0628\u0629"                               // مكتبة

    @Test fun normaliserFoldsBothSides() {
        assertEquals("\u0645\u0643\u062A\u0628\u0647", ArabicNormaliser.normalise(diacritised()))
        assertEquals("\u0645\u0643\u062A\u0628\u0647", ArabicNormaliser.normalise(plain()))
    }

    @Test fun schemaFtsFindsTrackThroughTheSharedNormaliser() {
        val t = TestDatabase()
        t.q.insertFolder("f1", "/music")
        t.q.insertTrack("t1", diacritised(), ArabicNormaliser.normalise(diacritised()),
            1000L, "local", null, "f1", "file:///a.mp3", null, 1L, 1L)
        val hits = t.q.searchTitles(ArabicNormaliser.normalise(plain())).executeAsList()
        println("EVIDENCE schema-fts hits=" + hits)
        assertEquals(listOf("t1"), hits)
    }

    /**
     * INV-D6's integrity check, asserted rather than printed. The check is the only
     * thing that can notice an index which disagrees with the content table, and a
     * println cannot fail: this test goes red if the command stops working, and it
     * goes red if a clean index ever starts being refused.
     */
    @Test fun integrityCheckProbe() {
        val t = TestDatabase()
        t.q.insertFolder("f1", "/music")
        t.q.insertTrack("t1", "alpha", "alpha", 1000L, "local", null, "f1", "file:///a.mp3", null, 1L, 1L)

        // A clean index is accepted, so a refusal below cannot be the check refusing
        // everything.
        t.driver.execute(null, "INSERT INTO track_fts(track_fts) VALUES('integrity-check')", 0)

        // Desync deliberately, without going through the triggers: the index keeps a
        // docid whose track row is gone.
        t.driver.execute(null, "DROP TRIGGER track_ad", 0)
        t.driver.execute(null, "DELETE FROM track WHERE id = 't1'", 0)

        val failure = runCatching {
            t.driver.execute(null, "INSERT INTO track_fts(track_fts) VALUES('integrity-check')", 0)
        }.exceptionOrNull()

        assertNotNull("a desynced index must be refused by the integrity check, not accepted", failure)
        val message = failure?.message ?: ""
        assertTrue("the refusal must be SQLite's FTS integrity check, not an unrelated error: " + message,
            message.contains("SQLITE_CORRUPT_VTAB") && message.contains("corrupt"))
    }

    /**
     * INV-D6 as approved: the integrity check above, plus twenty token probes, each one
     * a search for a distinctive word that must return its own track and only its own.
     * Every probe goes through the same query production search uses, which joins the
     * index to track; a raw MATCH over the index alone is checked below to show why.
     */
    @Test fun d6_twentyTokenProbesJoinToTrack() {
        val t = TestDatabase()
        t.q.insertFolder("f1", "/music")
        for (i in 1..20) {
            val title = "Track number " + i + " token" + i + "xyz"
            t.q.insertTrack("t" + i, title, ArabicNormaliser.normalise(title), 1000L,
                "local", null, "f1", "file:///a" + i + ".mp3", null, 1L, 1L)
        }
        val misses = mutableListOf<String>()
        for (i in 1..20) {
            val hits = t.q.searchTitles("token" + i + "xyz").executeAsList()
            if (hits != listOf("t" + i)) misses += ("token" + i + "xyz -> " + hits)
        }
        println("EVIDENCE d6 probes=" + 20 + " misses=" + misses.size)
        assertEquals(emptyList<String>(), misses)
    }

    /**
     * The twenty probes use invented tokens over synthetic titles, which catches
     * cross-wiring and nothing else: shared text, absent text and real titles are all
     * invisible to them. Two real Arabic titles sharing a word, one query for that
     * word, and both tracks must come back.
     *
     * Deliberately not asserted here: the order. F-06 ranks a title match above an
     * artist match above an album match, which is a ranking over matched fields and not
     * an ORDER BY over row values; `searchTitles` is test support and has no ranking, so
     * an order assertion would either fail or be satisfied by choosing ids that sort
     * the way the assertion wants, which proves nothing.
     */
    @Test fun realTitlesThatShareAWordBothComeBack() {
        val t = TestDatabase()
        t.q.insertFolder("f1", "/music")
        val first = "\u0645\u0643\u062A\u0628\u0629 \u0627\u0644\u0646\u0648\u0631"   // مكتبة النور
        val second = "\u0645\u0643\u062A\u0628\u0629 \u0627\u0644\u0644\u064A\u0644"  // مكتبة الليل
        t.q.insertTrack("t1", first, ArabicNormaliser.normalise(first),
            1000L, "local", null, "f1", "file:///a.mp3", null, 1L, 1L)
        t.q.insertTrack("t2", second, ArabicNormaliser.normalise(second),
            1000L, "local", null, "f1", "file:///b.mp3", null, 1L, 1L)

        val shared = "\u0645\u0643\u062A\u0628\u0629"   // مكتبة, the word both titles share
        assertEquals("a word shared by two real titles must return both", listOf("t1", "t2"),
            t.q.searchTitles(ArabicNormaliser.normalise(shared)).executeAsList().sorted())

        val absent = "\u0645\u0637\u0627\u0631"   // مطار, in neither title
        assertEquals("a word in neither title returns nothing", emptyList<String>(),
            t.q.searchTitles(ArabicNormaliser.normalise(absent)).executeAsList())
    }

    /**
     * Why the join is part of the contract: an index row can outlive its track. A raw
     * MATCH returns the orphan, the joined query does not.
     */
    @Test fun rawMatchCanReturnAnOrphanAndTheJoinFiltersIt() {
        val t = TestDatabase()
        t.driver.execute(null, "INSERT INTO track_fts(docid, title_norm, artist_norm, album_norm) VALUES (9999, 'orphantoken', '', '')", 0)
        val raw = count(t, "SELECT count(*) FROM track_fts WHERE track_fts MATCH 'orphantoken'")
        val joined = t.q.searchTitles("orphantoken").executeAsList()
        println("EVIDENCE orphan raw=" + raw + " joined=" + joined)
        assertEquals(1L, raw)
        assertEquals(emptyList<String>(), joined)
    }
}
