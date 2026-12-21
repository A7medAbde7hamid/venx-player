package com.venx.music.playback;

import java.util.ArrayList;
import java.util.List;

/**
 * What the phone does with a queue it is handed.
 *
 * The page sends a window of tracks - the one playing and the ones after it - and the
 * phone plays them with the app in the background, where the page may be suspended and
 * cannot react to a track ending. Everything the phone decides on its own is decided
 * here, in plain Java with no Android types, so the decisions can be tested on a desk
 * instead of argued about: which rows survive, where playback starts, and what happens
 * at the last row for each repeat mode.
 */
public final class NativeQueue {

    /** What to do when the current item reaches its end. */
    public static final int STOP = 0;
    public static final int ADVANCE = 1;
    public static final int WRAP = 2;

    private NativeQueue() {}

    /** A queue as the phone will actually hold it. */
    public static final class Planned {
        public final List<String> uris;
        public final int start;
        /** Rows the page sent, including any dropped for having no address. */
        public final int sent;

        Planned(List<String> uris, int start, int sent) {
            this.uris = uris;
            this.start = start;
            this.sent = sent;
        }

        public int size() { return uris.size(); }

        /** Rows lost between the page and the player. A short queue is the difference
         *  between the next track playing and playback stopping at the end. */
        public int dropped() { return Math.max(0, sent - uris.size()); }

        /** Whether the phone can move to a following item from this index by itself. */
        public boolean hasNextAt(int index) { return index >= 0 && index + 1 < uris.size(); }
    }

    /**
     * Keep the rows that can be played and resolve where to start. A row with no
     * address is dropped rather than played as silence; the start index is clamped into
     * the rows that survived, so a dropped row at the front cannot start playback past
     * the end.
     */
    public static Planned plan(List<String> uris, int requestedStart) {
        List<String> kept = new ArrayList<>();
        // The position of the requested row among the rows that survive. Dropping a row
        // and then using the original index as if nothing had been dropped starts playback
        // one row later than the row he tapped - which is what "it plays the song below the
        // one I pressed" means.
        int start = 0;
        boolean seenRequested = false;
        int sent = uris == null ? 0 : uris.size();
        int want = Math.max(0, requestedStart);
        if (uris != null) {
            for (int i = 0; i < uris.size(); i++) {
                String u = uris.get(i);
                if (u == null || u.isEmpty()) continue;
                if (i == want && !seenRequested) { start = kept.size(); seenRequested = true; }
                kept.add(u);
            }
        }
        if (kept.isEmpty()) start = 0;
        else if (!seenRequested) start = Math.min(want, kept.size() - 1);
        return new Planned(kept, Math.max(0, Math.min(start, Math.max(0, kept.size() - 1))), sent);
    }

    /**
     * What the phone should do when the item at {@code index} ends, for a queue of
     * {@code size} rows and one of the app's repeat modes ("off", "one", "all").
     *
     * Repeat one is the player's own business: it replays the same item and never asks
     * for a decision here. Repeat off stops at the last row instead of inventing a
     * track, and repeat all wraps to the first.
     */
    public static int endAction(int index, int size, String repeat) {
        if (size <= 0 || index < 0) return STOP;
        if (index + 1 < size) return ADVANCE;
        if ("all".equals(repeat)) return WRAP;
        return STOP;
    }

    /**
     * How many rows of the stored tail to append now. The phone keeps at least five
     * rows ahead of the sound, so a transition always has somewhere to go; the tail is
     * appended in chunks rather than all at once so a long album costs nothing until it
     * is needed.
     */
    public static int tailChunk(int ahead, int remaining, int chunk) {
        if (remaining <= 0) return 0;
        if (ahead > 5) return 0;
        return Math.min(remaining, chunk);
    }

    /** Where a wrap lands. A single row wraps to itself, which is the same row played
     *  again rather than a second item invented to point at it. */
    public static int wrapTarget(int size) { return 0; }

    /** The repeat mode the player should be told about, so its own transition agrees
     *  with {@link #endAction}. */
    public static int repeatMode(String repeat) {
        if ("one".equals(repeat)) return 1;
        if ("all".equals(repeat)) return 2;
        return 0;
    }
}
