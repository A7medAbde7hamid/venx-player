package com.venx.player.data

import com.venx.player.model.LibrarySnapshotEntry
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Where the last scan's rows are kept, so the next one can say what has gone. */
interface LibrarySnapshotStore {
    suspend fun load(): List<LibrarySnapshotEntry>
    suspend fun save(entries: List<LibrarySnapshotEntry>)
}

/**
 * The snapshot as lines in one small file, through the same atomic write the other stores use.
 *
 * One line per row: the id, the title and the artist, tab separated. Tabs and newlines are
 * stripped from the names rather than escaped, because a title with a tab in it would otherwise
 * become two columns and a title with a newline a second row - and the cost of stripping is a
 * missing-file row whose name is slightly shorter than the file's own, which is the smaller of the
 * two problems.
 */
class FileLibrarySnapshotStore(private val file: File) : LibrarySnapshotStore {

    override suspend fun save(entries: List<LibrarySnapshotEntry>) = withContext(Dispatchers.IO) {
        AtomicFile.write(
            file,
            buildString {
                for (entry in entries) {
                    append(entry.id.raw.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    append(entry.title.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    append((entry.artist ?: "").replace('\t', ' ').replace('\n', ' ')).append('\n')
                }
            },
        )
        Unit
    }

    override suspend fun load(): List<LibrarySnapshotEntry> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        file.readLines().mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = parts.getOrNull(1) ?: ""
            val artist = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
            LibrarySnapshotEntry(TrackId(id), title, artist)
        }
    }
}
