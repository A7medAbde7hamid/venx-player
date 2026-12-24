package com.venx.player.android

import android.content.Context
import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.TrackId
import com.venx.player.playback.QueueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The session on disk, for the slice (R1). One small text file in the app's own storage.
 *
 * This is deliberately not the SQLDelight store: QueueSessionStore in core:data is the
 * real one, tested against the real schema, and wiring the Android SQLite driver into the
 * app pushes dexing past what this machine can package. The interface is the same, so
 * swapping this for DataQueueStore is one line in AppGraph - and until that swap happens
 * this file is the only persistence the app has.
 *
 * Format, one fact per line, because a format that needs a parser library is a dependency
 * this slice does not need:
 *   index, position, repeat, shuffle, then one row per queue entry: row <tab> position <tab> trackId
 */
class FileQueueStore(context: Context) : QueueStore {

    private val file = File(context.filesDir, "session.txt")

    override suspend fun save(session: PlaybackSession) = withContext(Dispatchers.IO) {
        val state = session.state
        val text = buildString {
            appendLine("index\t${state.index.value}")
            appendLine("position\t${session.position.value}")
            appendLine("repeat\t${state.repeat.name.lowercase()}")
            appendLine("shuffle\t${if (state.shuffle) 1 else 0}")
            state.queue.forEachIndexed { row, id ->
                appendLine("row\t$row\t${id.raw}")
            }
        }
        file.writeText(text)
    }

    override suspend fun load(): PlaybackSession? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        val lines = file.readLines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return@withContext null
        var index = 0
        var position = 0L
        var repeat = RepeatMode.OFF
        var shuffle = false
        val rows = ArrayList<TrackId>()
        for (line in lines) {
            val parts = line.split('\t')
            when (parts[0]) {
                "index" -> index = parts.getOrNull(1)?.toIntOrNull() ?: 0
                "position" -> position = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                "repeat" -> repeat = when (parts.getOrNull(1)) {
                    "all" -> RepeatMode.ALL
                    "one" -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                }
                "shuffle" -> shuffle = parts.getOrNull(1) == "1"
                "row" -> parts.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { rows += TrackId(it) }
            }
        }
        val cursor = index.coerceIn(0, maxOf(0, rows.size - 1))
        val order = PlaybackOrder(rows.indices.map { QueueIndex(it) })
        PlaybackSession(
            state = QueueState(
                queue = rows,
                index = QueueIndex(cursor),
                order = order,
                orderPosition = order.positionOf(QueueIndex(cursor)) ?: OrderPosition(0),
                shuffle = shuffle,
                repeat = repeat,
                playing = false,
                loading = false,
            ),
            position = PositionMs(position.coerceAtLeast(0L)),
        )
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        Unit
    }
}
