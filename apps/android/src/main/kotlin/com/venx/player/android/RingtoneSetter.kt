package com.venx.player.android

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

/**
 * Making one of the library's songs the phone's ringtone.
 *
 * Two steps that fail for different reasons, and the difference is what the app has to say:
 *
 * 1. **The copy.** The song is copied into the phone's Ringtones collection, because a ringtone
 *    has to outlive the app's own files and be visible to the system sound picker. This is the
 *    app's own work and it either succeeds or it does not.
 * 2. **The default.** Making it the ringtone the phone actually rings with changes a system
 *    setting, and Android guards that behind `WRITE_SETTINGS` - a permission a person grants in
 *    Settings, not a dialog the app can raise. So this returns [Outcome.NeedsPermission] and the
 *    caller sends them to that one screen; a second attempt after they come back is the whole
 *    flow, and nothing here pretends otherwise.
 *
 * The copy goes through MediaStore, which is the only way to write into Ringtones on a modern
 * Android without asking for broad storage access. That is why there is no
 * `WRITE_EXTERNAL_STORAGE` in the manifest: the app writes its own row and nothing else.
 */
class RingtoneSetter(private val context: Context) {

    sealed interface Outcome {
        /** Copied and set: the phone now rings with it. */
        data class Done(val uri: Uri) : Outcome

        /** Copied, but the phone will not let the app change its default sound until it is told to. */
        data class NeedsPermission(val uri: Uri) : Outcome

        /** Nothing happened, and why, in words a screen can show. */
        data class Failed(val reason: String) : Outcome

        /** A phone too old for the copy path this app uses; nothing was written. */
        data object Unsupported : Outcome
    }

    /** Whether the app may change system settings, which is what step two needs. */
    fun canSetDefault(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.System.canWrite(context) else true

    /**
     * The one screen that grants it. Sent as an intent rather than opened here: an activity
     * started from a view model would need a flag and a listener to come back to, and the screen
     * that asked is the right place to come back to.
     */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))

    /**
     * Copies [source] into Ringtones as [displayName], then tries to make it the default.
     *
     * [source] is opened by the caller and closed here, so a failure on either side closes one
     * stream rather than leaving a file descriptor behind.
     */
    suspend fun set(source: InputStream, displayName: String, mimeType: String): Outcome =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                // Below Android 10 the only way into Ringtones is broad storage access, which
                // this app deliberately does not ask for. Saying so is better than a permission
                // prompt the person has no reason to understand.
                return@withContext Outcome.Unsupported
            }
            val uri = try {
                copyIntoRingtones(source, displayName, mimeType)
            } catch (e: Exception) {
                return@withContext Outcome.Failed("The phone would not take the file.")
            } ?: return@withContext Outcome.Failed("The phone would not take the file.")

            if (!canSetDefault()) return@withContext Outcome.NeedsPermission(uri)
            try {
                RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
                Outcome.Done(uri)
            } catch (e: SecurityException) {
                // The permission was revoked between the check and the write, which Android is
                // entitled to do. The copy is still there, so this is the same answer as never
                // having had it.
                Outcome.NeedsPermission(uri)
            } catch (e: Exception) {
                Outcome.Failed("The song is in Ringtones, but the phone kept its own ringtone.")
            }
        }

    private fun copyIntoRingtones(source: InputStream, displayName: String, mimeType: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES)
            put(MediaStore.Audio.Media.IS_RINGTONE, true)
            // Not music: a ringtone that also appeared in every music player on the phone would
            // be the app making a copy of somebody's song behind their back.
            put(MediaStore.Audio.Media.IS_MUSIC, false)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, false)
            put(MediaStore.Audio.Media.IS_ALARM, false)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        source.use { input ->
            resolver.openOutputStream(uri)?.use { output -> input.copyTo(output) }
                ?: run {
                    resolver.delete(uri, null, null)
                    return null
                }
        }
        return uri
    }
}
