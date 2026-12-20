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
// declared: he counted two. media3 1.4.1 has no way to state the order, and adding
// another declared button would not have changed what is drawn. So the row is
// built here: four buttons, his order, and nothing else.
public final class VenxNotificationProvider extends DefaultMediaNotificationProvider {

    public VenxNotificationProvider(Context context, String channelId, int channelNameRes, int notificationId) {
        super(context, session -> notificationId, channelId, channelNameRes);
    }

    private static CommandButton pick(List<CommandButton> buttons, String prefix) {
        for (CommandButton b : buttons) {
            CharSequence name = b.displayName;
            if (name != null && name.toString().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) return b;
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
        List<CommandButton> row = new ArrayList<>(4);
        // shuffle, previous, play/pause, next: the four a music notification is for.
        // Speed lives on the player screen; it is not a thing anyone reaches for
        // through the shade.
        CommandButton shuffle = pick(declared, "shuffle");
        CommandButton prev = pick(declared, "previous");
        CommandButton playPause = pick(declared, "play pause");
        CommandButton next = pick(declared, "next");
        if (shuffle != null) row.add(shuffle);
        if (prev != null) row.add(prev);
        if (playPause != null && showPlayPause) row.add(playPause);
        if (next != null) row.add(next);
        if (row.isEmpty()) return super.getMediaButtons(session, playerCommands, customLayout, showPlayPause);
        return ImmutableList.copyOf(row);
    }
}
