package com.venx.player.model

/**
 * What counts as a play, decided once and applied by whoever is watching the playhead.
 *
 * The rule is parity decision 7: a track counts as played when it has played for thirty seconds
 * or for half its duration, whichever comes first. Once per play-through, so seeking backwards
 * past the threshold does not count it again, and a track skipped before the threshold counts
 * nothing.
 *
 * "Played for thirty seconds" is time the track actually played, not a position on the bar. The
 * difference is the whole reason this is a class rather than a comparison: a person who drags the
 * playhead to three minutes has played nothing, and a counter that asked only where the playhead
 * is would record a play for every drag.
 *
 * Time is handed in on every call - a position and whether the player was running - and nothing
 * here reads a clock, so the rule is proven by moving numbers rather than by waiting.
 */
class PlayCounter {

    private var track: TrackId? = null
    private var playedMs: Long = 0L
    private var lastPositionMs: Long? = null
    private var counted = false

    /**
     * One observation of the playhead. True when this observation is the one that makes the play
     * count, which happens at most once per play-through.
     *
     * A different track is a new play-through, which is what makes an album played through count
     * every track rather than the first one.
     */
    fun observe(trackId: TrackId, positionMs: Long, durationMs: Long, playing: Boolean): Boolean {
        if (trackId != track) {
            track = trackId
            playedMs = 0L
            lastPositionMs = null
            counted = false
        }
        val previous = lastPositionMs
        lastPositionMs = positionMs
        if (!playing || counted) return false
        if (previous != null) {
            val delta = positionMs - previous
            // A forward jump larger than a tick is a seek, and a seek is not playback. A
            // backwards move is a seek too, and it must not take anything away from what has
            // already been earned: the rule says once counted it stays counted, and before that
            // it says a rewind does not reset the seconds already heard.
            if (delta in 1..MAX_TICK_MS) playedMs += delta
        }
        if (playedMs >= thresholdFor(durationMs)) {
            counted = true
            return true
        }
        return false
    }

    /** Forget the current play-through. A stop, or a queue cleared, is not a play. */
    fun reset() {
        track = null
        playedMs = 0L
        lastPositionMs = null
        counted = false
    }

    companion object {
        /** Thirty seconds, or half the track when it is shorter than a minute. */
        const val THIRTY_SECONDS_MS = 30_000L

        /**
         * The largest gap between two observations that still counts as playback. A position poll
         * is a fraction of a second apart; anything wider than this is the person moving the
         * playhead, and a seek is not listening.
         */
        const val MAX_TICK_MS = 2_000L

        fun thresholdFor(durationMs: Long): Long {
            if (durationMs <= 0L) return THIRTY_SECONDS_MS
            return minOf(THIRTY_SECONDS_MS, durationMs / 2)
        }
    }
}

/** How many times a row has been played, and when it last was. */
data class PlayStat(
    val trackId: TrackId,
    val count: Int,
    /** Epoch milliseconds, null when a row has a count but no time (a store written by hand). */
    val lastPlayedMs: Long?,
)
