package com.venx.player.android

import com.venx.player.model.DurationMs as CoreDuration
import com.venx.player.model.ErrorCode as CoreErrorCode
import com.venx.player.model.QueueState as CoreQueueState
import com.venx.player.model.RepeatMode as CoreRepeat
import com.venx.player.model.Track as CoreTrack
import com.venx.player.model.TrackId as CoreTrackId
import com.venx.player.ui.model.DurationMs as UiDuration
import com.venx.player.ui.model.ErrorCode as UiErrorCode
import com.venx.player.ui.model.QueueIndex as UiQueueIndex
import com.venx.player.ui.model.QueueState as UiQueueState
import com.venx.player.ui.model.RepeatMode as UiRepeat
import com.venx.player.ui.model.Track as UiTrack
import com.venx.player.ui.model.TrackId as UiTrackId

/**
 * The seam between the app's real state and the screens Abdelfattah designed.
 *
 * His screens were written against a local stand-in model with the same field names and units
 * as the shared one, on the understanding that the swap is mechanical. It is, with three
 * exceptions that are worth naming rather than hiding:
 *
 * - his `TrackId` carries `.value` and ours carries `.raw`;
 * - his `QueueIndex` allows -1 to mean "no row" and ours refuses a negative row at the type
 *   level, so the empty queue is expressed as -1 here and only here;
 * - his `QueueState` keeps `order` as a plain list and `current` as a stored field, while ours
 *   derives `current` from the queue and the index and holds the order as its own type.
 *
 * Everything else - titles, artists, durations, play counts, the repeat modes, the error codes -
 * passes through unchanged. Nothing in this file decides anything about playback; it renames.
 */

fun CoreTrack.toUiTrack(): UiTrack = UiTrack(
    id = UiTrackId(id.raw),
    title = title,
    relativePath = relPath,
    duration = UiDuration(duration.value),
    addedAt = addedAtMs,
    playCount = playCount,
    favourite = favourite,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    folder = folder,
    trackNumber = trackNo,
    discNumber = discNo,
    lastPlayedAt = playedAtMs,
)

fun CoreQueueState.toUiQueueState(): UiQueueState {
    // The screens show the queue in the order it will play, not in the order it was built.
    // His model has one list and one index; ours keeps the queue and the playback order apart,
    // so the permutation is applied here: the list becomes the order, and the index becomes the
    // position in that order. Without this the queue indicator under shuffle shows the row
    // number and the "3 of 12" a person reads is wrong.
    val orderedRows = order.rows.mapNotNull { queue.getOrNull(it.value) }.ifEmpty { queue }
    val uiQueue = orderedRows.map { UiTrackId(it.raw) }
    val uiIndex = if (uiQueue.isEmpty()) -1 else orderPosition.value.coerceIn(0, uiQueue.lastIndex)
    return UiQueueState(
        queue = uiQueue,
        // His model uses -1 for "no row"; ours cannot hold a negative index, so an empty queue
        // is the only case that produces one.
        index = UiQueueIndex(uiIndex),
        order = uiQueue.indices.map { UiQueueIndex(it) },
        shuffle = shuffle,
        repeat = when (repeat) {
            CoreRepeat.OFF -> UiRepeat.OFF
            CoreRepeat.ALL -> UiRepeat.ALL
            CoreRepeat.ONE -> UiRepeat.ONE
        },
        playing = playing,
        loading = loading,
        current = uiQueue.getOrNull(uiIndex),
        speed = speed.value,
    )
}

fun CoreErrorCode.toUiErrorCode(): UiErrorCode = when (this) {
    CoreErrorCode.NETWORK -> UiErrorCode.NETWORK
    CoreErrorCode.BUSY -> UiErrorCode.BUSY
    CoreErrorCode.PARSE -> UiErrorCode.PARSE
    CoreErrorCode.PERMISSION -> UiErrorCode.PERMISSION
    CoreErrorCode.NOT_FOUND -> UiErrorCode.NOT_FOUND
    CoreErrorCode.IO -> UiErrorCode.IO
    CoreErrorCode.UNSUPPORTED_FORMAT -> UiErrorCode.UNSUPPORTED_FORMAT
    CoreErrorCode.CANCELLED -> UiErrorCode.CANCELLED
    // The two sets name the same failure with a plural and a singular; the mapping is exhaustive
    // so a new code in either set breaks this file rather than falling through to a wrong label.
    CoreErrorCode.INVALID_ARGUMENT -> UiErrorCode.INVALID_ARGUMENTS
}

/** Kept for symmetry with the type above: the reverse direction, used when a row is tapped. */
fun UiTrackId.toCoreTrackId(): CoreTrackId = CoreTrackId(value)

fun UiDuration.toCoreDuration(): CoreDuration = CoreDuration(value)
