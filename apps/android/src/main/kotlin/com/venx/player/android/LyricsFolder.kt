package com.venx.player.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * The folder a person granted once, and whether it can still be read.
 *
 * Lyrics live beside the music, and on Android 11 and later an app cannot simply read the folder
 * its audio files sit in: shared storage is not a filesystem to an app any more. The platform's
 * answer is a tree the person picks once, in a system dialog, and the app may then read for as
 * long as the grant lasts. That is what this holds.
 *
 * The grant can go away - revoked in Settings, the folder deleted, the SD card removed - and when
 * it does the lyrics screen says so rather than quietly showing "no lyrics", because those are
 * different facts and only one of them is the person's fault.
 */
object LyricsFolder {

    private const val PREFS = "venx.lyrics"
    private const val KEY_TREE = "tree_uri"

    /** What the app knows about the grant right now. */
    sealed interface Grant {
        /** Nobody has chosen a folder yet. */
        data object None : Grant

        /** A folder was chosen and can be read. */
        data class Granted(val uri: Uri) : Grant

        /** A folder was chosen and is no longer reachable - revoked, moved or unmounted. */
        data object Lost : Grant
    }

    fun saved(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TREE, null)?.let(Uri::parse)

    /**
     * Remembers a folder and takes the permission that makes it last.
     *
     * The flags are the ones the result carries; taking a permission the system did not grant is
     * the failure mode this avoids by returning false rather than throwing.
     */
    fun save(context: Context, uri: Uri, resultFlags: Int): Boolean {
        val takeFlags = resultFlags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return try {
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_TREE, uri.toString())
                .apply()
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_TREE).apply()
    }

    /** Whether the saved folder can still be listed. A grant that cannot be read is [Grant.Lost]. */
    fun state(context: Context): Grant {
        val uri = saved(context) ?: return Grant.None
        // Asked the way the reader will ask: if the tree cannot be listed, the grant is gone.
        val reachable = try {
            val root = DocumentsContract.getTreeDocumentId(uri)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, root)
            context.contentResolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { it.moveToFirst() }
            true
        } catch (e: Exception) {
            false
        }
        return if (reachable) Grant.Granted(uri) else Grant.Lost
    }
}
