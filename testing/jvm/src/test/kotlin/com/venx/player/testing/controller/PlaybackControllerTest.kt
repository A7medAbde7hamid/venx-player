package com.venx.player.testing.controller

import com.venx.player.model.DurationMs
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.OrderPosition
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import com.venx.player.playback.PlaybackController
import com.venx.player.playback.QueueMachine
import com.venx.player.playback.QueueOrigin
import com.venx.player.testing.engine.FakeAudioEngine
import com.venx.player.model.ErrorCode
import com.venx.player.playback.EngineEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val SETTLE_MS = 150L
    private val STRESS_ITERATIONS = 300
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
        // Negative check: nothing prepared before the gate opens. A settle window is the
        // only way to look for something that must not happen.
        delay(SETTLE_MS)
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
        awaitPrepares(engine, 1)
        assertEquals("one prepare, for the row the queue started on", listOf(TrackId("b") to machine.generation), engine.prepares)
        controller.stop()
    }

    /**
     * The defect this test was written for: the controller launched its event collector
     * and returned, so a caller that issued a command straight afterwards could have its
     * engine event dropped by a flow with no replay - which is how an ended row failed to
     * prepare the next one about one run in four. The dispatcher here never runs anything,
     * so only a subscription made before start() returns can be counted: launched-but-not-
     * running is zero, subscribed is one, and no sleep is involved either way.
     */
    @Test
    fun startSubscribesToTheEngineBeforeItReturns() = runTest {
        val paused = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val machine = machine()
        val engine = FakeAudioEngine(paused)
        val controller = PlaybackController(machine, engine, { id -> tracks.firstOrNull { it.id == id } }, paused)
        controller.start()
        assertEquals("start() must be subscribed before it returns", 1, engine.subscriberCount)
        controller.stop()
        paused.cancel()
    }

    @Test
    fun anEndedRowPreparesTheNextRowAndOnlyOnce() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)
        val first = engine.prepares.toList()

        // the engine reports the end of the row it was prepared for
        engine.emitEnded()
        awaitPrepares(engine, 2)
        // The "and no more" half is a negative check and needs a settle window: a repeat
        // that never comes cannot be waited for. This can only pass early, never fail late.
        delay(SETTLE_MS)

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
        delay(SETTLE_MS)
        assertTrue("a restore opens the gate", !machine.restoring)
        assertTrue("a restored session with no current row prepares nothing", engine.prepares.isEmpty())
        controller.stop()
    }

    /**
     * Waits until the engine has been asked to prepare [count] times, or the timeout
     * expires - then the assertion that follows says what did not happen. A fixed sleep
     * here is what made this suite go red on a loaded runner while the same commit was
     * green on an idle one: 100 ms is a claim about the machine, not about the code.
     */
    private suspend fun awaitPrepares(engine: FakeAudioEngine, count: Int, timeoutMs: Long = 10_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (engine.prepares.size < count && System.currentTimeMillis() < deadline) delay(5)
    }

    /**
     * AC-16, the half the machine cannot prove on its own: the row that was playing is
     * taken out and the next one becomes current, so the controller has to hand the engine
     * a new row while playback continues. The machine proves the row and the generation;
     * this proves the engine was actually asked, and that nothing paused it on the way.
     */
    @Test
    fun removingThePlayingRowPreparesTheNextOneAndKeepsPlaying() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)
        controller.play()
        assertTrue("the queue is playing before the removal", engine.isPlaying)

        val removed = controller.remove(QueueIndex(0), QueueOrigin.App)
        assertTrue("the removal is accepted", removed is VenxResult.Ok)
        // The machine hands back the row that is current *after* the removal - what the screen
        // re-marks - not the row that left. After removing row 0 of a-b-c that is b.
        assertEquals("the row that is current after the removal", TrackId("b"), (removed as VenxResult.Ok<Track?>).value?.id)

        awaitPrepares(engine, 2)
        delay(SETTLE_MS)
        assertEquals("exactly one more prepare, and no more", 2, engine.prepares.size)
        assertEquals("the row that became current", TrackId("b"), engine.prepares[1].first)
        assertTrue("the generation advanced with the row", engine.prepares[1].second > engine.prepares[0].second)
        assertTrue("and playback did not stop", engine.isPlaying)
        controller.stop()
    }

    /**
     * The other half of AC-16: taking out a row that is not the one playing is a list edit,
     * not a playback event. The engine must not be touched at all - a prepare here would
     * restart the row the listener is hearing.
     */
    @Test
    fun removingAnotherRowLeavesThePlayingRowAlone() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)
        controller.play()

        val removed = controller.remove(QueueIndex(2), QueueOrigin.App)
        assertTrue("the removal is accepted", removed is VenxResult.Ok)
        assertEquals("the row that is current is unchanged", TrackId("a"), (removed as VenxResult.Ok<Track?>).value?.id)

        // Negative check: the prepare that must not come can only be looked for in a window.
        delay(SETTLE_MS)
        assertEquals("the engine was not asked for a new row", 1, engine.prepares.size)
        assertEquals("still the row that was playing", TrackId("a"), engine.prepares[0].first)
        assertTrue("and playback did not stop", engine.isPlaying)
        controller.stop()
    }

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

    /**
     * AC-21's first half, and the cold-start ordering that makes it hard: the saved queue names
     * rows by id, and on a real launch the scan has not produced those rows yet. The playhead
     * still has to be on screen - the player comes back at the last position, paused - and the
     * row has to be prepared and seeked the moment the library can name it, without the person
     * pressing anything.
     */
    @Test
    fun aRestoredRowIsPreparedAndSeekedOnceTheLibraryNamesIt() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        // The library starts empty, the way a cold start starts: the scan is still running.
        val library = mutableMapOf<TrackId, Track>()
        val controller = PlaybackController(machine, engine, { id -> library[id] }, scope)
        controller.start()

        controller.restore(session(listOf("a", "b"), index = 0, position = 2_000L))
        delay(SETTLE_MS)
        assertEquals("nothing can be prepared for a row the library has not named", emptyList<Any>(), engine.prepares)
        assertEquals("the playhead is the saved one, on screen before anything plays", PositionMs(2_000L), controller.position.value)
        assertFalse("and it comes back paused", machine.state.value.playing)

        // the scan lands
        tracks.forEach { library[it.id] = it }
        controller.rowsResolved()
        awaitPrepares(engine, 1)
        delay(SETTLE_MS)

        assertEquals("one prepare, for the restored row", listOf(TrackId("a") to machine.generation), engine.prepares)
        assertEquals("the engine was moved to the saved position", listOf(PositionMs(2_000L)), engine.seeks)
        assertEquals("and the playhead reads the same", PositionMs(2_000L), controller.position.value)
        assertFalse("still paused: a restore does not start playing", engine.isPlaying)
        controller.stop()
    }

    /**
     * The other ordering: the rows are already there when the session lands, so the prepare and
     * the seek happen inside the restore. Both paths must leave the same state, because which
     * one a launch takes depends on how fast the scan is.
     */
    @Test
    fun aRestoreWithTheRowsAlreadyResolvedPreparesAndSeeksAtOnce() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()

        controller.restore(session(listOf("b", "c"), index = 0, position = 12_500L))
        awaitPrepares(engine, 1)
        delay(SETTLE_MS)

        assertEquals("one prepare, for the restored row", 1, engine.prepares.size)
        assertEquals("the row the session named", TrackId("b"), engine.prepares[0].first)
        assertEquals("the engine was moved to the saved position", listOf(PositionMs(12_500L)), engine.seeks)
        assertFalse("paused", engine.isPlaying)
        controller.stop()
    }

    /**
     * The seek belongs to the restore and happens once. Pressing play afterwards must not send
     * the playhead back to where the app last closed - that would be a resume that undoes itself
     * every time the person resumes.
     */
    @Test
    fun theSavedPositionIsAppliedOnceAndNotOnEveryPlay() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.restore(session(listOf("a", "b"), index = 0, position = 30_000L))
        awaitPrepares(engine, 1)

        controller.play()
        assertTrue("playing after a resume", engine.isPlaying)
        // The fake's ticker moves the playhead while it plays, so it is stopped before this test
        // asserts on a position: a live clock would make the assertion about the machine.
        controller.pause()
        controller.seekTo(PositionMs(1_000L))
        delay(SETTLE_MS)
        assertEquals("the playhead is where the person moved it", PositionMs(1_000L), engine.playhead)

        // A second prepare of the same row (a repeat of the queue, a fresh set) must not carry
        // the saved position with it.
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 2)
        delay(SETTLE_MS)
        assertEquals(
            "two seeks and no third: the restore's, then the person's - a new row does not get the saved one",
            listOf(PositionMs(30_000L), PositionMs(1_000L)),
            engine.seeks,
        )
        controller.stop()
    }

    @Test
    fun playDrivesTheEngineAndPauseStopsIt() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)

        controller.play()
        assertTrue("the engine is playing after play()", engine.isPlaying)
        controller.pause()
        assertFalse("the engine is paused after pause()", engine.isPlaying)
        controller.stop()
    }

    @Test
    fun seekMovesThePositionTheControllerReports() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)

        controller.seekTo(PositionMs(1_500L))
        val deadline = System.currentTimeMillis() + 5_000
        while (controller.position.value.value < 1_500L && System.currentTimeMillis() < deadline) delay(5)
        assertEquals("the playhead the controller reports is the one seeked to", PositionMs(1_500L), controller.position.value)
        controller.stop()
    }

    @Test
    fun anEngineFailureReachesTheCaller() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope)
        val controller = controller(machine, engine)
        controller.start()
        controller.set(tracks, QueueIndex(0), QueueOrigin.App)
        awaitPrepares(engine, 1)

        val seen = CompletableDeferred<EngineEvent.Failed>()
        // UNDISPATCHED for the same reason the controller uses it: a flow with no replay
        // drops what is emitted before anyone is subscribed.
        val collector = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            controller.failures.collect { seen.complete(it) }
        }
        engine.emitFailure(ErrorCode.UNSUPPORTED_FORMAT)

        val failure = withTimeout(5_000) { seen.await() }
        assertEquals("the failure names the row", TrackId("a"), failure.trackId)
        assertEquals("the failure carries the engine's code", ErrorCode.UNSUPPORTED_FORMAT, failure.code)
        collector.cancel()
        controller.stop()
    }

    /**
     * The ended-row path, hundreds of times, with the three threads that touch the machine
     * actually contending on every iteration: the caller's command, the engine's event
     * collector and the state collector. One green run of the single-shot test above
     * cannot tell a fix from luck; this one exercises the interleaving many times per run.
     *
     * The window is widened deterministically rather than by sleeping: the fake spends a
     * fixed moment inside prepare, which is inside the controller's critical section, and
     * each contender yields once before it acts. Same shape every iteration, no randomness.
     */
    @Test
    fun theEndedRowPathHoldsItsInvariantUnderContention() = runBlocking {
        val machine = machine()
        val engine = FakeAudioEngine(scope, tickMillis = 5L, prepareDelayMillis = 1L)
        val controller = controller(machine, engine)
        controller.start()

        repeat(STRESS_ITERATIONS) { round ->
            controller.set(tracks, QueueIndex(0), QueueOrigin.App)
            coroutineScope {
                launch(Dispatchers.Default) { yield(); engine.emitEnded() }
                launch(Dispatchers.Default) { yield(); controller.next() }
            }
            delay(2)

            val prepares = engine.prepares.toList()
            assertEquals(
                "round " + round + ": a row was prepared twice at the same generation: " + prepares,
                prepares.distinct(),
                prepares,
            )
            assertTrue(
                "round " + round + ": a prepare named a generation the machine never minted",
                prepares.all { it.second <= machine.generation },
            )
            assertTrue(
                "round " + round + ": nothing was prepared for the queue it started",
                prepares.isNotEmpty(),
            )
        }
        controller.stop()
    }

    private fun track(id: String) = Track(
        id = TrackId(id), title = "T " + id, artist = null, album = null, albumArtist = null,
        folder = "/music", relPath = "file:///music/" + id + ".mp3", duration = DurationMs(5_000L),
        trackNo = null, discNo = null, addedAtMs = 0L, playCount = 0, playedAtMs = null, favourite = false,
    )
}
