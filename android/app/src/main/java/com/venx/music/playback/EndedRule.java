package com.venx.music.playback;

/**
 * When a player state of "ended" is really the end of a track.
 *
 * STATE_ENDED also appears for a moment while a playlist is being replaced, and for an item
 * that could not be opened at all. Reporting those as "the track ended" made the page
 * advance, load the next item, see another transient end and advance again: a queue that
 * walks itself down the list while the first track never plays. That is exactly what 0.2.270
 * did on a folder tap.
 *
 * A real end is one of two things: the position reached the end of a track that had a
 * duration, or the player is on the last item with no repeat-all to wrap to.
 */
public final class EndedRule {

    /** How close to the duration counts as the end. A player reports the final position a
     *  few tens of milliseconds short of the duration. */
    public static final long SLACK_MS = 500;

    private EndedRule() {}

    public static boolean isRealEnd(long positionMs, long durationMs, boolean hasNext, boolean repeatAll) {
        if (durationMs > 0 && positionMs >= durationMs - SLACK_MS) return true;
        return !hasNext && !repeatAll;
    }
}
