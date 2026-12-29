package com.venx.player.lyrics

/** Which of the track's own fields a sidecar disagrees with. */
enum class SidecarField { TITLE, ARTIST, DURATION }

/** A sidecar that exists but describes a different recording. */
data class SidecarConflict(
    val field: SidecarField,
    val declared: String,
    val track: String,
)

/** Why there are no lyrics to show. Every one of these means "show nothing". */
enum class UnavailableReason {
    /** No file beside the audio file carries the track's base name and a lyrics extension. */
    NO_SIDECAR,

    /** A sidecar exists but could not be read or decoded. */
    SIDECAR_UNREADABLE,

    /** A sidecar exists but carries no lyric lines. */
    SIDECAR_EMPTY,

    /** A sidecar exists but its own metadata contradicts this track. */
    NOT_THIS_TRACK,
}

/**
 * The outcome of looking for lyrics beside a track.
 *
 * There is deliberately no "probably" case: either the sidecar belongs to this track, or the
 * result is [Unavailable] and the caller shows nothing.
 */
sealed interface LyricsResult {
    data class Available(val lyrics: Lyrics) : LyricsResult

    data class Unavailable(
        val reason: UnavailableReason,
        val conflict: SidecarConflict? = null,
    ) : LyricsResult
}
