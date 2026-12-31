package com.venx.player.testing.engine

import com.venx.player.model.PositionMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import com.venx.player.playback.AudioEngine
import com.venx.player.playback.EngineEvent
import com.venx.player.playback.Prepared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * What every [AudioEngine] must do, written once and run against every implementation.
 *
 * The point of this class is that the fake and the Media3 adapter pass the *same*
 * assertions: if a case has to be reworded for the adapter, the interface is wrong and
 * the work stops rather than the suite bending. Nothing here knows about ExoPlayer or
 * about the fake - only about the interface, the events it promises, and the generation
 * token the queue depends on.
 *
 * A subclass supplies a fresh engine, a track it can actually play, a track it cannot
 * open, and a track that opens but cannot be decoded. A real engine needs real files for
 * the first and the last; the adapter test ships them as test assets.
 *
 * **Every command is issued from this suite's own thread, never from the engine's.** That
 * is A-30: an engine is driven by a service, a media session and the UI at once in
 * production, so an engine that only works when its caller happens to be on the right
 * thread is broken. [assertCallerIsNotOnTheEnginesThread] is the half an engine with a
 * thread of its own can answer - it runs on the caller thread, and a refactor that moved
 * the calls onto the engine's looper would fail there instead of passing quietly.
 */
abstract class AudioEngineContract {

    /** A fresh engine for one test, cancelled with [scope] afterwards. */
    protected abstract fun newEngine(scope: CoroutineScope): AudioEngine

    /** A track this engine can open and play to its end. */
    protected abstract fun playableTrack(): Track

    /** A track this engine cannot open, so prepare must refuse it (A-31, first half). */
    protected abstract fun unplayableTrack(): Track

    /**
     * A track that opens - the file exists and is readable - but whose bytes are not
     * audio (A-31, second half). prepare must not refuse it; the failure comes through
     * [AudioEngine.events], the way a decoder reports one.
     */
    protected abstract fun undecodableTrack(): Track

    /**
     * Called on the caller thread before every command. An engine that owns a thread of
     * its own overrides this to fail if the suite ever drives it from that thread.
     */
    protected open fun assertCallerIsNotOnTheEnginesThread() {}

    /**
     * The name of the thread the suite issues commands from. A subclass can assert the
     * commands really arrive on it, which is what fails if [call] ever stops routing
     * through the suite's own thread.
     */
    protected fun callerThreadName(): String = CALLER_THREAD_NAME

    private var scope: CoroutineScope? = null

    /** The thread every engine command is issued from. Not the engine's own looper. */
    private val caller = Executors.newSingleThreadExecutor { r -> Thread(r, CALLER_THREAD_NAME) }

    @After
    fun tearDown() {
        caller.shutdownNow()
        scope?.cancel()
        scope = null
    }

    private fun freshScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }

    /** One engine command, issued from the suite's caller thread (A-30). */
    private fun <T> call(block: suspend () -> T): T = caller.submit(
        Callable {
            assertCallerIsNotOnTheEnginesThread()
            runBlocking { block() }
        },
    ).get()

    private suspend fun collect(engine: AudioEngine, scope: CoroutineScope): Channel<EngineEvent> {
        val channel = Channel<EngineEvent>(Channel.UNLIMITED)
        scope.launch { engine.events.collect { channel.send(it) } }
        // The flow has no replay: an event emitted before the collector subscribes is
        // dropped, so the test waits for the subscription instead of racing it. The
        // same rule binds production code - subscribe before the first command.
        delay(50)
        return channel
    }

    @Test
    fun prepareEchoesTheGenerationItWasGiven() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val generation = 41L
        val result = call { engine.prepare(playableTrack(), generation) }
        assertTrue("prepare of a playable track must succeed, got " + result, result is VenxResult.Ok)
        val prepared = (result as VenxResult.Ok).value
        assertEquals("the generation carried in is the generation handed back", generation, prepared.generation)
        assertTrue("a prepare hands back a Ready, not a bare token", prepared is Prepared.Ready)
        val ready = prepared as Prepared.Ready
        assertEquals("the prepared row is the row that was asked for", playableTrack().id, ready.track)
        assertTrue("a prepared row reports a length to park the playhead at", ready.duration.value > 0L)
        call { engine.release() }
    }

    @Test
    fun prepareOfATrackItCannotOpenIsRefused() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val result = call { engine.prepare(unplayableTrack(), 1L) }
        assertTrue("a track the engine cannot open is refused, never Ok", result is VenxResult.Failed)
        call { engine.release() }
    }

    /**
     * A-31's other half, and the one that keeps the openability check from growing into a
     * gate: a source that opens is never refused at prepare time, whatever it contains.
     * The decoder's opinion arrives as an event, where the queue can act on it.
     */
    @Test
    fun aSourceThatOpensButCannotBeDecodedFailsThroughEventsNotThroughPrepare() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        val track = undecodableTrack()

        val result = call { engine.prepare(track, 5L) }
        assertTrue(
            "a source the engine can open must not be refused at prepare time, got " + result,
            result !is VenxResult.Failed,
        )

        var failure: EngineEvent.Failed? = null
        withTimeout(PLAY_TIMEOUT_MS) {
            while (failure == null) {
                val event = events.receive()
                if (event is EngineEvent.Failed) failure = event
            }
        }
        assertEquals("the failure that arrives names the row that failed", track.id, failure!!.trackId)
        call { engine.release() }
    }

    @Test
    fun playingReportsPositionsAndEndsWithTheSameGeneration() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        val generation = 7L
        val track = playableTrack()
        call { engine.prepare(track, generation) }
        call { engine.play() }

        var sawPosition = false
        var ended: EngineEvent.Ended? = null
        withTimeout(PLAY_TIMEOUT_MS) {
            while (ended == null) {
                when (val event = events.receive()) {
                    is EngineEvent.Position -> sawPosition = true
                    is EngineEvent.Ended -> ended = event
                    else -> Unit
                }
            }
        }
        assertTrue("a playing engine reports its position at least once", sawPosition)
        val endedEvent = ended ?: error("a playing engine reports an ended event at the end of the row")
        assertEquals("the ended event carries the generation of the prepare it ends", generation, endedEvent.generation)
        assertEquals("the ended event names the row that ended", track.id, endedEvent.trackId)
        call { engine.release() }
    }

    @Test
    fun seekMovesTheReportedPosition() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        call { engine.prepare(playableTrack(), 3L) }
        val target = PositionMs(SEEK_TARGET_MS)
        call { engine.seekTo(target) }

        var reached: Long? = null
        withTimeout(PLAY_TIMEOUT_MS) {
            while (reached == null) {
                val event = events.receive()
                if (event is EngineEvent.Position) reached = event.position.value
            }
        }
        assertTrue(
            "a seek to " + target.value + "ms is reported at that position, not at the start; got " + reached,
            reached!! >= SEEK_TARGET_MS,
        )
        call { engine.release() }
    }

    @Test
    fun theRateStartsAtNormalSpeedAndRoundTrips() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        assertEquals("an engine starts at normal speed", 1f, engine.rate.value, 0f)
        call { engine.setRate(com.venx.player.model.PlaybackRate(1.5f)) }
        assertEquals("the rate the engine reports is the rate it was given", 1.5f, engine.rate.value, 0f)
        call { engine.setRate(com.venx.player.model.PlaybackRate(0.75f)) }
        assertEquals(0.75f, engine.rate.value, 0f)
        call { engine.release() }
    }

    @Test
    fun releaseStopsEvents() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        call { engine.prepare(playableTrack(), 9L) }
        call { engine.play() }
        call { engine.release() }
        // Anything already in flight is allowed; what must not happen is a new ended
        // event after release, which is what a leaked player would produce.
        var endedAfterRelease = false
        try {
            withTimeout(RELEASE_QUIET_MS) {
                while (true) {
                    val event = events.receive()
                    if (event is EngineEvent.Ended) endedAfterRelease = true
                }
            }
        } catch (_: Throwable) {
            // the timeout is the expected exit
        }
        assertTrue("a released engine does not report an ended event", !endedAfterRelease)
    }

    private companion object {
        const val CALLER_THREAD_NAME = "contract-caller"
        const val PLAY_TIMEOUT_MS = 20_000L
        const val RELEASE_QUIET_MS = 2_000L
        const val SEEK_TARGET_MS = 1_000L
    }
}
