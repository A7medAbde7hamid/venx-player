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
 * A row that was taken out of the queue, kept so it can be put back exactly where it was.
 *
 * [index] is the queue row it came from and [orderSlot] its place in the play order, because
 * putting a row back at the end of a queue somebody ordered by hand is not an undo - it is a
 * second mistake.
 */
data class RemovedRow(
    val index: QueueIndex,
    val track: TrackId,
    val orderSlot: Int,
)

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
     * A track is being prepared for playback. This is not the restore flag: a
     * restore in progress is reported to the caller that started it, and never
     * through this field.
     */
    val loading: Boolean,
    /**
     * The last row taken out of the queue, and where it was. Kept in the queue's own state rather
     * than in a screen: a person who removes a row and closes the queue must not lose the undo
     * because the snackbar went with the screen.
     */
    val lastRemoved: RemovedRow? = null,
    /**
     * The rate the queue plays at. It lives in the state rather than beside it because a
     * person who sets 1.5x and opens the player again must see 1.5x: a value the machine
     * holds privately is a value every screen has to guess at.
     */
    val speed: PlaybackRate = PlaybackRate(1f),
) {
    val current: TrackId? get() = queue.getOrNull(index.value)

    /**
     * Whether a next row exists. The emptiness guard is load-bearing: on an empty
     * queue `lastIndex` is -1 and `index` is 0, so the index comparison is false
     * and `repeat == ALL` would otherwise answer for a queue with no rows at all.
     */
    val hasNext: Boolean get() = queue.isNotEmpty() && (index.value < queue.lastIndex || repeat == RepeatMode.ALL)
}
