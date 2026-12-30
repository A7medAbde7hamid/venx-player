package com.venx.player.data

import com.venx.player.model.Playlist
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Playlists as one small text file, beside the SQL store rather than instead of it.
 *
 * It exists for the same reason [FileSessionStore] does: the app cannot package the Android
 * SQLite driver, and the schema's `playlist_track` rows reference `track(id)`, which needs a
 * write path for the library that does not exist yet. When that write path lands, playlists
 * move into the schema behind [PlaylistStore] and nothing above this line changes.
 *
 * Format, one fact per line, tab separated, with the two free-text fields escaped:
 *   playlist <tab> id <tab> createdAt <tab> updatedAt <tab> name
 *   track <tab> playlistId <tab> trackId
 *
 * A `track` line belongs to the last `playlist` line above it, so the file reads in order and
 * a playlist's tracks are contiguous. Escaping covers backslash, tab, carriage return and
 * newline - the four characters that would otherwise end a field or a line - because a
 * playlist name is typed by a person and may contain all of them.
 */
class FilePlaylistStore(private val file: File) : PlaylistStore {

    override suspend fun save(playlists: List<Playlist>) = withContext(Dispatchers.IO) {
        val text = buildString {
            for (playlist in playlists) {
                append("playlist\t")
                append(escape(playlist.id)).append('\t')
                append(playlist.createdAtMs).append('\t')
                append(playlist.updatedAtMs).append('\t')
                append(escape(playlist.name)).append('\n')
                for (track in playlist.trackIds) {
                    append("track\t")
                    append(escape(playlist.id)).append('\t')
                    append(escape(track.raw)).append('\n')
                }
            }
        }
        // Written beside the file and moved into place, so a process that dies inside a save
        // leaves the previous playlists whole rather than half of these.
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

    /** Empty when nothing was ever saved. No playlists is a state, not an error. */
    override suspend fun load(): List<Playlist> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        val result = ArrayList<Playlist>()
        var current: Playlist? = null
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            when (parts[0]) {
                "playlist" -> {
                    current?.let { result += it }
                    val id = parts.getOrNull(1)?.let(::unescape) ?: continue
                    val name = parts.getOrNull(4)?.let(::unescape) ?: ""
                    current = Playlist(
                        id = id,
                        name = name,
                        trackIds = emptyList(),
                        createdAtMs = parts.getOrNull(2)?.toLongOrNull() ?: 0L,
                        updatedAtMs = parts.getOrNull(3)?.toLongOrNull() ?: 0L,
                    )
                }
                // A track line whose playlist line is missing or unreadable is dropped: one
                // damaged line costs one entry, not the file.
                "track" -> current = current?.let { playlist ->
                    val track = parts.getOrNull(2)?.let(::unescape)
                    if (track.isNullOrBlank()) playlist
                    else playlist.copy(trackIds = playlist.trackIds + TrackId(track))
                }
            }
        }
        current?.let { result += it }
        result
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
