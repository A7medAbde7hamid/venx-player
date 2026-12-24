package com.venx.player.android

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The library the list shows: what Android's own media database says is audio on this
 * device (P1-C7's scan step).
 *
 * Nothing is copied and nothing is written: the track's [Track.relPath] is the content
 * URI MediaStore already holds, which is what the engine opens. A device with no audio,
 * or a scan without the permission, is an empty list - not an error.
 */
object MediaStoreLibrary {

    suspend fun scan(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
        )
        val out = ArrayList<Track>()
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val trackNo = cursor.getInt(trackCol).takeIf { it > 0 }
                    out += Track(
                        id = TrackId("media:$id"),
                        title = cursor.getString(titleCol) ?: "Untitled",
                        artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" },
                        album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() },
                        albumArtist = null,
                        folder = cursor.getString(pathCol),
                        relPath = uri.toString(),
                        duration = DurationMs(cursor.getLong(durationCol).coerceAtLeast(0L)),
                        trackNo = trackNo?.let { if (it >= 1000) it / 1000 else it },
                        discNo = trackNo?.takeIf { it >= 1000 }?.let { it / 1000 },
                        addedAtMs = 0L,
                        playCount = 0,
                        playedAtMs = null,
                        favourite = false,
                    )
                }
            }
        } catch (e: SecurityException) {
            // No permission, no library. The screen asks for the grant; this is not a crash.
            return@withContext emptyList()
        }
        out
    }
}
