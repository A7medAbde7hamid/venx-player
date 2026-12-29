package com.venx.player.lyrics.fetch

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * How far a song's lyrics are out, as the person listening decided.
 *
 * A fetched file and a file on disk are both timed against some other copy of the song: a radio
 * edit against an album version, a remaster, a different intro. Nothing in the file or in the
 * audio tells the app which, and working it out would mean listening to the audio - so the app
 * does not guess. It lets the person nudge, remembers what they chose, and says what the value is.
 *
 * The offset is stored beside the lyrics but not inside them, keyed the same way, because the two
 * have different lifetimes: a refetch replaces the words and must not throw away the person's
 * adjustment.
 */
interface LyricsOffsets {

    /** The offset for a song key, in milliseconds. Zero when nobody has nudged it. */
    fun offsetFor(key: String): Long

    /** Remember an offset, clamped to the range the screen allows. */
    fun setOffset(key: String, offsetMs: Long)
}

/** The most a person can shift a song either way: five seconds. */
const val MAX_LYRICS_OFFSET_MS: Long = 5_000

/** The step one tap makes. */
const val LYRICS_OFFSET_STEP_MS: Long = 100

/** Offsets as one small text file, one line per song, written whole and moved into place. */
class FileLyricsOffsets(private val file: File) : LyricsOffsets {

    private val entries: MutableMap<String, Long> by lazy { read() }

    override fun offsetFor(key: String): Long = entries[key] ?: 0L

    override fun setOffset(key: String, offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-MAX_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        if (clamped == 0L) entries.remove(key) else entries[key] = clamped
        write()
    }

    private fun read(): MutableMap<String, Long> {
        val found = LinkedHashMap<String, Long>()
        if (!file.isFile) return found
        val text = try {
            file.readText()
        } catch (e: Exception) {
            return found
        }
        for (line in text.split("\n")) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val value = line.substring(tab + 1).trim().toLongOrNull() ?: continue
            found[line.substring(0, tab)] = value.coerceIn(-MAX_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        }
        return found
    }

    private fun write() {
        val text = buildString {
            for ((key, value) in entries) append(key).append('\t').append(value).append('\n')
        }
        val temp = File(file.path + ".tmp")
        try {
            file.parentFile?.mkdirs()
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
        } catch (e: Exception) {
            // An offset that cannot be saved is a nudge that has to be made again, not a crash.
            temp.delete()
        }
    }
}
