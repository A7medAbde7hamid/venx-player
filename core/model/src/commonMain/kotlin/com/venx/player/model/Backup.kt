package com.venx.player.model

/**
 * The things a person would be upset to lose, as one file they can keep somewhere else.
 *
 * What a backup has to survive is not a crash but a new phone. That is the rule every choice here
 * follows: a row cannot be written down as a database id, because the id the phone gave a file is
 * the phone's own and means nothing on the next one. So a row is written down as what a person
 * would recognise it by - where the file lives, its title, its artist, its length - and restoring
 * finds it again by those.
 *
 * The format is lines, tab separated, escaped, with a version on the first line, for the same
 * reason every other store in this app is: it can be read with an editor when something goes wrong,
 * and it does not need a library to parse. It is not a database dump: the library itself is the
 * phone's files, which are already backed up by whoever backs up the phone.
 */
data class Backup(
    val createdAtMs: Long,
    val settings: AppSettings?,
    val favourites: List<BackupTrack>,
    val playlists: List<BackupPlaylist>,
    val plays: List<BackupPlay>,
    val accents: Map<String, Int>,
) {

    companion object {
        /** Bumped only when an older reader would get a newer file wrong. */
        const val VERSION = 1

        const val MAGIC = "venx-backup"

        /** Everything a backup carries, in the order it is written. */
        val SECTIONS = listOf("created", "settings", "fav", "playlist", "entry", "play", "accent")
    }
}

/**
 * A row as a backup remembers it.
 *
 * [path] is the whole of what the app calls the file: the relative path the library scan read.
 * It is not an identity - a person who moves their music breaks it - which is why the rest is
 * here: a restore that cannot find the path looks for the same title, artist and length, and if it
 * finds neither it says so rather than dropping the row silently.
 */
data class BackupTrack(
    val path: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
)

/** A playlist and its entries, in order. */
data class BackupPlaylist(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val entries: List<BackupTrack>,
)

/** A play count, for the row a person played most. */
data class BackupPlay(
    val track: BackupTrack,
    val count: Int,
    val lastPlayedMs: Long,
)

/**
 * The file itself: writing one, and reading one back.
 *
 * Reading is deliberately unforgiving about the first line and forgiving about everything after it.
 * A file that does not start with the magic and a version this build knows is not a backup, and
 * saying so is the only honest answer - but a single damaged line inside a real backup should cost
 * that line, not the whole file.
 */
object BackupFile {

    fun write(backup: Backup): String = buildString {
        append(Backup.MAGIC).append('\t').append(Backup.VERSION).append('\n')
        append("created\t").append(backup.createdAtMs).append('\n')
        backup.settings?.let { settings ->
            for (line in SettingsLines.write(settings).trim().lines()) {
                if (line.isNotBlank()) append("settings\t").append(escape(line)).append('\n')
            }
        }
        for (track in backup.favourites) {
            append("fav\t").append(trackColumns(track)).append('\n')
        }
        for (playlist in backup.playlists) {
            append("playlist\t")
                .append(escape(playlist.id)).append('\t')
                .append(playlist.createdAtMs).append('\t')
                .append(playlist.updatedAtMs).append('\t')
                .append(escape(playlist.name)).append('\n')
            for (entry in playlist.entries) {
                append("entry\t").append(escape(playlist.id)).append('\t')
                    .append(trackColumns(entry)).append('\n')
            }
        }
        for (play in backup.plays) {
            append("play\t").append(trackColumns(play.track)).append('\t')
                .append(play.count).append('\t')
                .append(play.lastPlayedMs).append('\n')
        }
        for ((album, color) in backup.accents.entries.sortedBy { it.key }) {
            append("accent\t").append(escape(album)).append('\t').append(color).append('\n')
        }
    }

    /**
     * The backup in [text], or the reason it is not one.
     *
     * The version is checked before anything is read: a file from a future build may carry a
     * section this one would ignore while claiming a successful restore, and a restore that
     * quietly drops half of what it was given is worse than one that refuses.
     */
    fun parse(text: String): BackupRead {
        val lines = text.lineSequence().toList()
        val header = lines.firstOrNull()?.split('\t') ?: return BackupRead.NotABackup("the file is empty")
        if (header.getOrNull(0) != Backup.MAGIC) {
            return BackupRead.NotABackup("it does not start with ${Backup.MAGIC}")
        }
        val version = header.getOrNull(1)?.trim()?.toIntOrNull()
            ?: return BackupRead.NotABackup("the first line has no version")
        if (version > Backup.VERSION) {
            return BackupRead.NotABackup("it was written by a newer version of the app ($version)")
        }
        var createdAtMs = 0L
        var settings: AppSettings? = null
        val settingsLines = mutableListOf<String>()
        val favourites = mutableListOf<BackupTrack>()
        val playlistRows = LinkedHashMap<String, Triple<String, Long, Long>>()
        val entries = LinkedHashMap<String, MutableList<BackupTrack>>()
        val plays = mutableListOf<BackupPlay>()
        val accents = LinkedHashMap<String, Int>()

        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            when (parts[0]) {
                "created" -> createdAtMs = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                "settings" -> parts.getOrNull(1)?.let { settingsLines += unescape(it) }
                "fav" -> trackFrom(parts, 1)?.let { favourites += it }
                "playlist" -> {
                    val id = unescape(parts.getOrNull(1) ?: continue)
                    val created = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                    val updated = parts.getOrNull(3)?.toLongOrNull() ?: 0L
                    val name = unescape(parts.getOrNull(4) ?: "")
                    playlistRows[id] = Triple(name, created, updated)
                }
                "entry" -> {
                    val id = unescape(parts.getOrNull(1) ?: continue)
                    trackFrom(parts, 2)?.let { entries.getOrPut(id) { mutableListOf() } += it }
                }
                "play" -> {
                    val track = trackFrom(parts, 1) ?: continue
                    val count = parts.getOrNull(5)?.toIntOrNull() ?: continue
                    val lastPlayed = parts.getOrNull(6)?.toLongOrNull() ?: 0L
                    plays += BackupPlay(track, count, lastPlayed)
                }
                "accent" -> {
                    val album = unescape(parts.getOrNull(1) ?: continue)
                    val color = parts.getOrNull(2)?.toIntOrNull() ?: continue
                    accents[album] = color
                }
            }
        }
        if (settingsLines.isNotEmpty()) settings = SettingsLines.parse(settingsLines.joinToString("\n"))
        val playlists = playlistRows.map { (id, row) ->
            BackupPlaylist(
                id = id,
                name = row.first,
                createdAtMs = row.second,
                updatedAtMs = row.third,
                entries = entries[id].orEmpty(),
            )
        }
        return BackupRead.Read(
            Backup(
                createdAtMs = createdAtMs,
                settings = settings,
                favourites = favourites,
                playlists = playlists,
                plays = plays,
                accents = accents,
            ),
        )
    }

    /** A row as three columns: path, title, artist, duration. */
    private fun trackColumns(track: BackupTrack): String =
        escape(track.path) + "\t" + escape(track.title) + "\t" +
            escape(track.artist.orEmpty()) + "\t" + track.durationMs

    /**
     * A row from its four columns, or null when the line is not one.
     *
     * All four columns have to be there: a truncated line is a damaged line, and the artist column
     * may be empty but it has to exist, because a row this app wrote always has one.
     *
     * A row with no path and a title is not damage, though: it is an entry a playlist still shows
     * although the file is gone, which is written down by its label so the gap survives the
     * round trip instead of being tidied away.
     */
    private fun trackFrom(parts: List<String>, start: Int): BackupTrack? {
        if (parts.size < start + 4) return null
        val path = unescape(parts.getOrNull(start) ?: return null)
        val title = unescape(parts.getOrNull(start + 1) ?: "")
        if (path.isBlank() && title.isBlank()) return null
        val artist = unescape(parts.getOrNull(start + 2) ?: "").takeIf { it.isNotEmpty() }
        val duration = parts.getOrNull(start + 3)?.toLongOrNull() ?: 0L
        return BackupTrack(path = path, title = title, artist = artist, durationMs = duration)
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
}

/** What came back from reading a file: the backup, or why it is not one. */
sealed interface BackupRead {
    data class Read(val backup: Backup) : BackupRead
    data class NotABackup(val reason: String) : BackupRead
}
