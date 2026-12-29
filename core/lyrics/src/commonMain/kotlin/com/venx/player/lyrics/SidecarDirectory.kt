package com.venx.player.lyrics

/**
 * The track a lyrics lookup is for.
 *
 * [fileName] is the audio file's name (a bare name, not a full path). [title], [artist] and
 * [durationMs] are the library's own metadata for the track, used only to check that a sidecar
 * found beside the file is about this recording; any of them may be null when the library does
 * not have it.
 */
data class LyricsRequest(
    val fileName: String,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
)

/**
 * The folder that holds the track's audio file.
 *
 * The platform supplies this: a real directory on the JVM, SAF or MediaStore on Android. The unit
 * itself never touches a filesystem, a database or a network, so a lookup cannot reach one.
 */
interface SidecarDirectory {
    /** Every entry name in the folder. Empty when the folder cannot be listed. */
    fun entries(): List<String>

    /** The entry's decoded text, or null when it cannot be read or decoded. */
    fun readText(entryName: String): String?
}
