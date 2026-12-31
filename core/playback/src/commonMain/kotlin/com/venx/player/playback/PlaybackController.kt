package com.venx.player.playback

import com.venx.player.model.PlaybackSession
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The glue between the machine and whatever engine is behind [AudioEngine] (P1-C13).
 *
 * It owns no order and decides nothing about what plays next - the machine does that
 * (R5) and the engine only reports what it did. What it owns is the one decision the
 * machine cannot make for itself: **when to prepare**. That decision lives here, in
 * [sync], and nowhere else. It is driven by the current row changing, never by a timer
 * or a poll, and it is refused outright while a restore is pending, so nothing is
 * prepared before the gate opens.
 *
 * [trackFor] resolves a row to the row's [Track]. The machine holds its rows privately
 * and this class deliberately does not reach into it; the caller - the app, which has
 * the repository - supplies the lookup.
 */
class PlaybackController(
    private val machine: QueueMachine,
    private val engine: AudioEngine,
    private val trackFor: (TrackId) -> Track?,
    private val scope: CoroutineScope,
) {

    /** The row and generation last handed to the engine, so a repeat is not a prepare. */
    private var prepared: Pair<TrackId, Long>? = null

    /**
     * A playhead a restore asked for, held until the row it belongs to can be prepared.
     *
     * A saved queue names its rows by id, and on a cold start the library has not resolved
     * those ids yet - the scan is still running. Nothing can be prepared then, so the position
     * waits here instead of being dropped or lost: the first prepare of the restored row is the
     * moment it can be handed over, and after that it is gone, because the next prepare of that
     * row is a fresh start and not a resume.
     */
    private var pendingRestorePosition: PositionMs? = null

    /**
     * The rate last handed to the engine. The machine's speed is applied here, in the same
     * sync that prepares and starts playback, so a rate set while nothing is prepared is
     * already in force by the time the first row starts.
     */
    private var appliedRate: PlaybackRate? = null
    private var eventsJob: Job? = null
    private var stateJob: Job? = null

    /**
     * One door for the machine. It has no lock of its own, and this class touches it from
     * three places: a caller's thread, the engine's event collector and the state
     * collector. Serialising here is what makes "callers may call from any thread" true
     * for the controller as well as for the engine, and it is what stops two paths from
     * deciding to prepare the same row at the same moment.
     */
    private val door = Mutex()

    private val _position = MutableStateFlow(PositionMs(0))

    /** The playhead, observable: what a progress bar reads. */
    val position: StateFlow<PositionMs> = _position

    private val _failures = MutableSharedFlow<EngineEvent.Failed>(extraBufferCapacity = 16)

    /**
     * Engine failures, for a caller that has something to say about them. The machine
     * drops `EngineEvent.Failed` - it has no state for it - so without this the fact that
     * a row could not be played would reach nobody.
     */
    val failures: SharedFlow<EngineEvent.Failed> = _failures

    /**
     * Starts listening. Idempotent: a second call does not double-subscribe.
     *
     * The event collector is launched UNDISPATCHED, so it is subscribed to the engine
     * before this returns. That matters because [AudioEngine.events] has no replay: a
     * launched-but-not-yet-running collector drops whatever the engine emits in the
     * meantime, and the engine's first ended event is exactly the one a caller produces
     * right after starting. "Call start() before the first command" is only a promise if
     * start() has actually subscribed when it returns.
     *
     * The state collector stays dispatched: its flow replays the current state, so a
     * late subscription loses nothing, and running it here would put a prepare on the
     * caller's thread.
     */
    fun start() {
        if (eventsJob != null) return
        eventsJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.collect { event ->
                if (event is EngineEvent.Failed) _failures.tryEmit(event)
                door.withLock {
                    machine.onEngineEvent(event)
                    _position.value = machine.position
                }
            }
        }
        stateJob = scope.launch { machine.state.collect { sync() } }
    }

    fun stop() {
        eventsJob?.cancel(); eventsJob = null
        stateJob?.cancel(); stateJob = null
    }

    /**
     * Applies a saved session through the machine's own restore, then prepares what it
     * restored to. The gate is the machine's: this does not open it early, it is the
     * call that opens it.
     */
    suspend fun restore(session: PlaybackSession) = door.withLock {
        pendingRestorePosition = session.position.takeIf { it.value > 0L }
        machine.restore(session)
        // AC-21: the player comes back at the last position, paused. The machine restores the
        // position and forces playing to false; the screen reads this flow, so it has to carry
        // the restored value before anything is prepared.
        _position.value = machine.position
        syncLocked()
    }

    /**
     * The library has rows it did not have when the session was restored.
     *
     * Nothing else changes at that moment - the queue state is the same value it was a second
     * ago - so the state collector does not fire and the prepare decision is not re-run. This is
     * the call that re-runs it: a queue restored before the scan landed gets its row prepared,
     * and its saved position applied, as soon as the row exists.
     */
    suspend fun rowsResolved() = door.withLock { syncLocked() }

    /** Sets a queue and prepares the row it starts on. */
    suspend fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> =
        door.withLock {
            val result = machine.set(tracks, startAt, origin)
            syncLocked()
            result
        }

    suspend fun next(origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> = door.withLock {
        val result = machine.next(origin)
        syncLocked()
        result
    }

    suspend fun previous(origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> = door.withLock {
        val result = machine.previous(origin)
        syncLocked()
        result
    }

    suspend fun jumpTo(index: QueueIndex, origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> =
        door.withLock {
            val result = machine.jumpTo(index, origin)
            syncLocked()
            result
        }

    /** Play, and start the engine only if the machine says it is playing. */
    /**
     * R12: takes a row out of the queue. The row that takes its place becomes current if the
     * removed row was, so playback continues into it rather than stopping - which is what AC-16
     * asserts, and the reason this goes through [syncLocked] like every other command.
     */
    suspend fun remove(index: QueueIndex, origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> =
        door.withLock {
            val result = machine.remove(index, origin)
            syncLocked()
            result
        }

    /**
     * R11: reorders the queue. Through the same door as every other command, so a reorder and the
     * sync that follows it cannot interleave with a prepare.
     */
    suspend fun move(from: QueueIndex, to: QueueIndex, uid: Int, isMediaNotification: Boolean = false): VenxResult<Unit> =
        door.withLock {
            val result = machine.move(from, to, uid, isMediaNotification)
            syncLocked()
            result
        }

    /** R10: shuffle, app-only, and the row that is playing stays the row that is playing. */
    suspend fun setShuffle(on: Boolean, uid: Int, isMediaNotification: Boolean = false): VenxResult<Unit> =
        door.withLock {
            val result = machine.setShuffle(uid, isMediaNotification, on)
            syncLocked()
            result
        }

    /**
     * R4 with 4.9: speed, app-only. Through the door like every other command, and followed by
     * the same sync, which is what carries the new rate to the engine.
     */
    suspend fun setSpeed(rate: PlaybackRate, uid: Int, isMediaNotification: Boolean = false): VenxResult<Unit> =
        door.withLock {
            val result = machine.setSpeed(uid, isMediaNotification, rate)
            syncLocked()
            result
        }

    /** R7: repeat off, all, one. */
    suspend fun setRepeat(mode: RepeatMode, uid: Int, isMediaNotification: Boolean = false): VenxResult<Unit> =
        door.withLock {
            val result = machine.setRepeat(uid, isMediaNotification, mode)
            syncLocked()
            result
        }

    /** R6: this track plays next. Through the door, so the row is prepared like any other. */
    suspend fun insert(track: Track, origin: QueueOrigin = QueueOrigin.App) = door.withLock {
        machine.insert(track, origin)
        syncLocked()
    }

    /** And this one plays last. */
    suspend fun append(track: Track, origin: QueueOrigin = QueueOrigin.App) = door.withLock {
        machine.append(track, origin)
        syncLocked()
    }

    /** Puts the last removed row back where it was. */
    suspend fun undoRemove(): VenxResult<Track?> = door.withLock {
        val result = machine.undoRemove()
        syncLocked()
        result
    }

    suspend fun play(origin: QueueOrigin = QueueOrigin.App) = door.withLock {
        machine.play(origin)
        syncLocked()
    }

    suspend fun pause(origin: QueueOrigin = QueueOrigin.App) = door.withLock {
        machine.pause(origin)
        syncLocked()
    }

    /** Seek, in the machine's clamped position, and hand the engine the same value. */
    suspend fun seekTo(at: PositionMs) = door.withLock {
        machine.seekTo(at)
        val clamped = machine.position
        _position.value = clamped
        engine.seekTo(clamped)
    }

    /**
     * The one place a prepare is decided.
     *
     * Nothing while a restore is pending; nothing when there is no current row; nothing
     * when the engine already holds this row at this generation. Everything else asks
     * the engine to prepare the current row under the machine's current generation.
     */
    private suspend fun sync() = door.withLock { syncLocked() }

    /** The same decision, with the door already held. */
    private suspend fun syncLocked() {
        if (machine.restoring) return
        val state = machine.state.value
        val current = state.current ?: return
        val generation = machine.generation
        if (prepared != (current to generation)) {
            val track = trackFor(current) ?: return
            prepared = current to generation
            engine.prepare(track, generation)
            // The restored playhead belongs to this row, and this is the first time it could be
            // handed over. Once only: a later prepare of the same row is a fresh start.
            pendingRestorePosition?.let { at ->
                pendingRestorePosition = null
                _position.value = at
                engine.seekTo(at)
            }
        }
        // The rate follows the machine for the same reason: it is state, not an event, so it is
        // applied wherever the state is, including on the sync that a restore ends with.
        val rate = machine.speed
        if (appliedRate != rate) {
            appliedRate = rate
            engine.setRate(rate)
        }
        // The transport follows the machine, and only after a prepare: an engine with
        // nothing prepared has nothing to play.
        if (state.playing) engine.play() else engine.pause()
    }
}
