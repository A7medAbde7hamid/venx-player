package com.venx.player.data

import app.cash.sqldelight.db.QueryResult
import com.venx.player.model.ArabicNormaliser
import org.junit.Assert.assertEquals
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

    /** Tokenizer only: raw diacritised text indexed, plain query, no normaliser anywhere. */
    @Test fun tokenizerProbe() {
        val t = TestDatabase()
        t.driver.execute(null, "CREATE VIRTUAL TABLE raw_rd2 USING fts4(body, tokenize=unicode61 \"remove_diacritics=2\")", 0)
        t.driver.execute(null, "CREATE VIRTUAL TABLE raw_rd0 USING fts4(body, tokenize=unicode61 \"remove_diacritics=0\")", 0)
        t.driver.execute(null, "INSERT INTO raw_rd2(rowid, body) VALUES (1, '" + diacritised() + "')", 0)
        t.driver.execute(null, "INSERT INTO raw_rd0(rowid, body) VALUES (1, '" + diacritised() + "')", 0)
        val q = plain()
        val rd2 = count(t, "SELECT count(*) FROM raw_rd2 WHERE raw_rd2 MATCH '" + q + "'")
        val rd0 = count(t, "SELECT count(*) FROM raw_rd0 WHERE raw_rd0 MATCH '" + q + "'")
        // and the reverse direction: diacritised query against diacritised index
        val rd2rev = count(t, "SELECT count(*) FROM raw_rd2 WHERE raw_rd2 MATCH '" + diacritised() + "'")
        println("EVIDENCE tokenizer remove_diacritics=2 plain-query=" + rd2 +
            " remove_diacritics=0 plain-query=" + rd0 + " rd2-diacritised-query=" + rd2rev)
    }

    @Test fun integrityCheckProbe() {
        val t = TestDatabase()
        t.q.insertFolder("f1", "/music")
        t.q.insertTrack("t1", "alpha", "alpha", 1000L, "local", null, "f1", "file:///a.mp3", null, 1L, 1L)
        val clean = try {
            t.driver.execute(null, "INSERT INTO track_fts(track_fts) VALUES('integrity-check')", 0); "accepted"
        } catch (e: Throwable) { "refused: " + e.message }
        // make the index disagree with the content table without going through the triggers
        t.driver.execute(null, "DROP TRIGGER track_ad", 0)
        t.driver.execute(null, "DELETE FROM track WHERE id = 't1'", 0)
        val stale = try {
            t.driver.execute(null, "INSERT INTO track_fts(track_fts) VALUES('integrity-check')", 0); "accepted"
        } catch (e: Throwable) { "refused: " + e.message }
        val probes = count(t, "SELECT count(*) FROM track_fts WHERE track_fts MATCH 'alpha'")
        println("EVIDENCE integrity-check clean=" + clean + " after-index-desync=" + stale + " probes=" + probes)
    }
}
