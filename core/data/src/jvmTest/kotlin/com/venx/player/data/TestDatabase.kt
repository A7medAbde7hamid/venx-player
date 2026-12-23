package com.venx.player.data

import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.venx.player.data.db.VenxDatabase
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/**
 * One in-memory SQLite database per test, created from the generated schema.
 *
 * PRAGMA foreign_keys is per connection and defaults to OFF in SQLite, so it is set
 * here, before the schema is created. The Android driver does the same in its onOpen
 * callback (apps:android, W1); this is the JVM twin of that, not a schema property.
 */
class TestDatabase {
    val driver: SqlDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { d ->
        d.execute(null, "PRAGMA foreign_keys = ON", 0)
        VenxDatabase.Schema.create(d)
    }
    val db: VenxDatabase = VenxDatabase(driver)
    val q get() = db.constraintQueries

    fun rows(sql: String, columns: Int = 3): List<List<String?>> =
        driver.executeQuery(null, sql, { cursor: SqlCursor ->
            app.cash.sqldelight.db.QueryResult.Value(buildList {
                while (cursor.next().value) {
                    add((0 until columns).map { i -> cursor.getString(i) })
                }
            })
        }, 0).value

    fun scalar(sql: String): Long =
        driver.executeQuery(null, sql, { c ->
            app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getLong(0) else null)
        }, 0).value ?: -1L
}

/** Asserts that the database refuses the write, and says which constraint refused it. */
fun expectRefused(kind: String, block: () -> Unit) {
    try {
        block()
        fail("the database accepted a write it was supposed to refuse ($kind)")
    } catch (t: Throwable) {
        if (t is AssertionError) throw t
        val message = (t.message ?: t.toString())
        assertTrue("expected a $kind refusal, got: $message", message.contains(kind, ignoreCase = true))
    }
}
