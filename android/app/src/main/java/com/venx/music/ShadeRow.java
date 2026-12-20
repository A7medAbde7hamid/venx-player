package com.venx.music;

import java.util.ArrayList;
import java.util.List;

/**
 * The order of the buttons in the media notification.
 *
 * His order, left to right: shuffle, previous, play/pause, next, speed. The session
 * declares all five and the notification draws all five; before this, the provider
 * quietly dropped the fifth, so what the app declared and what a person saw were two
 * different things. Which buttons a given Android build actually shows is the system's
 * call, and this class does not promise otherwise - it only keeps the app's own row
 * honest and in one order, in one place, testable without a phone.
 */
public final class ShadeRow {

    public static final String SHUFFLE = "shuffle";
    public static final String PREVIOUS = "previous";
    public static final String PLAY_PAUSE = "play_pause";
    public static final String NEXT = "next";
    public static final String SPEED = "speed";

    private ShadeRow() {}

    /** The row, in his order, keeping only the buttons that are actually available. */
    public static List<String> order(boolean shuffle, boolean previous, boolean playPause,
                                     boolean next, boolean speed) {
        List<String> row = new ArrayList<>(5);
        if (shuffle) row.add(SHUFFLE);
        if (previous) row.add(PREVIOUS);
        if (playPause) row.add(PLAY_PAUSE);
        if (next) row.add(NEXT);
        if (speed) row.add(SPEED);
        return row;
    }
}
