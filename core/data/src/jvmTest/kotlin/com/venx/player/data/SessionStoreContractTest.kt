package com.venx.player.data

import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R1's persisted state, asserted once and run against every store that keeps it.
 *
 * There are two: the SQL store over the real schema, and the file store the app ships
 * while the Android SQLite driver cannot be packaged. A stand-in that nothing exercises is
 * how "the app forgot what I was playing" happens, so both are held to the same
 * assertions here and a break in either fails CI.
 */
abstract class SessionStoreContract {

    /** The store under test, empty, with whatever seeding it needs. */
    abstract fun newStore(): Store

    interface Store {
        suspend fun save(session: PlaybackSession)
        suspend fun load(): PlaybackSession?
        suspend fun clear()
    }

    private fun session(
        ids: List<String>,
        index: Int,
        position: Long = 0L,
        repeat: RepeatMode = RepeatMode.OFF,
        shuffle: Boolean = false,
    ): PlaybackSession {
        val rows = ids.indices.map { QueueIndex(it) }
        val order = PlaybackOrder(rows)
        return PlaybackSession(
            state = QueueState(
                queue = ids.map { TrackId(it) },
                index = QueueIndex(index),
                order = order,
                orderPosition = order.positionOf(QueueIndex(index)) ?: OrderPosition(0),
                shuffle = shuffle,
                repeat = repeat,
                playing = false,
                loading = false,
            ),
            position = PositionMs(position),
        )
    }

    @Test
    fun nothingSavedYetLoadsAsNoSession() = runBlocking {
        assertNull(newStore().load())
    }

    @Test
    fun aSessionComesBackWhole() = runBlocking {
        val store = newStore()
        store.save(session(listOf("a", "b", "c"), index = 1, position = 72_000L, repeat = RepeatMode.ALL, shuffle = true))
        val loaded = assertNotNull(store.load()).let { store.load()!! }
        assertEquals(listOf("a", "b", "c").map(::TrackId), loaded.state.queue)
        assertEquals("the current row is the saved row", QueueIndex(1), loaded.state.index)
        assertEquals("the playhead is the saved playhead", PositionMs(72_000L), loaded.position)
        assertEquals("the repeat mode is the saved mode", RepeatMode.ALL, loaded.state.repeat)
        assertTrue("shuffle comes back on", loaded.state.shuffle)
        assertFalse("a restored session is paused (R1)", loaded.state.playing)
        assertEquals("the order covers every row", 3, loaded.state.order.rows.size)
    }

    @Test
    fun anEmptyQueueIsASavedSessionAndNotTheAbsenceOfOne() = runBlocking {
        val store = newStore()
        store.save(session(emptyList(), index = 0))
        val loaded = store.load()
        assertNotNull("an empty queue is a legal session", loaded)
        assertTrue(loaded!!.state.queue.isEmpty())
    }

    @Test
    fun savingAgainReplacesTheSession() = runBlocking {
        val store = newStore()
        store.save(session(listOf("a", "b", "c"), index = 2, position = 5_000L))
        store.save(session(listOf("c", "a"), index = 1, position = 9_000L))
        val loaded = store.load()!!
        assertEquals(listOf("c", "a").map(::TrackId), loaded.state.queue)
        assertEquals(PositionMs(9_000L), loaded.position)
        assertEquals(QueueIndex(1), loaded.state.index)
    }

    @Test
    fun anIndexPastTheEndLandsOnARowThatExists() = runBlocking {
        val store = newStore()
        store.save(session(listOf("a", "b", "c"), index = 2))
        // A row that left the queue takes its entry with it, so a saved index can point
        // past the end. R1 restores a queue, not a crash.
        store.save(session(listOf("a", "b"), index = 5))
        val loaded = store.load()!!
        assertEquals(QueueIndex(1), loaded.state.index)
    }

    @Test
    fun clearLeavesNoSession() = runBlocking {
        val store = newStore()
        store.save(session(listOf("a"), index = 0))
        store.clear()
        assertNull(store.load())
    }
}

/** The SQL store, over the real schema, with the rows its foreign keys need. */
class SqlSessionStoreContractTest : SessionStoreContract() {
    override fun newStore(): SessionStoreContract.Store {
        val database = TestDatabase()
        database.q.insertFolder("f1", "/music")
        listOf("a", "b", "c").forEach { id ->
            database.q.insertTrack(id, "Title $id", "title $id", 1_000L, "local", null, "f1",
                "file:///music/$id.mp3", null, 1L, 1L)
        }
        val sql = QueueSessionStore(database.db) { 1_000L }
        return object : SessionStoreContract.Store {
            override suspend fun save(session: PlaybackSession) = sql.save(session)
            override suspend fun load(): PlaybackSession? = sql.load()
            override suspend fun clear() = sql.clear()
        }
    }
}

/**
 * The file store's own failure mode, which the SQL store does not have: a save that dies
 * before it lands. The session is written beside itself and moved into place, so a kill
 * inside a write leaves the previous session whole - and the half-written file it leaves
 * behind must never be read as a session.
 */
class FileSessionStoreTornWriteTest {

    private fun session(ids: List<String>, index: Int, position: Long): PlaybackSession {
        val rows = ids.indices.map { QueueIndex(it) }
        val order = PlaybackOrder(rows)
        return PlaybackSession(
            state = QueueState(
                queue = ids.map { TrackId(it) },
                index = QueueIndex(index),
                order = order,
                orderPosition = order.positionOf(QueueIndex(index)) ?: OrderPosition(0),
                shuffle = false,
                repeat = RepeatMode.OFF,
                playing = false,
                loading = false,
            ),
            position = PositionMs(position),
        )
    }

    @Test
    fun aTornWriteLeavesThePreviousSessionAndIsNeverRead() = runBlocking {
        val file = File.createTempFile("venx-session", ".txt")
        file.delete()
        val store = FileSessionStore(file)
        store.save(session(listOf("a", "b"), index = 1, position = 42_000L))

        // What a process killed inside a write leaves behind: the new text, half on disk, in
        // the file that was going to be moved into place.
        File(file.path + ".tmp").writeText("index\t1\nposition\t9")

        val loaded = store.load()!!
        assertEquals("the session that had landed is the one that comes back", listOf("a", "b").map(::TrackId), loaded.state.queue)
        assertEquals("at the position it was saved with", PositionMs(42_000L), loaded.position)
    }

    @Test
    fun clearTakesTheUnfinishedWriteWithIt() = runBlocking {
        val file = File.createTempFile("venx-session", ".txt")
        file.delete()
        val store = FileSessionStore(file)
        store.save(session(listOf("a"), index = 0, position = 0L))
        File(file.path + ".tmp").writeText("half")
        store.clear()
        assertFalse("the session file is gone", file.exists())
        assertFalse("and so is the unfinished one beside it", File(file.path + ".tmp").exists())
        assertNull(store.load())
    }
}

/** The store the app ships while the SQLite Android driver cannot be packaged. */
class FileSessionStoreContractTest : SessionStoreContract() {
    override fun newStore(): SessionStoreContract.Store {
        val file = File.createTempFile("venx-session", ".txt")
        file.delete()
        val store = FileSessionStore(file)
        return object : SessionStoreContract.Store {
            override suspend fun save(session: PlaybackSession) = store.save(session)
            override suspend fun load(): PlaybackSession? = store.load()
            override suspend fun clear() = store.clear()
        }
    }
}
