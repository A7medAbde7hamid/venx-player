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
import org.junit.Assert.fail
import org.junit.Test

/**
 * What every [AudioEngine] must do, written once and run against every implementation.
 *
 * The point of this class is that the fake and the Media3 adapter pass the *same*
 * assertions: if a case has to be reworded for the adapter, the interface is wrong and
 * the work stops rather than the suite bending. Nothing here knows about ExoPlayer or
 * about the fake - only about the interface, the events it promises, and the generation
 * token the queue depends on.
 *
 * A subclass supplies a fresh engine, a track it can actually play, and a track it
 * cannot open. A real engine needs a real file for the first; the adapter test ships a
 * short one as a test asset.
 */
abstract class AudioEngineContract {

    /** A fresh engine for one test, cancelled with [scope] afterwards. */
    protected abstract fun newEngine(scope: CoroutineScope): AudioEngine

    /** A track this engine can open and play to its end. */
    protected abstract fun playableTrack(): Track

    /** A track this engine cannot open, so prepare must refuse it. */
    protected abstract fun unplayableTrack(): Track

    private var scope: CoroutineScope? = null

    @After
    fun tearDown() {
        scope?.cancel()
        scope = null
    }

    private fun freshScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }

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
        val result = engine.prepare(playableTrack(), generation)
        assertTrue("prepare of a playable track must succeed, got " + result, result is VenxResult.Ok)
        val prepared = (result as VenxResult.Ok).value
        assertEquals("the generation carried in is the generation handed back", generation, prepared.generation)
        assertTrue("a prepare hands back a Ready, not a bare token", prepared is Prepared.Ready)
        val ready = prepared as Prepared.Ready
        assertEquals("the prepared row is the row that was asked for", playableTrack().id, ready.track)
        assertTrue("a prepared row reports a length to park the playhead at", ready.duration.value > 0L)
        engine.release()
    }

    @Test
    fun prepareOfATrackItCannotOpenIsRefused() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val result = engine.prepare(unplayableTrack(), 1L)
        assertTrue("a track the engine cannot open is refused, never Ok", result is VenxResult.Failed)
        engine.release()
    }

    @Test
    fun playingReportsPositionsAndEndsWithTheSameGeneration() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        val generation = 7L
        val track = playableTrack()
        engine.prepare(track, generation)
        engine.play()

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
        engine.release()
    }

    @Test
    fun seekMovesTheReportedPosition() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        engine.prepare(playableTrack(), 3L)
        val target = PositionMs(SEEK_TARGET_MS)
        engine.seekTo(target)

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
        engine.release()
    }

    @Test
    fun releaseStopsEvents() = runBlocking {
        val scope = freshScope()
        val engine = newEngine(scope)
        val events = collect(engine, scope)
        engine.prepare(playableTrack(), 9L)
        engine.play()
        engine.release()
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
        const val PLAY_TIMEOUT_MS = 20_000L
        const val RELEASE_QUIET_MS = 2_000L
        const val SEEK_TARGET_MS = 1_000L
    }
}
