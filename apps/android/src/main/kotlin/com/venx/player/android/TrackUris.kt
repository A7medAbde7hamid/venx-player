package com.venx.player.android

import android.net.Uri
import com.venx.player.model.Track
import java.io.File

/**
 * Where a row's audio actually is.
 *
 * One function, because two callers need the same answer and a second copy is how the
 * library and the notification end up disagreeing about which file a row means: the engine
 * opens it, and the player the session reads asks for the same row's embedded artwork.
 *
 * A `relPath` that already carries a scheme is used as it is; anything else is a path on
 * disk.
 */
object TrackUris {

    fun uriOf(track: Track): Uri =
        if (track.relPath.startsWith("file:") || track.relPath.startsWith("content:")) {
            Uri.parse(track.relPath)
        } else {
            Uri.fromFile(File(track.relPath))
        }
}
