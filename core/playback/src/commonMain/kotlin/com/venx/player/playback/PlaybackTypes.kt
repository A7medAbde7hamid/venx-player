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
 * The contract's own types (FINAL_ARCHITECTURE.md 5.2). They live in
 * core:playback rather than core:model because they describe what happened, not
 * what is true, and the document names them without specifying their cases, so
 * the cases are filled in here.
 */


/** Who asked for a change. Three callers exist and R4 treats them differently. */
sealed interface QueueOrigin {
    data object App : QueueOrigin
    data object MediaNotification : QueueOrigin
    data object Controller : QueueOrigin
}


/**
 * The cause of a queue change, never the state it produced: QueueWriter.apply
 * computes the result and returns it, so there is one source of truth for the
 * state and a transition cannot disagree with it.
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
    data class Insert(val track: Track, val origin: QueueOrigin) : QueueTransition
}


/** What the engine reports. FINAL_ARCHITECTURE.md 5.2: prepared, ended, failed, position. */
sealed interface EngineEvent {
    data class Prepared(val prepared: com.venx.player.playback.Prepared) : EngineEvent
    data class Ended(val generation: Long, val trackId: TrackId) : EngineEvent
    data class Failed(val trackId: TrackId, val code: ErrorCode) : EngineEvent
    data class Position(val position: PositionMs) : EngineEvent
}


/**
 * The engine's answer to prepare(). AudioEngine returns VenxResult<Prepared>, so
 * failure is expressed there and this carries the success shape only: which row
 * and how long it is, which is the end position R2 needs.
 */
sealed interface Prepared {
    data class Ready(val track: TrackId, val duration: DurationMs) : Prepared
}
