package com.venx.player.model

/** Stable track identity. The corpus names tracks t0..t20 and expects them to survive a restart. */
@JvmInline
value class TrackId(val raw: String) {
    init { require(raw.isNotBlank()) { "TrackId must not be blank" } }
}

@JvmInline
value class PlaylistId(val raw: String) {
    init { require(raw.isNotBlank()) { "PlaylistId must not be blank" } }
}

@JvmInline
value class SourceId(val raw: String) {
    init { require(raw.isNotBlank()) { "SourceId must not be blank" } }
}

/**
 * A row in the queue. Not a track: the same track may occupy two rows, which is
 * why the queue is a list of ids and the row is its own type.
 */
@JvmInline
value class QueueIndex(val value: Int) {
    init { require(value >= 0) { "QueueIndex must not be negative" } }
}

/** Where we are in the playback order, which is the shuffle permutation when shuffle is on. */
@JvmInline
value class OrderPosition(val value: Int) {
    init { require(value >= 0) { "OrderPosition must not be negative" } }
}
