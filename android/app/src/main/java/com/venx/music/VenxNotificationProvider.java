package com.venx.music;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.media3.session.CommandButton;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;

import com.google.common.collect.ImmutableList;

import java.util.ArrayList;
import java.util.List;

// The shade row, decided here rather than by media3.
//
// The stock provider in this version puts the session's buttons through its own
// filter and trims them, which is why the row he saw did not match the five we
// declared. media3 1.4.1 has no way to state the order, so the row is built here, in
// his order, from the buttons the session declared - all five of them. Which of those
// a given Android build draws is the system's call; this class does not pretend
// otherwise, it only stops the app from dropping one itself.
public final class VenxNotificationProvider extends DefaultMediaNotificationProvider {

    public VenxNotificationProvider(Context context, String channelId, int channelNameRes, int notificationId) {
        super(context, session -> notificationId, channelId, channelNameRes);
    }

    /** A declared button, identified by what it does rather than by its label: the
     *  label is localised, so matching on words breaks in Arabic. */
    private static CommandButton find(List<CommandButton> buttons, String key) {
        for (CommandButton b : buttons) {
            String action = b.sessionCommand != null ? b.sessionCommand.customAction : null;
            int command = b.playerCommand;
            boolean match;
            if (ShadeRow.SHUFFLE.equals(key)) match = PlaybackCommands.SHUFFLE.equals(action);
            else if (ShadeRow.SPEED.equals(key)) match = PlaybackCommands.SPEED.equals(action);
            else if (ShadeRow.PREVIOUS.equals(key)) match = command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                    || command == Player.COMMAND_SEEK_TO_PREVIOUS;
            else if (ShadeRow.NEXT.equals(key)) match = command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
                    || command == Player.COMMAND_SEEK_TO_NEXT;
            else match = command == Player.COMMAND_PLAY_PAUSE;
            if (match) return b;
        }
        return null;
    }

    @Override
    protected ImmutableList<CommandButton> getMediaButtons(
            MediaSession session,
            Player.Commands playerCommands,
            ImmutableList<CommandButton> customLayout,
            boolean showPlayPause) {
        List<CommandButton> declared = new ArrayList<>(customLayout);
        CommandButton shuffle = find(declared, ShadeRow.SHUFFLE);
        CommandButton prev = find(declared, ShadeRow.PREVIOUS);
        CommandButton playPause = find(declared, ShadeRow.PLAY_PAUSE);
        CommandButton next = find(declared, ShadeRow.NEXT);
        CommandButton speed = find(declared, ShadeRow.SPEED);
        List<String> order = ShadeRow.order(shuffle != null, prev != null,
                playPause != null && showPlayPause, next != null, speed != null);
        List<CommandButton> row = new ArrayList<>(order.size());
        for (String key : order) {
            if (ShadeRow.SHUFFLE.equals(key)) row.add(shuffle);
            else if (ShadeRow.PREVIOUS.equals(key)) row.add(prev);
            else if (ShadeRow.PLAY_PAUSE.equals(key)) row.add(playPause);
            else if (ShadeRow.NEXT.equals(key)) row.add(next);
            else if (ShadeRow.SPEED.equals(key)) row.add(speed);
        }
        if (row.isEmpty()) return super.getMediaButtons(session, playerCommands, customLayout, showPlayPause);
        return ImmutableList.copyOf(row);
    }
}
