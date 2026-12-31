package com.venx.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The accent each album's cover suggested, so it is worked out once rather than on every frame.
 *
 * Extraction is cheap but not free - it reads pixels - and the same cover is looked at every time
 * the album is played. So the answer is kept, keyed by the album rather than by the song: one
 * cover belongs to every row on it, and keying by track would store the same colour a dozen times.
 *
 * A cover that changes is the case this does not handle, and it does not need to: the key is the
 * album's own identity (its name and its album artist), so a re-ripped cover with the same tags
 * keeps the colour it had. That is the same trade the artwork itself makes.
 */
interface AccentStore {
    suspend fun load(): Map<String, Int>
    suspend fun save(accents: Map<String, Int>)
}

/** The accents as one line per album: `accent <tab> key <tab> argb`. */
class FileAccentStore(private val file: File) : AccentStore {

    override suspend fun save(accents: Map<String, Int>) = withContext(Dispatchers.IO) {
        val text = buildString {
            for ((key, color) in accents.entries.sortedBy { it.key }) {
                append("accent\t").append(escape(key)).append('\t').append(color).append('\n')
            }
        }
        AtomicFile.write(file, text)
        Unit
    }

    override suspend fun load(): Map<String, Int> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyMap()
        val accents = LinkedHashMap<String, Int>()
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size < 3 || parts[0] != "accent") continue
            val key = unescape(parts[1]).takeIf { it.isNotBlank() } ?: continue
            val color = parts[2].toIntOrNull() ?: continue
            accents[key] = color
        }
        accents
    }

    /** The inverse of [escape], so an album whose name carries a tab comes back as it went in. */
    private fun unescape(value: String): String = buildString {
        var index = 0
        while (index < value.length) {
            val c = value[index]
            if (c == '\\' && index + 1 < value.length) {
                when (val next = value[index + 1]) {
                    't' -> append('\t')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    '\\' -> append('\\')
                    else -> { append(c); append(next) }
                }
                index += 2
            } else {
                append(c)
                index++
            }
        }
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
}

/** The accents in memory, written when a new one is worked out. */
class AccentBook(private val store: AccentStore) {

    private val accents = LinkedHashMap<String, Int>()

    suspend fun restore(): Map<String, Int> {
        accents.clear()
        accents.putAll(store.load())
        return accents.toMap()
    }

    fun get(key: String): Int? = accents[key]

    fun all(): Map<String, Int> = accents.toMap()

    /** Remembers a colour for an album. Nothing is written when it is already known. */
    suspend fun put(key: String, color: Int) {
        if (accents[key] == color) return
        accents[key] = color
        store.save(accents)
    }
}
