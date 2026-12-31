package com.venx.player.android

import android.content.Context
import android.net.Uri
import com.venx.player.model.Backup
import com.venx.player.model.BackupFile
import com.venx.player.model.BackupPlay
import com.venx.player.model.BackupPlaylist
import com.venx.player.model.BackupRead
import com.venx.player.model.BackupTrack
import com.venx.player.model.PlaylistTrack
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reading and writing the backup file, and applying one.
 *
 * The decisions live next door: the file's shape is [BackupFile] in the core, and what a restore
 * would add is [com.venx.player.data.Restore]. This is the part that needs a phone - a file on
 * disk, a document a person picked, and the books the app already keeps.
 */
object BackupWork {

    /**
     * This phone's backup, as text, ready to be handed to wherever the person sends it.
     *
     * The library itself is not in it: the music is the person's files, backed up by whoever
     * backs up the phone. What is here is what only this app knows - which rows are favourites,
     * what the playlists are and in what order, how often each song was played, the album colours
     * and the settings.
     */
    suspend fun writeText(graph: AppGraph, nowMs: Long): String {
        val tracks: Map<TrackId, Track> = graph.rows().associateBy { it.id }
        fun rowOf(id: TrackId): BackupTrack? {
            val track = tracks[id] ?: return null
            return BackupTrack(
                path = track.relPath,
                title = track.title,
                artist = track.artist,
                durationMs = track.duration.value,
            )
        }
        val favourites = graph.favourites.all().mapNotNull { rowOf(it) }
            .sortedWith(compareBy({ it.artist ?: "" }, { it.title }))
        val playlists = graph.playlists.all().map { playlist ->
            BackupPlaylist(
                id = playlist.id,
                name = playlist.name,
                createdAtMs = playlist.createdAtMs,
                updatedAtMs = playlist.updatedAtMs,
                entries = playlist.tracks.mapNotNull { entry ->
                    rowOf(entry.id) ?: BackupTrack(
                        path = "",
                        title = entry.label.orEmpty(),
                        artist = null,
                        durationMs = 0L,
                    )
                }.filter { it.path.isNotEmpty() || it.title.isNotEmpty() },
            )
        }
        val plays = graph.playStats.all().mapNotNull { stat ->
            val row = rowOf(stat.trackId) ?: return@mapNotNull null
            BackupPlay(row, stat.count, stat.lastPlayedMs ?: 0L)
        }
        return BackupFile.write(
            Backup(
                createdAtMs = nowMs,
                settings = graph.settings.current(),
                favourites = favourites,
                playlists = playlists,
                plays = plays,
                accents = emptyMap(), // TEMP-NO-ACCENTS
            ),
        )
    }

    /** The text of a backup, as the reader sees it. Used by the picker and by the device test. */
    fun parse(text: String): BackupRead = BackupFile.parse(text)

    /** The file as a person picked it, or the reason it is not a backup. */
    suspend fun read(context: Context, uri: Uri): BackupRead = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        }.getOrNull() ?: return@withContext BackupRead.NotABackup("the file could not be opened")
        BackupFile.parse(text)
    }

    /** Where the backup is written before it is handed over, and overwritten on every export. */
    fun stagingFile(context: Context): File =
        File(context.cacheDir, "venx-backup.txt")

    /** Applies a plan. Nothing here can remove anything: every operation is additive. */
    suspend fun apply(graph: AppGraph, plan: com.venx.player.data.RestorePlan) {
        for (id in plan.favourites) graph.favourites.set(id, true)
        for (playlist in plan.playlists) {
            graph.playlists.import(
                name = playlist.name,
                entries = playlist.entries.map { PlaylistTrack(it) } +
                    playlist.unplaced.map { PlaylistTrack(TrackId("unplaced:${it}"), it) },
                createdAtMs = playlist.createdAtMs,
                updatedAtMs = playlist.updatedAtMs,
            )
        }
        for (play in plan.plays) graph.playStats.set(play.id, play.count, play.lastPlayedMs)
        // TEMP-NO-ACCENTS: the accent store arrives with the artwork slice
        plan.settings?.let { graph.settings.replace(it) }
    }

}
