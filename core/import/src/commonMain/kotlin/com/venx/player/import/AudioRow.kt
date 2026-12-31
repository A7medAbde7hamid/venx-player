package com.venx.player.import

import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId

/**
 * One row of what the platform's media database reported about an audio file, before it is
 * a [Track] the app can play.
 *
 * This type exists so the rules that turn a row into a track can be tested without a phone.
 * The query that fills it is platform code (`MediaStore` on Android, a directory walk on
 * desktop); the decisions - what a missing title becomes, what `"<unknown>"` means, how a
 * multi-disc track number is encoded - are product rules and are the same on every platform.
 * They live here, in `core:import`, because the module owns scanning and metadata.
 *
 * [contentUri] is what the engine opens, and it is stored as the track's `relPath`: the app
 * does not copy audio files, so the platform's own address for the file is the durable one.
 */
data class AudioRow(
    val mediaId: Long,
    val contentUri: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    /**
     * The composer column, `MediaStore.Audio.Media.COMPOSER`. Carries the same `<unknown>`
     * sentinel the artist column does, and is null on the many files that simply have no
     * composer tag.
     */
    val composer: String? = null,
    /** The genre column, `MediaStore.Audio.Media.GENRE`. Null on the many files with no genre. */
    val genre: String? = null,
    /** Milliseconds, as `MediaStore.DURATION` reports it. */
    val durationMs: Long,
    /** The folder the file sits in, `MediaStore.RELATIVE_PATH`'s form. */
    val folder: String?,
    /**
     * The raw track column, undecoded. `MediaStore` writes `disc * 1000 + track` for a file
     * on a multi-disc album, so this number is not a track number until [toTrack] reads it.
     */
    val trackNumber: Int,
    /** Seconds since the epoch, as `MediaStore.DATE_ADDED` reports it; 0 when unknown. */
    val addedAtSeconds: Long = 0L,
    /** The audio file's own name, `MediaStore.DISPLAY_NAME`'s form; null when not reported. */
    val displayName: String? = null,
)

/** What a track with no title is called in the list. Never blank: a blank row cannot be tapped. */
const val UNTITLED: String = "Untitled"

/** `MediaStore`'s sentinel for a file whose tags carry no artist. It is not an artist. */
private const val UNKNOWN_ARTIST = "<unknown>"

/**
 * The same sentinel on the composer column.
 *
 * The two are separate constants on purpose: they mean the same thing today, and a rule that
 * treats them as one string is a rule that changes both the day one of them needs to change.
 */
private const val UNKNOWN_COMPOSER = "<unknown>"

/** And on the genre column, which carries the same sentinel for the same reason. */
private const val UNKNOWN_GENRE = "<unknown>"

/**
 * The rules, in one place, each with the reason it is a rule rather than a default.
 *
 * - **A missing or blank title becomes [UNTITLED].** `MediaStore` will hand back null for a
 *   file with no title tag, and a row with no text is a row a person cannot find again.
 * - **`"<unknown>"` is not an artist.** Android writes that literal string when a file has no
 *   artist tag. Passed through, it becomes an artist called `<unknown>` with thousands of
 *   tracks under it, which is the single most common way a local player's artist list turns
 *   into nonsense.
 * - **A blank album is no album**, by the same reasoning; a blank artist likewise.
 * - **A negative duration is zero.** Some files report -1 before they are probed; the engine
 *   corrects it when it opens the file, and a negative length would break any sum over the list.
 * - **The track column is decoded, not trusted.** Values below 1000 are a plain track number.
 *   Values at or above 1000 are `disc * 1000 + track`, so 1003 is disc 1 track 3 - reading it
 *   as a bare track number gives track 1 and loses both the disc and the position. Zero means
 *   "no track number" and becomes null rather than track 0.
 * - **Date added is milliseconds.** The column is seconds; `Track.addedAtMs` is milliseconds by
 *   the schema's own convention, and a seconds value read as milliseconds dates every file to
 *   January 1970.
 */
fun AudioRow.toTrack(): Track {
    val rawTrack = trackNumber
    val trackNo: Int?
    val discNo: Int?
    if (rawTrack <= 0) {
        trackNo = null
        discNo = null
    } else if (rawTrack >= 1000) {
        val track = rawTrack % 1000
        trackNo = if (track == 0) null else track
        discNo = rawTrack / 1000
    } else {
        trackNo = rawTrack
        discNo = null
    }
    return Track(
        id = TrackId("media:$mediaId"),
        title = title?.takeIf { it.isNotBlank() } ?: UNTITLED,
        artist = artist?.takeIf { it.isNotBlank() && it != UNKNOWN_ARTIST },
        album = album?.takeIf { it.isNotBlank() },
        composer = composer?.takeIf { it.isNotBlank() && it != UNKNOWN_COMPOSER },
        genre = genre?.takeIf { it.isNotBlank() && it != UNKNOWN_GENRE },
        albumArtist = null,
        folder = folder?.takeIf { it.isNotBlank() },
        relPath = contentUri,
        duration = DurationMs(durationMs.coerceAtLeast(0L)),
        trackNo = trackNo,
        discNo = discNo,
        addedAtMs = if (addedAtSeconds > 0L) addedAtSeconds * 1000L else 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
        fileName = displayName?.takeIf { it.isNotBlank() },
    )
}
