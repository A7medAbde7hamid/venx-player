package com.venx.music;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The widget's transport buttons land here, and nowhere else.
 *
 * It is not exported, and it does not need to be: the card's buttons are
 * PendingIntents created by this app, and Android performs a pending send with the
 * identity and permissions of the app that created it - the launcher is only relaying
 * our own intent, so the delivery is ours. Keeping it private means another app cannot
 * send a transport command to the player at all, which is a smaller surface than an
 * exported widget receiver that has to accept whatever arrives.
 */
public final class VenxWidgetCommands extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (action == null) return;
        if (!VenxWidgetProvider.ACTION_PLAY_PAUSE.equals(action)
                && !VenxWidgetProvider.ACTION_NEXT.equals(action)
                && !VenxWidgetProvider.ACTION_PREV.equals(action)
                && !VenxWidgetProvider.ACTION_SHUFFLE.equals(action)
                && !VenxWidgetProvider.ACTION_REPEAT.equals(action)) {
            return;
        }
        VenxWidgetProvider.command(context, action);
    }
}
