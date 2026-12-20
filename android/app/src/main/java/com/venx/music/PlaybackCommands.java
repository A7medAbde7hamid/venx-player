package com.venx.music;

import androidx.media3.common.Player;

/**
 * One place where a transport command is applied.
 *
 * The widget's buttons, the notification's buttons and the session's own custom
 * commands all land here, so the three cannot drift into two wirings that disagree -
 * which is how a button ends up looking right and doing nothing.
 */
public final class PlaybackCommands {
    /** Custom session commands the notification's extra buttons carry. */
    public static final String SHUFFLE = "venx.shuffle";
    public static final String SPEED = "venx.speed";

    private static final float[] RATES = {1f, 1.25f, 1.5f, 0.75f};

    private PlaybackCommands() {}

    public static float nextRate(float current) {
        for (int i = 0; i < RATES.length; i++) {
            if (Math.abs(RATES[i] - current) < 0.01f) return RATES[(i + 1) % RATES.length];
        }
        return 1f;
    }

    public static String rateLabel(float speed) {
        if (Math.abs(speed - 1f) < 0.01f) return "1x";
        return String.format(java.util.Locale.US, "%.2fx", speed).replace(".00x", "x").replace("0x", "x");
    }

    /** Applies one command. Unknown actions fall through to play/pause. */
    public static void run(Player p, String action) {
        if (p == null) return;
        if (VenxWidgetProvider.ACTION_NEXT.equals(action)) p.seekToNextMediaItem();
        else if (VenxWidgetProvider.ACTION_PREV.equals(action)) p.seekToPreviousMediaItem();
        else if (VenxWidgetProvider.ACTION_SHUFFLE.equals(action) || SHUFFLE.equals(action)) {
            p.setShuffleModeEnabled(!p.getShuffleModeEnabled());
        } else if (VenxWidgetProvider.ACTION_REPEAT.equals(action)) {
            p.setRepeatMode(p.getRepeatMode() == Player.REPEAT_MODE_ALL
                    ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ALL);
        } else if (SPEED.equals(action)) {
            p.setPlaybackSpeed(nextRate(p.getPlaybackParameters().speed));
        } else if (p.isPlaying()) p.pause();
        else p.play();
    }
}
