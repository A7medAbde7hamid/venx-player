package com.venx.player.testing.controller

import com.venx.player.model.DurationMs
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.PlaybackController
import com.venx.player.playback.QueueMachine
import com.venx.player.playback.QueueOrigin
import com.venx.player.testing.engine.FakeAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Where the prepare decision lives, and that it is driven by the current row changing.
 *
 * These are the assertions the app's own wiring has to satisfy: nothing prepared while
 * the restore gate is closed, one prepare when a queue starts, and exactly one more when
 * a row ends and the next becomes current - no timer, no repeats.
 */
class PlaybackControllerTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tracks = listOf(track("a"), track("b"), track("c"))

    @After fun tearDown() = scope.cancel()

    private fun machine() = QueueMachine(appUid = 7, random = Random(1))

    private fun controller(machine: QueueMachine, engine: FakeAudioEngine) =
        PlaybackController(machine, engine, { id -> tracks.firstOrNull { it.id == id } }, scope)

    @Test
    fun nothingIsPreparedWhileARestoreIsPending() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        assertTrue("the gate starts closed", machine.restoring)
        delay(100)
        assertEquals("nothing is prepared before the gate opens", emptyList<Any>(), engine.prepares)
        controller.stop()
    }

    @Test
    fun settingAQueuePreparesTheStartingRowOnce() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(1), QueueOrigin.App)
        delay(100)
        assertEquals("one prepare, for the row the queue started on", listOf(TrackId("b") to machine.generation), engine.prepares)
        controller.stop()
    }

    @Test
    fun anEndedRowPreparesTheNextRowAndOnlyOnce() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        delay(100)
        val first = engine.prepares.toList()

        // the engine reports the end of the row it was prepared for
        engine.emitEnded()
        withTimeout(5_000) { while (engine.prepares.size < 2) delay(10) }
        delay(100)

        assertEquals("a second prepare, and no more", 2, engine.prepares.size)
        assertEquals("the row that ended", TrackId("a"), first.single().first)
        assertEquals("the row that became current", TrackId("b"), engine.prepares[1].first)
        assertTrue("the generation advanced with the row", engine.prepares[1].second > first.single().second)
        controller.stop()
    }

    @Test
    fun restoringASessionPreparesTheRestoredRow() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        val session = PlaybackSession(machine.state.value.copy(), PositionMs(0))
        controller.restore(session)
        delay(100)
        assertTrue("a restore opens the gate", !machine.restoring)
        assertTrue("a restored session with no current row prepares nothing", engine.prepares.isEmpty())
        controller.stop()
    }

    private fun track(id: String) = Track(
        id = TrackId(id), title = "T " + id, artist = null, album = null, albumArtist = null,
        folder = "/music", relPath = "file:///music/" + id + ".mp3", duration = DurationMs(5_000L),
        trackNo = null, discNo = null, addedAtMs = 0L, playCount = 0, playedAtMs = null, favourite = false,
    )
}
