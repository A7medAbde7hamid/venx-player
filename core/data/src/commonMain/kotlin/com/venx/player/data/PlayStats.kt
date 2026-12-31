package com.venx.player.data

import com.venx.player.model.PlayStat
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Where the play counts and the last-played times are kept. */
interface PlayStatsStore {
    suspend fun load(): List<PlayStat>
    suspend fun save(stats: List<PlayStat>)
}

/**
 * The counts as one line per row: `play <tab> id <tab> count <tab> lastPlayedMs`.
 *
 * A file rather than the SQL store for the same two reasons the favourites have one: there is no
 * Android SQLite driver in this build, and the library has no write path to hang a `play_stat`
 * column on yet. The day the library write path lands, this interface stays and its implementation
 * changes - which is why the seam is an interface and not a file.
 *
 * A line that cannot be read is skipped rather than failing the load: a store a person can open
 * and edit by hand has to start whatever it finds, the same rule the settings file keeps.
 */
class FilePlayStatsStore(private val file: File) : PlayStatsStore {

    override suspend fun save(stats: List<PlayStat>) = withContext(Dispatchers.IO) {
        val text = buildString {
            for (stat in stats.sortedBy { it.trackId.raw }) {
                append("play\t")
                append(escape(stat.trackId.raw)).append('\t')
                append(stat.count).append('\t')
                append(stat.lastPlayedMs ?: 0L).append('\n')
            }
        }
        AtomicFile.write(file, text)
        Unit
    }

    override suspend fun load(): List<PlayStat> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        val stats = ArrayList<PlayStat>()
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size < 4 || parts[0] != "play") continue
            val raw = parts[1].takeIf { it.isNotBlank() } ?: continue
            val count = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: continue
            val last = parts[3].toLongOrNull()?.takeIf { it > 0L }
            stats += PlayStat(TrackId(raw), count, last)
        }
        stats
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

/**
 * The counts in memory, saved on every play.
 *
 * A play is written before the call returns, for the reason the favourites are: a count that
 * survives until the next save is a count lost when the phone is killed, and the one moment a
 * player is most likely to be killed is while it is playing.
 */
class PlayStatsBook(private val store: PlayStatsStore) {

    private val stats = LinkedHashMap<TrackId, PlayStat>()

    suspend fun restore(): List<PlayStat> {
        stats.clear()
        for (stat in store.load()) stats[stat.trackId] = stat
        return all()
    }

    fun all(): List<PlayStat> = stats.values.toList()

    fun stat(trackId: TrackId): PlayStat? = stats[trackId]

    /**
     * A count and a last-played time from a backup.
     *
     * Not [record]: that counts one play that just happened. This sets what the other phone knew,
     * and the restore plan has already decided it is higher than what is here - so it only ever
     * moves a count up, and a count already higher stays where it is.
     */
    suspend fun set(trackId: TrackId, count: Int, lastPlayedMs: Long) {
        val previous = stats[trackId]
        if (previous != null && previous.count >= count) return
        stats[trackId] = PlayStat(trackId, count, lastPlayedMs)
        store.save(all())
    }

    /** One more play of [trackId], at [atMs]. Returns what the row now says. */
    suspend fun record(trackId: TrackId, atMs: Long): PlayStat {
        val previous = stats[trackId]
        val next = PlayStat(trackId, (previous?.count ?: 0) + 1, atMs)
        stats[trackId] = next
        store.save(all())
        return next
    }
}
