package com.venx.player.android

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.venx.player.import.AudioRow
import com.venx.player.import.toTrack
import com.venx.player.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The library the list shows: what Android's own media database says is audio on this
 * device (P1-C7's scan step).
 *
 * This file is the platform half only - the query and the columns. What a row becomes is
 * `core:import`'s rule ([toTrack]), so the decisions that can be wrong silently (a missing
 * title, `"<unknown>"`, a multi-disc track number) are tested on the JVM instead of only on
 * a phone.
 *
 * Nothing is copied and nothing is written: the track's `relPath` is the content URI
 * MediaStore already holds, which is what the engine opens. A device with no audio, or a scan
 * without the permission, is an empty list - not an error.
 */
object MediaStoreLibrary {

    suspend fun scan(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.COMPOSER,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val rows = ArrayList<AudioRow>()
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
                val composerCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.COMPOSER)
                val genreCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.GENRE)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    rows += AudioRow(
                        mediaId = id,
                        contentUri = ContentUris
                            .withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                            .toString(),
                        title = cursor.getString(titleCol),
                        artist = cursor.getString(artistCol),
                        album = cursor.getString(albumCol),
                        composer = cursor.getString(composerCol),
                        genre = cursor.getString(genreCol),
                        durationMs = cursor.getLong(durationCol),
                        folder = cursor.getString(pathCol),
                        trackNumber = cursor.getInt(trackCol),
                        addedAtSeconds = cursor.getLong(addedCol),
                        displayName = cursor.getString(nameCol),
                    )
                }
            }
        } catch (e: SecurityException) {
            // No permission, no library. The screen asks for the grant; this is not a crash.
            return@withContext emptyList()
        }
        rows.map { it.toTrack() }
    }
}
