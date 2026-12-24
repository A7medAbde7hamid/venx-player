package com.venx.player.playback

import com.venx.player.model.DurationMs
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/**
 * R1's write and restore halves, at the level the app wires them: something writes the
 * session when it changes, something reads it back at launch, and what comes back is the
 * queue, the current row and the playhead - paused.
 *
 * The store here is in memory; the SQL that backs it in the app is proved separately in
 * core:data's QueueSessionStoreTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionPersisterTest {

    private val tracks = listOf(track("a"), track("b"), track("c"))

    private fun track(id: String) = Track(
        id = TrackId(id), title = "T " + id, artist = null, album = null, albumArtist = null,
        folder = "/music", relPath = "file:///music/" + id + ".mp3", duration = DurationMs(5_000L),
        trackNo = null, discNo = null, addedAtMs = 0L, playCount = 0, playedAtMs = null, favourite = false,
    )

    private fun machine() = QueueMachine(appUid = 7, random = Random(1))

    /** Records every write, in order. */
    private class MemoryStore : QueueStore {
        val saves = mutableListOf<PlaybackSession>()
        var current: PlaybackSession? = null

        override suspend fun save(session: PlaybackSession) {
            saves += session
            current = session
        }

        override suspend fun load(): PlaybackSession? = current
        override suspend fun clear() {
            current = null
        }
    }

    @Test
    fun nothingIsWrittenWhileTheRestoreGateIsClosed() = runTest {
        val machine = machine()
        val store = MemoryStore()
        val persister = SessionPersister(machine, store, backgroundScope, 1.seconds)
        persister.start()
        advanceTimeBy(10.seconds)

        assertTrue("the gate starts closed", machine.restoring)
        assertEquals("a closed gate writes nothing, or the restore would overwrite itself", emptyList<PlaybackSession>(), store.saves)
    }

    @Test
    fun startingAQueueWritesIt() = runTest {
        val machine = machine()
        val store = MemoryStore()
        val persister = SessionPersister(machine, store, backgroundScope, 1.seconds)
        persister.start()

        machine.set(tracks, QueueIndex(1), QueueOrigin.App)
        runCurrent()

        val saved = store.saves.last()
        assertEquals(listOf(TrackId("a"), TrackId("b"), TrackId("c")), saved.state.queue)
        assertEquals(QueueIndex(1), saved.state.index)
    }

    @Test
    fun thePlayheadIsWrittenWhilePlaying() = runTest {
        val machine = machine()
        val store = MemoryStore()
        val persister = SessionPersister(machine, store, backgroundScope, 1.seconds)
        persister.start()

        machine.set(tracks, QueueIndex(0), QueueOrigin.App)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(1_500L)))
        runCurrent()
        advanceTimeBy(2.seconds)

        assertTrue("the queue changed at least once", store.saves.size > 1)
        assertEquals(
            "the position sampled after the cadence is the playhead the engine reported",
            PositionMs(1_500L),
            store.saves.last().position,
        )
    }

    @Test
    fun aPausedQueueDoesNotKeepWritingOnTheCadence() = runTest {
        val machine = machine()
        val store = MemoryStore()
        val persister = SessionPersister(machine, store, backgroundScope, 1.seconds)
        persister.start()

        machine.set(tracks, QueueIndex(0), QueueOrigin.App)
        runCurrent()
        val writesWhilePaused = store.saves.size
        advanceTimeBy(10.seconds)

        assertEquals("a paused queue is written when it changes, not on a timer", writesWhilePaused, store.saves.size)
    }

    @Test
    fun whatWasSavedIsWhatALaunchRestores() = runTest {
        val before = machine()
        val store = MemoryStore()
        val persister = SessionPersister(before, store, backgroundScope, 1.seconds)
        persister.start()

        before.set(tracks, QueueIndex(1), QueueOrigin.App)
        before.play()
        before.onEngineEvent(EngineEvent.Position(PositionMs(1_500L)))
        before.next(QueueOrigin.App)
        before.onEngineEvent(EngineEvent.Position(PositionMs(2_400L)))
        persister.save()

        val saved = store.load()!!
        assertEquals(QueueIndex(2), saved.state.index)

        // A second process: same store, a machine that has restored nothing yet.
        val after = machine()
        assertTrue(after.restoring)
        assertNull("no current row before the restore", after.state.value.current)

        after.restore(saved)

        assertFalse("the restore opens the gate", after.restoring)
        assertEquals("the queue comes back", saved.state.queue, after.state.value.queue)
        assertEquals("the current row comes back", saved.state.index, after.state.value.index)
        assertEquals("the playhead comes back", saved.position, after.position)
        assertFalse("a restored session is paused (R1)", after.state.value.playing)
    }
}
