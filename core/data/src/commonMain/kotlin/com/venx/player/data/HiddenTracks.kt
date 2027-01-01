package com.venx.player.data

import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Rows taken out of the library without the file being touched.
 *
 * This is the app's answer to "get this out of my list": the audio stays exactly where it is, on
 * the phone, and the library stops showing the row. That distinction is the whole point - the
 * standing rule is that a file is never deleted - so this store holds ids and nothing else, and
 * the only way to undo a removal is to put the id back, which the library offers straight away.
 *
 * Kept as a set of ids in a small file for the same reason favourites are: there is no library
 * write path to hang a column on yet, and the seam stays when there is.
 */
interface HiddenTracksStore {
    suspend fun load(): Set<TrackId>
    suspend fun save(hidden: Set<TrackId>)
}

/**
 * The hidden rows, with the one rule that matters: a change is on disk before the call returns,
 * so a row that has left the list stays gone after a kill rather than coming back on the next
 * scan.
 */
class HiddenTracksBook(private val store: HiddenTracksStore) {

    private var hidden: Set<TrackId> = emptySet()

    suspend fun restore(): Set<TrackId> {
        hidden = store.load()
        return hidden
    }

    fun all(): Set<TrackId> = hidden

    fun isHidden(id: TrackId): Boolean = id in hidden

    /** Takes a row out of the library. False when it was not there to begin with. */
    suspend fun hide(id: TrackId): Boolean {
        if (id in hidden) return false
        commit(hidden + id)
        return true
    }

    /** Puts a row back. False when it was not hidden, which is what an undo of an undo gets. */
    suspend fun unhide(id: TrackId): Boolean {
        if (id !in hidden) return false
        commit(hidden - id)
        return true
    }

    private suspend fun commit(next: Set<TrackId>) {
        hidden = next
        store.save(next)
    }
}

/** The hidden rows as one line per id, written whole through [AtomicFile]. */
class FileHiddenTracksStore(private val file: File) : HiddenTracksStore {

    override suspend fun save(hidden: Set<TrackId>) = withContext(Dispatchers.IO) {
        val text = buildString {
            for (id in hidden.sortedBy { it.raw }) {
                append("hidden\t").append(escapeField(id.raw)).append('\n')
            }
        }
        AtomicFile.write(file, text)
        Unit
    }

    override suspend fun load(): Set<TrackId> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptySet()
        val ids = LinkedHashSet<TrackId>()
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts[0] != "hidden") continue
            val raw = parts.getOrNull(1)?.let(::unescapeField)?.takeIf { it.isNotBlank() } ?: continue
            ids += TrackId(raw)
        }
        ids
    }

    private fun escapeField(text: String): String =
        text.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun unescapeField(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    '\\' -> out.append('\\')
                    else -> out.append(text[i + 1])
                }
                i += 2
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString()
    }
}
