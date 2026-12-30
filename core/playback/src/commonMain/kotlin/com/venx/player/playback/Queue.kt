package com.venx.player.playback

import com.venx.player.model.PlaybackSession
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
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
 * the restore flag: a restore in flight answers through the commands' return
 * value, as a refusal, and never through `loading`.
 *
 * The four commands answer with [VenxResult] rather than a bare `Track?`, so that
 * an empty queue and a refusal cannot be read as the same thing. They never
 * return `Empty`: a command is not a query, and INV-3's three-way distinction
 * belongs to reads.
 *
 * `Ok(null)` is a fact about the state the command left behind: the command was
 * accepted and there is now no current row. It never means "nothing happened".
 * The reverse also holds: a command that was carried out and leaves the state as
 * it found it is still `Ok`, and `jumpTo` the current row answers `Ok(that track)`
 * either way. Only a command that was not carried out is `Failed`.
 *
 * The refusals this contract names:
 *
 * - `Failed(ErrorCode.IO, "queue restoring", retryable = false)` while a restore
 *   is pending. The machine is constructed with one pending; `restore` and `set`
 *   both open the gate, and a restore arriving after a `set` is ignored.
 * - `Failed(ErrorCode.PERMISSION, ...)` when the controller policy denies the
 *   command (SECURITY_SPEC SR-22). Only `set` and `jumpTo` can be denied:
 *   `next`, `previous` and seek are standard transport, which SR-22 keeps open to
 *   any connected controller. The platform adapter maps the code to its
 *   permission-denied constant once, at the boundary.
 * - `Failed(ErrorCode.INVALID_ARGUMENT, ...)` for a caller bug: `set` with an
 *   empty list or a start outside it, `jumpTo` on a row outside the play order.
 *   It exists to make the bug visible, not to be handled gracefully, so it
 *   carries no user-facing copy and no retry path.
 *
 * An empty [PlaybackSession] is a legal value: restoring it is how a startup with
 * nothing saved opens the gate. It is not a special case and must not be rejected.
 *
 * The detail string on any of them is diagnostic, not user-visible text.
 */
interface Queue {
    val state: StateFlow<QueueState>

    /**
     * Starts a queue at [startAt]. `Ok(track)` carries the track that started.
     * There is no `Ok(null)` here: a queue with no rows, or a [startAt] outside
     * them, is refused with `ErrorCode.INVALID_ARGUMENT`, because nothing moved
     * and a refusal is `Failed`. Emptying a queue is not this command.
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
     * `Ok(track)` carries the track at [index]. An [index] that is not in the play
     * order is refused with `ErrorCode.INVALID_ARGUMENT`: the queue keeps the
     * current row it had, so nothing moved and this is `Failed`, never `Ok(null)`.
     */
    fun jumpTo(index: QueueIndex): VenxResult<Track?>

    /**
     * R12: takes one row out of the queue. The row that takes its place becomes current
     * if the removed row was the current one (D-13: playback continues into it), and the
     * play order is rebuilt from the order in force rather than left describing rows that
     * are gone. `Ok(track)` carries the row current afterwards, or `Ok(null)` when the
     * queue is now empty.
     */
    fun remove(index: QueueIndex): VenxResult<Track?>

    /**
     * R13: empties the queue. Shuffle and repeat are modes, not queue contents, so they
     * survive a clear; the playhead and the playing flag do not.
     */
    fun clear(): VenxResult<Unit>

    /**
     * R11: moves the row at [from] to [to]. A move, not a swap, and app-only like every other
     * edit of the queue. What is playing keeps playing and is not restarted; the play order is
     * rebuilt so it stays a permutation of the rows. A row outside the queue is refused with
     * [ErrorCode.INVALID_ARGUMENT].
     */
    fun move(from: QueueIndex, to: QueueIndex, uid: Int, isMediaNotification: Boolean): VenxResult<Unit>

    /**
     * R10: shuffle permutes once and keeps the current row current. App-only: a controller
     * belonging to somebody else may press play, not change the order this person will hear.
     */
    fun setShuffle(uid: Int, isMediaNotification: Boolean, on: Boolean): VenxResult<Unit>

    /** R7: repeat has three states everywhere, and is app-only for the same reason shuffle is. */
    fun setRepeat(uid: Int, isMediaNotification: Boolean, mode: RepeatMode): VenxResult<Unit>

    /**
     * R6: the row that plays next. With shuffle on it goes immediately after the current row,
     * because "next" is a promise about the row after this one and not about the list.
     */
    fun insert(track: Track, origin: QueueOrigin = QueueOrigin.App)

    /**
     * The row that plays last: appended to the end of the queue and to the end of the play order,
     * wherever the playhead is. The other half of the pair above, and a different promise.
     */
    fun append(track: Track, origin: QueueOrigin = QueueOrigin.App)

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
