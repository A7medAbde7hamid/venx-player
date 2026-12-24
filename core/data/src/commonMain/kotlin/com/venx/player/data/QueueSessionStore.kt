package com.venx.player.data

import com.venx.player.data.db.VenxDatabase
import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.TrackId

/**
 * The saved session on disk (P1_QUEUE_STATE_MACHINE R1, FINAL_ARCHITECTURE 5.2).
 *
 * It reads and writes [PlaybackSession], which is a core:model type, so this class needs
 * nothing from core:playback. The `QueueStore` interface that core:playback declares is
 * satisfied one module up by `DataQueueStore`, because the allowed-edge table
 * (tools/gates, FINAL_ARCHITECTURE 3) gives core:data exactly one edge, to core:model,
 * and a core:data -> core:playback edge is refused by checkModules.
 *
 * What is saved is R1's list and nothing else: the queue, the current row, the position
 * within it, the play order, and the repeat and shuffle modes. `playing` is not saved:
 * a restore is always paused (R1), so a stored "playing" could only ever be wrong.
 *
 * [now] supplies updated_at. It is a parameter rather than a platform clock call so the
 * module stays platform-free and a test can pin the value.
 */
class QueueSessionStore(
    private val db: VenxDatabase,
    private val now: () -> Long,
) {

    private val q get() = db.queueSessionQueries

    suspend fun save(session: PlaybackSession) {
        val state = session.state
        db.transaction {
            q.deleteQueueRows()
            q.deleteQueueHead()
            q.insertQueueHead(
                cursor = state.index.value.toLong(),
                repeat_mode = state.repeat.name.lowercase(),
                shuffle = if (state.shuffle) 1L else 0L,
                position_ms = session.position.value,
                updated_at = now(),
            )
            state.queue.forEachIndexed { row, id ->
                q.insertQueueRow(
                    id = ROW_ID_PREFIX + row,
                    track_id = id.raw,
                    position = row.toLong(),
                    // Null while shuffle is off: an identity order is derivable from
                    // position, and writing one would leave two sources for the same
                    // order to disagree about after a future shuffle toggle.
                    shuffle_position = if (state.shuffle) {
                        state.order.positionOf(QueueIndex(row))?.value?.toLong()
                    } else {
                        null
                    },
                )
            }
        }
    }

    /** Null when no session was ever saved. An empty queue is a session, not null. */
    suspend fun load(): PlaybackSession? {
        val head = q.selectQueueHead().executeAsOneOrNull() ?: return null
        val rows = q.selectQueueRows().executeAsList()
        val ids = rows.map { TrackId(it.track_id) }
        val shuffle = head.shuffle == 1L
        val order = if (shuffle) {
            // Ties and nulls fall back to queue position, so a half-written shuffle
            // order still restores as a permutation of the rows rather than a shorter one.
            PlaybackOrder(
                rows.withIndex()
                    .sortedWith(compareBy({ it.value.shuffle_position ?: Long.MAX_VALUE }, { it.value.position }))
                    .map { QueueIndex(it.index) },
            )
        } else {
            PlaybackOrder(ids.indices.map { QueueIndex(it) })
        }
        // A row deleted from the library takes its queue item with it, so a saved cursor
        // can point past the end. R1 restores a queue, not a crash.
        val cursor = head.cursor.toInt().coerceIn(0, maxOf(0, ids.size - 1))
        val index = QueueIndex(cursor)
        return PlaybackSession(
            state = QueueState(
                queue = ids,
                index = index,
                order = order,
                orderPosition = order.positionOf(index) ?: OrderPosition(0),
                shuffle = shuffle,
                repeat = repeatOf(head.repeat_mode),
                playing = false,
                loading = false,
            ),
            position = PositionMs(maxOf(0L, head.position_ms)),
        )
    }

    suspend fun clear() {
        db.transaction {
            q.deleteQueueRows()
            q.deleteQueueHead()
        }
    }

    private fun repeatOf(stored: String): RepeatMode = when (stored) {
        "all" -> RepeatMode.ALL
        "one" -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }

    private companion object {
        const val ROW_ID_PREFIX = "queue-1-row-"
    }
}
