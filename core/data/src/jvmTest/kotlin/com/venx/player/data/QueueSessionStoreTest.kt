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

/**
 * R1's persisted list, written and read back through the real schema on real SQLite.
 *
 * The JVM driver here is the twin of the Android driver's onOpen, not the Android
 * driver: what this proves is the SQL and the mapping, and it says nothing about a
 * device.
 */
class QueueSessionStoreTest {

    private val t = TestDatabase()
    private val store = QueueSessionStore(t.db) { 1_000L }

    private fun seed(vararg ids: String) {
        t.q.insertFolder("f1", "/music")
        ids.forEach { id ->
            t.q.insertTrack(
                id, "Title $id", "title $id", 1_000L, "local", null, "f1",
                "file:///music/$id.mp3", null, 1L, 1L,
            )
        }
    }

    private fun session(
        ids: List<String>,
        index: Int,
        order: List<Int>,
        position: Long = 0L,
        repeat: RepeatMode = RepeatMode.OFF,
        shuffle: Boolean = false,
    ): PlaybackSession {
        val rows = order.map { QueueIndex(it) }
        return PlaybackSession(
            state = QueueState(
                queue = ids.map { TrackId(it) },
                index = QueueIndex(index),
                order = PlaybackOrder(rows),
                orderPosition = PlaybackOrder(rows).positionOf(QueueIndex(index)) ?: OrderPosition(0),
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
        assertNull(store.load())
    }

    @Test
    fun aSessionComesBackWithItsShuffleOrderPositionAndRepeatMode() = runBlocking {
        seed("a", "b", "c", "d")
        val saved = session(
            ids = listOf("a", "b", "c", "d"),
            index = 2,
            order = listOf(2, 0, 3, 1),
            position = 72_000L,
            repeat = RepeatMode.ALL,
            shuffle = true,
        )
        store.save(saved)

        val loaded = store.load()!!
        assertEquals("the queue is the saved queue", saved.state.queue, loaded.state.queue)
        assertEquals("the current row is the saved row", saved.state.index, loaded.state.index)
        assertEquals("the shuffle order is the saved order", saved.state.order, loaded.state.order)
        assertEquals("the position is the saved position", saved.position, loaded.position)
        assertEquals("the repeat mode is the saved mode", RepeatMode.ALL, loaded.state.repeat)
        assertTrue("shuffle is restored as on", loaded.state.shuffle)
        assertFalse("a restored session is paused (R1)", loaded.state.playing)
        assertEquals(
            "the order position is the current row's slot in the saved order",
            saved.state.orderPosition,
            loaded.state.orderPosition,
        )
    }

    @Test
    fun shuffleOffWritesNoShufflePositionAndRestoresIdentityOrder() = runBlocking {
        seed("a", "b", "c")
        store.save(session(ids = listOf("a", "b", "c"), index = 1, order = listOf(0, 1, 2), repeat = RepeatMode.ONE))

        assertEquals(
            "no shuffle slot is written while shuffle is off",
            0L,
            t.scalar("SELECT count(*) FROM queue_item WHERE shuffle_position IS NOT NULL"),
        )
        val loaded = store.load()!!
        assertEquals(listOf(0, 1, 2).map { QueueIndex(it) }, loaded.state.order.rows)
        assertEquals(RepeatMode.ONE, loaded.state.repeat)
        assertFalse(loaded.state.shuffle)
    }

    @Test
    fun anEmptyQueueIsASavedSessionAndNotTheAbsenceOfOne() = runBlocking {
        store.save(session(ids = emptyList(), index = 0, order = emptyList()))
        val loaded = store.load()
        assertNotNull("an empty queue is a legal session", loaded)
        assertTrue(loaded!!.state.queue.isEmpty())
        assertEquals(QueueIndex(0), loaded.state.index)
    }

    @Test
    fun savingAgainReplacesTheSessionInsteadOfAppendingToIt() = runBlocking {
        seed("a", "b", "c")
        store.save(session(ids = listOf("a", "b", "c"), index = 2, order = listOf(0, 1, 2), position = 5_000L))
        store.save(session(ids = listOf("c", "a"), index = 1, order = listOf(0, 1), position = 9_000L))

        assertEquals(1L, t.scalar("SELECT count(*) FROM queue"))
        assertEquals(2L, t.scalar("SELECT count(*) FROM queue_item"))
        val loaded = store.load()!!
        assertEquals(listOf(TrackId("c"), TrackId("a")), loaded.state.queue)
        assertEquals(PositionMs(9_000L), loaded.position)
    }

    @Test
    fun aTrackLeavingTheLibraryShrinksTheQueueAndTheCursorStillLandsOnARow() = runBlocking {
        seed("a", "b", "c")
        store.save(session(ids = listOf("a", "b", "c"), index = 2, order = listOf(0, 1, 2), position = 4_000L))

        t.driver.execute(null, "DELETE FROM track WHERE id = 'c'", 0)

        val loaded = store.load()!!
        assertEquals("the deleted track's row is gone from the queue", listOf(TrackId("a"), TrackId("b")), loaded.state.queue)
        assertEquals("the cursor clamps to a row that exists", QueueIndex(1), loaded.state.index)
        assertEquals("the play order still covers every row", 2, loaded.state.order.rows.size)
    }

    @Test
    fun clearLeavesNoSession() = runBlocking {
        seed("a")
        store.save(session(ids = listOf("a"), index = 0, order = listOf(0)))
        store.clear()
        assertNull(store.load())
        assertEquals(0L, t.scalar("SELECT count(*) FROM queue_item"))
    }
}
