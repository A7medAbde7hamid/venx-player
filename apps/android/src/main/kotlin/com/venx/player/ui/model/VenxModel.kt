package com.venx.player.ui.model

/**
 * Local stand-ins for the shared model. At integration these types come from the team's
 * shared module (Track, TrackId, QueueIndex, PositionMs, DurationMs, VenxResult, ErrorCode).
 * The field names and units match the contract given for this slice so the swap is mechanical.
 */

@JvmInline
value class TrackId(val value: String)

/** Milliseconds. The unit is in the type so no bare Long reaches the UI. */
@JvmInline
value class DurationMs(val value: Long)

@JvmInline
value class PositionMs(val value: Long)

@JvmInline
value class QueueIndex(val value: Int) {
    val isSet: Boolean get() = value >= 0
}

enum class RepeatMode { OFF, ALL, ONE }

enum class QueueOrigin { APP, EXTERNAL, RESTORE }

data class Track(
    val id: TrackId,
    val title: String,
    val relativePath: String,
    val duration: DurationMs,
    val addedAt: Long,
    val playCount: Int = 0,
    val favourite: Boolean = false,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val folder: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val lastPlayedAt: Long? = null,
)

data class QueueState(
    val queue: List<TrackId> = emptyList(),
    val index: QueueIndex = QueueIndex(-1),
    val order: List<QueueIndex> = emptyList(),
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val current: TrackId? = null,
    /** The playback rate, 1.0 being normal. Carried so a screen can show what the player is doing. */
    val speed: Float = 1f,
) {
    val hasTrack: Boolean get() = current != null
}

enum class ErrorCode { NETWORK, BUSY, PARSE, PERMISSION, NOT_FOUND, IO, UNSUPPORTED_FORMAT, CANCELLED, INVALID_ARGUMENTS }

sealed interface VenxResult<out T> {
    data class Success<T>(val value: T) : VenxResult<T>
    data object Empty : VenxResult<Nothing>
    data class Failure(val code: ErrorCode, val detail: String, val retryable: Boolean) : VenxResult<Nothing>
}

sealed interface EngineEvent {
    data class Failed(val code: ErrorCode, val detail: String, val retryable: Boolean) : EngineEvent
}

/** What a previous session looked like, handed to the controller at start. */
data class Session(
    val lastTrackId: TrackId? = null,
    val position: PositionMs = PositionMs(0),
    val queue: List<TrackId> = emptyList(),
)
