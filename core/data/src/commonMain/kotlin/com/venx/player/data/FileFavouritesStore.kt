package com.venx.player.data

import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The favourites as one line per id, beside the SQL store rather than instead of it.
 *
 * The same two reasons the playlists file has: no Android SQLite driver in this build, and no
 * library write path to hang a `fav` column on. The format is the simplest one that can hold an
 * id: `fav <tab> trackId`, written whole through [AtomicFile] so a kill inside a save leaves the
 * previous set rather than half of this one.
 *
 * An id is written escaped even though a media id has no tabs or newlines in it today: the file
 * is a store, and a store that assumes its keys stay well behaved is a store that breaks the day
 * one does not.
 */
class FileFavouritesStore(private val file: File) : FavouritesStore {

    override suspend fun save(favourites: Set<TrackId>) = withContext(Dispatchers.IO) {
        val text = buildString {
            for (id in favourites.sortedBy { it.raw }) {
                append("fav\t").append(escape(id.raw)).append('\n')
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
            if (parts[0] != "fav") continue
            val raw = parts.getOrNull(1)?.let(::unescape)?.takeIf { it.isNotBlank() } ?: continue
            ids += TrackId(raw)
        }
        ids
    }

    private fun escape(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun unescape(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> { append('\\'); i += 2 }
                    't' -> { append('\t'); i += 2 }
                    'n' -> { append('\n'); i += 2 }
                    'r' -> { append('\r'); i += 2 }
                    else -> { append(c); i += 1 }
                }
            } else {
                append(c)
                i += 1
            }
        }
    }
}
