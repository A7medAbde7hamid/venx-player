package com.venx.player.data

import java.io.File

/**
 * Words a person pasted themselves, one small file per song.
 *
 * Not in the schema, for the same reason [FilePlaylistStore] is not: the app cannot package the
 * Android SQLite driver, and the schema's `lyric` table has no write path from the library yet.
 * A file per song keeps this honest and undoable - deleting the file is the whole of "forget
 * these words", and nothing else in the app has to know it happened.
 *
 * The file holds exactly what was pasted. Whether it is timed is decided by reading it, not by
 * the name it is stored under: a pasted `[00:12]` line is a timed line.
 */
interface PastedLyricsStore {
    fun read(trackId: String): String?
    fun write(trackId: String, body: String)
    fun delete(trackId: String)
}

class FilePastedLyricsStore(private val dir: File) : PastedLyricsStore {

    override fun read(trackId: String): String? {
        val file = fileFor(trackId)
        return if (file.isFile) runCatching { file.readText() }.getOrNull() else null
    }

    override fun write(trackId: String, body: String) {
        dir.mkdirs()
        fileFor(trackId).writeText(body)
    }

    override fun delete(trackId: String) {
        fileFor(trackId).delete()
    }

    /**
     * A track id is a path, and a path is not a file name. Anything that is not a plain letter,
     * digit, dot, dash or underscore becomes an underscore, so an id can never walk out of the
     * directory or collide with the separator.
     */
    private fun fileFor(trackId: String): File =
        File(dir, trackId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".txt")
}
