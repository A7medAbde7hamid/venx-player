package com.venx.music;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.widget.RemoteViews;

import androidx.media3.common.MediaMetadata;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

/**
 * The home-screen widget: what is playing, and the controls people reach for. It
 * talks to the same playback session as the app, so a tap here and a tap in the
 * notification do exactly the same thing.
 *
 * The card is a short wide row (cover, words, controls) at every size; below the
 * width where five controls would be squeezed, it becomes the compact layout
 * with the cover, the words and two controls. RemoteViews cannot clip a child to
 * a corner radius, so the artwork is rounded into a bitmap before it is handed
 * over - that is what keeps the cover inside the card instead of bleeding out of
 * it.
 */
public class VenxWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_PLAY_PAUSE = "com.venx.music.WIDGET_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.venx.music.WIDGET_NEXT";
    public static final String ACTION_PREV = "com.venx.music.WIDGET_PREV";
    public static final String ACTION_SHUFFLE = "com.venx.music.WIDGET_SHUFFLE";
    public static final String ACTION_REPEAT = "com.venx.music.WIDGET_REPEAT";

    /** Below this width the five-control row does not fit, so the compact card is used. */
    private static final int COMPACT_WIDTH_DP = 210;
    /** The artwork corner, in dp; matches venx_widget_art_bg. */
    private static final int ART_RADIUS_DP = 10;

    /**
     * The title the app itself is showing, handed over on every load and queue
     * hand-off. The widget draws this rather than a second read of the same
     * metadata through ExoPlayer, so the card and the app can never disagree -
     * and an Arabic title cannot arrive here through a different path than the
     * one that renders correctly in the app.
     */
    private static volatile String sAppTitle = "";

    /** Called from the plugin whenever the app starts a track or hands over a queue. */
    public static void noteTitle(String title) {
        if (title != null && !title.trim().isEmpty()) sAppTitle = title;
    }

    private static volatile String sTitle = "";
    private static volatile String sArtist = "";
    private static volatile boolean sPlaying = false;
    private static volatile Bitmap sArt = null;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, build(context, id));
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle newOptions) {
        // a resize is a new size, and the layout depends on the size
        manager.updateAppWidget(id, build(context, id));
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ACTION_PLAY_PAUSE.equals(action) || ACTION_NEXT.equals(action) || ACTION_PREV.equals(action)
                || ACTION_SHUFFLE.equals(action) || ACTION_REPEAT.equals(action)) {
            command(context, action);
        }
    }

    private void command(Context context, String action) {
        // Nothing is playing and the service is not up: a control that cannot do
        // anything should still respond, so it opens the app rather than looking
        // dead.
        if (!MediaPlaybackService.isAlive()) { openApp(context); return; }
        try {
            SessionToken token = new SessionToken(context,
                    new ComponentName(context, MediaPlaybackService.class));
            com.google.common.util.concurrent.ListenableFuture<MediaController> future =
                    new MediaController.Builder(context, token).buildAsync();
            future.addListener(() -> {
                try {
                    MediaController controller = future.get();
                    try {
                        if (ACTION_NEXT.equals(action)) controller.seekToNextMediaItem();
                        else if (ACTION_PREV.equals(action)) controller.seekToPreviousMediaItem();
                        else if (ACTION_SHUFFLE.equals(action)) controller.setShuffleModeEnabled(!controller.getShuffleModeEnabled());
                        else if (ACTION_REPEAT.equals(action)) {
                            int mode = controller.getRepeatMode();
                            controller.setRepeatMode(mode == androidx.media3.common.Player.REPEAT_MODE_ALL
                                    ? androidx.media3.common.Player.REPEAT_MODE_OFF
                                    : androidx.media3.common.Player.REPEAT_MODE_ALL);
                        }
                        else if (controller.isPlaying()) controller.pause(); else controller.play();
                        // the card must reflect what the tap just did
                        refresh(context, controller.getMediaMetadata(), controller.isPlaying(), null);
                    } finally {
                        controller.release();
                    }
                } catch (Throwable ignored) { openApp(context); }
            }, androidx.core.content.ContextCompat.getMainExecutor(context));
            // a controller that never connects must not swallow the tap
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (!future.isDone()) openApp(context);
            }, 2000);
        } catch (Throwable ignored) { /* a widget tap must never crash the app */ }
    }

    /** Called by the service whenever what is playing changes. */
    public static void refresh(Context context, MediaMetadata meta, boolean playing, Bitmap art) {
        if (meta != null) {
            String fromMeta = meta.title == null ? "" : meta.title.toString();
            sTitle = sAppTitle.isEmpty() ? fromMeta : sAppTitle;
            sArtist = meta.artist == null ? "" : meta.artist.toString();
            // a track with no artwork must clear the previous cover rather than
            // keep showing the last song's picture on this song's card
            sArt = art;
        } else {
            sPlaying = playing;
        }
        sPlaying = playing;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class));
        for (int id : ids) manager.updateAppWidget(id, build(context, id));
    }

    private static boolean isCompact(Context context, int id) {
        try {
            Bundle options = AppWidgetManager.getInstance(context).getAppWidgetOptions(id);
            int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            if (minWidth <= 0) return false;
            float density = context.getResources().getDisplayMetrics().density;
            return (minWidth / density) < COMPACT_WIDTH_DP;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static RemoteViews build(Context context, int id) {
        boolean compact = isCompact(context, id);
        RemoteViews views = new RemoteViews(context.getPackageName(),
                compact ? R.layout.venx_widget_compact : R.layout.venx_widget);
        views.setTextViewText(R.id.widget_title, sTitle.isEmpty() ? context.getString(R.string.app_name) : sTitle);
        views.setTextViewText(R.id.widget_artist, sArtist);
        views.setImageViewResource(R.id.widget_play,
                sPlaying ? R.drawable.ic_widget_pause : R.drawable.ic_widget_play);
        if (sArt != null) views.setImageViewBitmap(R.id.widget_art, rounded(context, sArt));
        else views.setImageViewResource(R.id.widget_art, R.drawable.ic_stat_venx);

        // Every glyph is wired to the action it draws: previous goes back, next
        // advances, the middle one plays or pauses. The compact card carries
        // previous, play and next, so all three are wired at both sizes.
        views.setOnClickPendingIntent(R.id.widget_prev, pending(context, ACTION_PREV, 3));
        views.setOnClickPendingIntent(R.id.widget_play, pending(context, ACTION_PLAY_PAUSE, 1));
        views.setOnClickPendingIntent(R.id.widget_next, pending(context, ACTION_NEXT, 2));
        if (!compact) {
            views.setOnClickPendingIntent(R.id.widget_shuffle, pending(context, ACTION_SHUFFLE, 4));
            views.setOnClickPendingIntent(R.id.widget_repeat, pending(context, ACTION_REPEAT, 5));
        }

        Intent open = new Intent(context, MainActivity.class)
                .putExtra("venx.open", "player")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openPi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.widget_art, openPi);
        views.setOnClickPendingIntent(R.id.widget_title, openPi);
        views.setOnClickPendingIntent(R.id.widget_artist, openPi);
        return views;
    }

    /** The artwork, cut to the card's corner radius so it cannot bleed outside it. */
    private static Bitmap rounded(Context context, Bitmap source) {
        try {
            int size = Math.min(source.getWidth(), source.getHeight());
            int x = (source.getWidth() - size) / 2;
            int y = (source.getHeight() - size) / 2;
            Bitmap square = Bitmap.createBitmap(source, x, y, size, size);
            float density = context.getResources().getDisplayMetrics().density;
            float radius = ART_RADIUS_DP * density;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new android.graphics.BitmapShader(square,
                    android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(new RectF(0, 0, size, size), radius, radius, paint);
            return out;
        } catch (Throwable ignored) {
            return source;
        }
    }

    private static void openApp(Context context) {
        try {
            Intent open = new Intent(context, MainActivity.class)
                    .putExtra("venx.open", "player")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(open);
        } catch (Throwable ignored) { /* nothing more to do */ }
    }

    private static PendingIntent pending(Context context, String action, int code) {
        Intent intent = new Intent(context, VenxWidgetProvider.class).setAction(action);
        return PendingIntent.getBroadcast(context, code, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
