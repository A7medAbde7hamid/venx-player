package com.venx.player.data

import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The saved session as one small text file (R1), beside the SQL store rather than instead
 * of it.
 *
 * It exists because the app could not package the Android SQLite driver on the machine
 * that builds it, and a build that ships is worth more than a store that cannot be
 * installed. Both are held to the same contract by SessionStoreContractTest, which runs
 * the same assertions against this and against QueueSessionStore on the real schema - a
 * break in either fails CI, which is the standard this file has to meet.
 *
 * Format, one fact per line, because a format that needs a parser library is a dependency
 * this does not need:
 *   index <tab> n
 *   position <tab> ms
 *   repeat <tab> off|all|one
 *   shuffle <tab> 0|1
 *   row <tab> queuePosition <tab> trackId
 */
class FileSessionStore(private val file: File) {

    suspend fun save(session: PlaybackSession) = withContext(Dispatchers.IO) {
        val state = session.state
        val text = buildString {
            appendLine("index\t${state.index.value}")
            appendLine("position\t${session.position.value}")
            appendLine("repeat\t${state.repeat.name.lowercase()}")
            appendLine("shuffle\t${if (state.shuffle) 1 else 0}")
            state.queue.forEachIndexed { row, id -> appendLine("row\t$row\t${id.raw}") }
        }
        // Written beside the session and moved into place. A process that dies inside a save
        // - and the persister saves on every queue change and every few seconds while playing -
        // then leaves the previous session whole rather than half of this one. The move is
        // atomic within a directory, which is the only guarantee this needs.
        val temp = File(file.path + ".tmp")
        temp.writeText(text)
        try {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        Unit
    }

    /** Null when no session was ever saved. An empty queue is a session, not null. */
    suspend fun load(): PlaybackSession? = withContext(Dispatchers.IO) {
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
        // A row that is gone takes its line with it, so a saved index can point past the
        // end. A restore brings back a queue, not a crash - the same rule the SQL store
        // applies with its clamp.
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

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        File(file.path + ".tmp").delete()
        Unit
    }
}
