package com.venx.player.lyrics

/**
 * One line of lyrics, in the order it is shown.
 *
 * [startMs] is the line's start time in milliseconds when the sidecar carried timing for that
 * line, and null when it did not. A null always means "the file said nothing about this line's
 * time"; nothing here invents a time.
 */
data class LyricsLine(val text: String, val startMs: Long?)

/** What the sidecar said about line timing as a whole. */
enum class Timing {
    /** Every line carries a start time. */
    SYNCED,

    /** No line carries a start time. */
    UNSYNCED,

    /** Some lines carry a start time and some do not. */
    MIXED,
}

/** The sidecar's format, decided by its extension. */
enum class SidecarFormat {
    /** `.lrc`: timestamps and ID tags are parsed. */
    LRC,

    /** `.txt`: every non-blank line is a lyric line, and no timing is read or invented. */
    PLAIN,
}

/** The ID tags an LRC sidecar declares about itself, when it declares any. */
data class DeclaredTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** `[length:mm:ss]` in milliseconds. */
    val lengthMs: Long? = null,
    /** `[offset:+/-ms]` in milliseconds, already applied to the lines in [Lyrics.lines]. */
    val offsetMs: Long = 0L,
)

/** Lyrics read from a sidecar file that sits beside the audio file. */
data class Lyrics(
    val lines: List<LyricsLine>,
    val timing: Timing,
    val format: SidecarFormat,
    /** The sidecar's file name, as found in the track's folder. */
    val sidecarName: String,
    val declared: DeclaredTags,
)
