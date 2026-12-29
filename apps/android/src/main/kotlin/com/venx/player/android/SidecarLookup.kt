package com.venx.player.android

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.venx.player.lyrics.JvmSidecarDirectory
import com.venx.player.lyrics.JvmSidecarText
import com.venx.player.lyrics.SidecarDirectory
import com.venx.player.model.Track
import java.io.File

/**
 * Where a track's sidecar lyric file is looked for on this device.
 *
 * The lyrics unit reads the folder it is given and nothing else, so the platform's job is to
 * produce one. Two routes, in this order, because the first is cheaper and the second is the one
 * that survives Android's storage rules:
 *
 * 1. **The folder as a folder.** A direct [File] listing works where the app can read the
 *    directory: files it created, and any folder a person has granted it. Nothing else is
 *    involved, and a sibling `.lrc` is an ordinary file.
 * 2. **The media database.** A `.lrc` beside a song is not a media item, so a scan will never list
 *    it - but on API 29 and later the media database indexes every file, media or not, with the
 *    folder and name columns this needs. Asking it is how a lyrics file written by another app
 *    is found on a modern phone, where a direct listing of shared storage is refused.
 *
 * Neither route invents anything: when both come up empty the reader is handed an empty folder and
 * returns its ordinary "no lyrics" result, which is what the screen shows.
 */
object SidecarLookup {

    /** The directory to hand the lyrics reader, or null when the track does not say where it is. */
    fun directory(context: Context, track: Track): SidecarDirectory? {
        val folder = track.folder?.takeIf { it.isNotBlank() } ?: return null

        // 0. The folder a person granted, when they have granted one. This is the only route that
        //    reaches a lyric file sitting beside music in Music/, which is where such files
        //    actually are - Android 11 will not let an app list that folder or insert into it.
        (LyricsFolder.state(context) as? LyricsFolder.Grant.Granted)?.let { grant ->
            val saf = SafSidecarDirectory(context, grant.uri, folder)
            if (saf.entries().isNotEmpty()) return saf
        }

        val asFile = File(Environment.getExternalStorageDirectory(), folder)
        if (asFile.isDirectory && asFile.list()?.isNotEmpty() == true) {
            return JvmSidecarDirectory(asFile.toPath())
        }
        return MediaStoreSidecars(context, folder)
    }
}

/**
 * A [SidecarDirectory] over the media database: the folder's `.lrc` and `.txt` entries, read
 * through the content resolver.
 *
 * The names are queried once and kept, because the reader asks for the listing and then asks for
 * one entry by name - a second query would be a second answer to the same question.
 */
class MediaStoreSidecars(
    private val context: Context,
    private val folder: String,
) : SidecarDirectory {

    private val byName: Map<String, Uri> by lazy { query() }

    override fun entries(): List<String> = byName.keys.toList()

    override fun readText(entryName: String): String? {
        val uri = byName[entryName] ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                // The same decoding the JVM reader uses: a byte-order mark, then UTF-8, then
                // Windows-1256, which is what Arabic-tagged .lrc files are usually written in.
                JvmSidecarText.decode(stream.readBytes())
            }
        } catch (e: Exception) {
            // A file that vanished, or one this app may not read. Both are "no lyrics".
            null
        }
    }

    private fun query(): Map<String, Uri> {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
        )
        // The folder column is RELATIVE_PATH on 29+, and the absolute DATA path before that.
        val selection: String
        val args: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "(${MediaStore.Files.FileColumns.RELATIVE_PATH} = ?)" +
                " AND (${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?" +
                " OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?)"
            args = arrayOf(folder, "%.lrc", "%.txt")
        } else {
            selection = "(${MediaStore.Files.FileColumns.DATA} LIKE ?)" +
                " AND (${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?" +
                " OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?)"
            args = arrayOf("%/$folder%", "%.lrc", "%.txt")
        }

        val found = LinkedHashMap<String, Uri>()
        try {
            context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val uri = Uri.withAppendedPath(collection, cursor.getLong(idCol).toString())
                    found[name] = uri
                }
            }
        } catch (e: Exception) {
            // No permission, no database, or a device that answers nothing. An empty folder.
            return emptyMap()
        }
        return found
    }
}
