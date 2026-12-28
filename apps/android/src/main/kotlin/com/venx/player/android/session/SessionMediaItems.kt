package com.venx.player.android.session

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.venx.player.model.Track
import com.venx.player.model.TrackId

/**
 * A queue row as a Media3 [MediaItem].
 *
 * One function, used by the player the session reads and by the playlist a resumption
 * returns, so the notification shows the same title for the same row whichever route it
 * arrived by.
 *
 * A row whose track the library no longer knows still produces an item: it keeps its id,
 * carries no title, and is marked unplayable. The queue can outlive a rescan that dropped
 * the file, and inventing a name for a row nobody can play would be worse than showing
 * none.
 */
object SessionMediaItems {

    fun of(id: TrackId, track: Track?, artworkData: ByteArray? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id.raw)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track?.title)
                .setArtist(track?.artist)
                .setAlbumTitle(track?.album)
                .setIsBrowsable(false)
                .setIsPlayable(track != null)
                .build()
        )
        .build()
}
