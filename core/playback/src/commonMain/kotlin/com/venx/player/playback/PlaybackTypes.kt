package com.venx.player.playback


import com.venx.player.model.DurationMs
import com.venx.player.model.ErrorCode
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId


/**
 * The contract's own types (FINAL_ARCHITECTURE.md 5.2).
 *
 * They live in core:playback rather than core:model because they describe what
 * happened, not what is true. FINAL_ARCHITECTURE 5.2 names all four and fixes one
 * member of them, Prepared.generation, which the ended event echoes. The cases and
 * the remaining fields are this implementation's own, supplied here rather than in
 * the shared model, and they are recorded as such rather than read as contract.
 */


/** Who asked for a change. Three callers exist and R4 treats them differently. */
sealed interface QueueOrigin {
    data object App : QueueOrigin
    data object MediaNotification : QueueOrigin
    data object Controller : QueueOrigin
}


/**
 * The cause of a queue change, never the state it produced: QueueWriter.apply
 * computes the result and returns it, so a transition cannot disagree with the
 * state that resulted from it.
 */
sealed interface QueueTransition {
    data class Set(val tracks: List<Track>, val startAt: QueueIndex, val origin: QueueOrigin) : QueueTransition
    data class Play(val origin: QueueOrigin) : QueueTransition
    data class Pause(val origin: QueueOrigin) : QueueTransition
    data class Seek(val at: PositionMs, val uid: Int, val isMediaNotification: Boolean) : QueueTransition
    data class Next(val origin: QueueOrigin) : QueueTransition
    data class Previous(val origin: QueueOrigin) : QueueTransition
    data class Jump(val index: QueueIndex, val origin: QueueOrigin) : QueueTransition
    data class Ended(val generation: Long, val trackId: TrackId) : QueueTransition
    data class Shuffle(val on: Boolean, val uid: Int, val isMediaNotification: Boolean) : QueueTransition
    data class Repeat(val mode: RepeatMode, val uid: Int, val isMediaNotification: Boolean) : QueueTransition
    data class Speed(val rate: PlaybackRate, val uid: Int, val isMediaNotification: Boolean) : QueueTransition
    /** R6: the new row goes immediately after the current one, so it plays next. */
    data class Insert(val track: Track, val origin: QueueOrigin) : QueueTransition

    /** The new row goes to the end of the queue, wherever the playhead happens to be. */
    data class Append(val track: Track, val origin: QueueOrigin) : QueueTransition
    data class Remove(val index: QueueIndex, val origin: QueueOrigin) : QueueTransition

    /**
     * The row that was removed, back where it was: the undo of [Remove].
     *
     * It carries the row itself, because the machine has already forgotten it by the time this
     * arrives, and the index and order slot it came from, because "back" has to mean the place it
     * left rather than the end of the queue.
     */
    data class Restore(val removed: com.venx.player.model.RemovedRow, val track: Track, val origin: QueueOrigin) : QueueTransition

    /**
     * Reorder: the row at [from] takes the place of the row at [to], and everything between them
     * shifts by one. A move, not a swap - a swap is the same gesture with a different result for
     * every row it did not name.
     */
    data class Move(val from: QueueIndex, val to: QueueIndex, val origin: QueueOrigin) : QueueTransition
    data class Clear(val origin: QueueOrigin) : QueueTransition
}


/** What the engine reports. FINAL_ARCHITECTURE.md 5.2: prepared, ended, failed, position. */
sealed interface EngineEvent {
    data class Prepared(val prepared: com.venx.player.playback.Prepared) : EngineEvent
    data class Ended(val generation: Long, val trackId: TrackId) : EngineEvent
    data class Failed(val trackId: TrackId, val code: ErrorCode) : EngineEvent
    data class Position(val position: PositionMs) : EngineEvent
}


/**
 * What the engine hands back once a track is prepared for playback.
 *
 * It carries the generation the queue minted when it asked for that prepare, and
 * the ended event echoes it back. The machine must not read its own counter at
 * callback time: a late ended event for a track the queue has already left would
 * then match the current counter, and the anti-double-advance check would pass
 * on exactly the case it exists to catch.
 */
sealed interface Prepared {
    val generation: Long


    /**
     * A prepared row. `track` is the row the engine holds and `duration` is its
     * length, which is the end position R2 parks at; `generation` is the token
     * minted for this prepare and echoed on the ended event.
     */
    data class Ready(
        override val generation: Long,
        val track: TrackId,
        val duration: DurationMs,
    ) : Prepared
}
