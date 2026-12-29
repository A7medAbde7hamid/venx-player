package com.venx.player.lyrics.fetch

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * What the app already knows about one song, so it does not ask twice.
 *
 * There is a third case beside "we have the words" and "there are none", and it is the one that
 * keeps a phone off the network: [Unreachable] records that the request itself failed. Without it
 * a library of five hundred songs on a train would retry five hundred times every time the app
 * started, which is the loop the policy promises does not happen.
 */
sealed interface CachedLyrics {

    /** Lyrics the source gave us, kept as its own text so a re-read costs no request. */
    data class Text(val text: String, val sourceId: String, val atEpochMs: Long) : CachedLyrics

    /** The source answered and had nothing. Asked again only after a long while. */
    data class Absent(val atEpochMs: Long) : CachedLyrics

    /** The request failed. Asked again soon, but not now and not in a loop. */
    data class Unreachable(val atEpochMs: Long) : CachedLyrics
}

/** Where [CachedLyrics] live. One entry per song key. */
interface LyricsCache {

    fun read(key: String): CachedLyrics?

    fun write(key: String, entry: CachedLyrics)

    /** Forget one song, for when a person asks for its lyrics again by hand. */
    fun forget(key: String)
}

/**
 * The cache as one small file per song, in a directory the app owns.
 *
 * A file per entry rather than one document: a half-written entry can then only ever damage its
 * own song, and the write is a temp file moved into place, so even that cannot happen. The format
 * is a header line and then the text exactly as the source gave it, because a format that needs a
 * parser is a dependency this does not need.
 */
class FileLyricsCache(private val dir: File) : LyricsCache {

    override fun read(key: String): CachedLyrics? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val raw = try {
            file.readText()
        } catch (e: Exception) {
            return null
        }
        return parse(raw)
    }

    override fun write(key: String, entry: CachedLyrics) {
        dir.mkdirs()
        val file = fileFor(key)
        val text = when (entry) {
            is CachedLyrics.Text -> "venx-lyrics 1\ttext\t${entry.atEpochMs}\t${sanitise(entry.sourceId)}\n${entry.text}"
            is CachedLyrics.Absent -> "venx-lyrics 1\tabsent\t${entry.atEpochMs}\n"
            is CachedLyrics.Unreachable -> "venx-lyrics 1\tunreachable\t${entry.atEpochMs}\n"
        }
        val temp = File(file.path + ".tmp")
        try {
            temp.writeText(text)
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            temp.writeText(text)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            // A cache that cannot be written is a slower app, not a broken one: the next start
            // asks again. Nothing here is worth an exception reaching a person.
            temp.delete()
        }
    }

    override fun forget(key: String) {
        fileFor(key).delete()
    }

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { byte -> "%02x".format(byte) }
        return File(dir, "$name.lrc")
    }

    private fun sanitise(value: String): String = value.replace('\t', ' ').replace('\n', ' ')

    private fun parse(raw: String): CachedLyrics? {
        val newline = raw.indexOf('\n')
        val header = if (newline < 0) raw else raw.substring(0, newline)
        val body = if (newline < 0) "" else raw.substring(newline + 1)
        val parts = header.split('\t')
        if (parts.size < 3 || parts[0] != "venx-lyrics 1") return null
        val at = parts[2].toLongOrNull() ?: return null
        return when (parts[1]) {
            "text" -> {
                if (parts.size < 4) null else CachedLyrics.Text(body, parts[3], at)
            }
            "absent" -> CachedLyrics.Absent(at)
            "unreachable" -> CachedLyrics.Unreachable(at)
            else -> null
        }
    }
}

/** The cache held in memory, for tests and for a run that has no directory to write to. */
class MemoryLyricsCache : LyricsCache {

    private val entries = LinkedHashMap<String, CachedLyrics>()

    override fun read(key: String): CachedLyrics? = entries[key]

    override fun write(key: String, entry: CachedLyrics) {
        entries[key] = entry
    }

    override fun forget(key: String) {
        entries.remove(key)
    }
}
