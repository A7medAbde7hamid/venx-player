package com.venx.player.model

enum class RepeatMode { OFF, ALL, ONE }

/**
 * The order the queue plays in: the queue itself, or a permutation of it.
 *
 * `rows` is a list of queue rows, so a shuffle order can place the same track
 * twice and still be a legal permutation of the rows.
 */
data class PlaybackOrder(val rows: List<QueueIndex>) {
    init {
        require(rows.toSet().size == rows.size) { "a playback order cannot repeat a row" }
    }

    fun positionOf(row: QueueIndex): OrderPosition? =
        rows.indexOf(row).takeIf { it >= 0 }?.let(::OrderPosition)

    fun rowAt(position: OrderPosition): QueueIndex? = rows.getOrNull(position.value)
}

/**
 * What is true about the queue now. Not a machine: it does not decide what
 * happens next, and the queue algorithm is P1-C5's job in core:playback.
 */
data class QueueState(
    val queue: List<TrackId>,
    val index: QueueIndex,
    val order: PlaybackOrder,
    val orderPosition: OrderPosition,
    val shuffle: Boolean,
    val repeat: RepeatMode,
    val playing: Boolean,
    /**
     * The engine is preparing a track for playback. It is not the restore flag:
     * a restore answers through the queue's return value, as a refusal, and
     * never through this field.
     */
    val loading: Boolean,
) {
    val current: TrackId? get() = queue.getOrNull(index.value)

    val hasNext: Boolean get() = index.value < queue.lastIndex || repeat == RepeatMode.ALL
}
