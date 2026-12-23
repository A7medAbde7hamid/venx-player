package com.venx.player.playback

import com.venx.player.model.PlaybackSession
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import kotlinx.coroutines.flow.StateFlow

/**
 * INV-1: the single queue owner. Contract only — the machine is P1-C5's work and
 * the generation counter is part of it (FINAL_ARCHITECTURE.md 5.2, 10).
 *
 * `state` is the whole of what a consumer may see. The mutator is
 * [QueueWriter], which is `internal`, so no module outside this one can reach it.
 *
 * `state.loading` means the engine is preparing a track for playback. It is not
 * the restore flag: a restore in flight answers through the mutators' return
 * value, as a refusal, and never through `loading`.
 *
 * The four mutators answer with [VenxResult] rather than a bare `Track?`, so that
 * an empty queue and a refusal cannot be read as the same thing. They never
 * return `Empty`: a command is not a query, and INV-3's three-way distinction
 * belongs to reads.
 *
 * `Ok(null)` is a fact about the state the command left behind: the command was
 * accepted and there is now no current row. It never means "nothing happened".
 * A command that was not carried out, and so left the state as it found it, is
 * `Failed`.
 *
 * The refusals the amendment names:
 *
 * - `Failed(ErrorCode.IO, "queue restoring", retryable = false)` while
 *   `QueueStore.load()` is outstanding.
 * - `Failed(ErrorCode.PERMISSION, ...)` when the controller policy denies the
 *   command (SECURITY_SPEC SR-22). The platform adapter maps it to its
 *   permission-denied constant once, at the boundary.
 * - `Failed(ErrorCode.INVALID_ARGUMENT, ...)` for a caller bug: `set` with an
 *   empty list or a start outside it, `jumpTo` on a row outside the play order.
 *   It exists to make the bug visible, not to be handled gracefully, so it
 *   carries no user-facing copy and no retry path.
 *
 * The detail string on any of them is diagnostic, not user-visible text.
 */
interface Queue {
    val state: StateFlow<QueueState>

    /**
     * Starts a queue at [startAt]. `Ok(track)` carries the track that started;
     * `Ok(null)` only when the queue ends up with no current row. An empty
     * [tracks], or a [startAt] outside it, is refused with
     * `ErrorCode.INVALID_ARGUMENT`: nothing moved, so it is `Failed`, never
     * `Ok(null)`.
     */
    fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin): VenxResult<Track?>

    /**
     * `Ok(track)` carries the track current after the command. On the last row
     * with repeat off that is the row itself: it stays current, the position
     * sits at the end and `playing` is false. The index not moving is not the
     * same as nothing happening, so that case is neither `Ok(null)` nor
     * `Failed`. `Ok(null)` only when the queue has no current row at all. A
     * refusal is `Failed`.
     */
    fun next(): VenxResult<Track?>

    /**
     * `Ok(track)` carries the track current after the command; `Ok(null)` only
     * when the queue has no current row at all. A refusal is `Failed`.
     *
     * On the first row it is `Ok(that track)`: the row restarts from 0:00 and
     * never wraps, whatever the repeat mode (P1_QUEUE_STATE_MACHINE R3, cases
     * 3.5 and 3.6). `Ok(null)` there would tell the caller to clear a queue that
     * is still playing.
     */
    fun previous(): VenxResult<Track?>

    /**
     * `Ok(track)` carries the track at [index], or `Ok(null)` when the queue has
     * no current row. An [index] that is not in the play order is refused with
     * `ErrorCode.INVALID_ARGUMENT`: the queue keeps the current row it had, so
     * this is never `Ok(null)`.
     */
    fun jumpTo(index: QueueIndex): VenxResult<Track?>

    fun onTrackEnded(generation: Long, trackId: TrackId)
    fun restore(saved: PlaybackSession)
    suspend fun snapshot(): PlaybackSession
}

/**
 * The one mutator. Implemented once, in core:playback, and deliberately not
 * visible outside it: a second writer is what the generation counter cannot stop
 * and what `checkQueueWriters` will catch once C5 writes it.
 */
internal interface QueueWriter {
    fun apply(transition: QueueTransition): QueueState
}
