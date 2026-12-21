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

    /** The artwork corner, in dp; matches venx_widget_art_bg. */
    private static final int ART_RADIUS_DP = 16;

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

    /**
     * The colour the cover is made of, in the same six numbers the app's
     * colorsFromUrl returns: primary then second. Kept with the rest of the state
     * so the card is drawn in the right colour by a process that never saw the
     * artwork.
     */
    private static volatile int[] sPalette = null;

    // The launcher draws the card in its own process, and by then the app's may
    // be gone. Everything the card needs is written down when it changes, so a
    // fresh process draws the same card instead of an empty one.
    private static final String PREFS = "venx_widget_state";
    private static final String K_TITLE = "title";
    private static final String K_ARTIST = "artist";
    private static final String K_PLAYING = "playing";
    private static final String K_PALETTE = "palette";
    private static final String K_ART_FILE = "widget-art.png";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        // A throw here is not a failed refresh, it is a failed ADD: the host shows
        // "Couldn't add widget" and takes the widget away. So every id is built on its
        // own, the failure is written down where Device check can read it, and a card
        // that cannot be drawn still hands back something inflatable.
        int ok = 0;
        String lastError = null;
        for (int id : ids) {
            try {
                RemoteViews views = build(context, id);
                manager.updateAppWidget(id, views != null ? views : minimal(context));
                ok++;
            } catch (Throwable err) {
                lastError = err.getClass().getSimpleName() + ": " + err.getMessage();
                WidgetDiag.record(context, "add-failed", "id " + id + ": " + lastError);
                try { manager.updateAppWidget(id, minimal(context)); } catch (Throwable ignored) { }
            }
        }
        WidgetDiag.recordAdd(context, ok, ids == null ? 0 : ids.length, lastError);
    }

    /** The card with nothing drawn on it: enough to inflate anywhere, never null. */
    private static RemoteViews minimal(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.venx_widget);
        try { views.setViewVisibility(R.id.widget_controls, android.view.View.GONE); } catch (Throwable ignored) { }
        return views;
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle newOptions) {
        // a resize is a new size, and the layout depends on the size
        manager.updateAppWidget(id, build(context, id));
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions);
    }

    /**
     * The host tells us when a card is gone. Without this the provider kept a binding
     * it had no card for: Device check showed "cards updated 1/1" for a widget that was
     * removed from the home screen, which reads as a working widget and is not one.
     * The last card leaving also clears the state, so a later process draws a fresh
     * card instead of yesterday's track.
     */
    @Override
    public void onDeleted(Context context, int[] ids) {
        super.onDeleted(context, ids);
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] left = manager.getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class));
            WidgetDiag.record(context, "deleted", (ids == null ? 0 : ids.length) + " removed, " + (left == null ? 0 : left.length) + " left");
            if (left == null || left.length == 0) {
                sLastSig = null;
                sTitle = "";
                sArtist = "";
                sPlaying = false;
                sArt = null;
                sPalette = null;
                sProgress = 0f;
                sPosMs = -1;
                sDurMs = -1;
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
            }
        } catch (Throwable ignored) { }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        // Nothing to do here for transport actions: the buttons target the private
        // VenxWidgetCommands receiver, and this one only handles the widget lifecycle.
    }

    /** The one path a widget button takes. Package-visible so the private command
     *  receiver can hand it straight here. */
    static void command(Context context, String action) {
        // What the tap did, not only that it arrived: the name, then the outcome.
        WidgetDiag.record(context, "tap", action);
        final long tapAt = System.currentTimeMillis();
        // A tap must never end in silence. The fallback is armed before anything that
        // can fail: if the controller does not connect, or connecting throws, the app
        // opens. Before this the fallback was armed last, so a throw in the first two
        // lines - the token, the builder - meant the tap did nothing at all and wrote
        // nothing down.
        final java.util.concurrent.atomic.AtomicBoolean landed =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        final android.os.Handler slow = new android.os.Handler(android.os.Looper.getMainLooper());
        // A transport press never opens the app - not when the controller is slow, not
        // when it fails. Opening the app is the card body's job, and a press that
        // suddenly fills the screen is not a transport command; it reads as the widget
        // being broken. A failure is written down instead, and the card is redrawn.
        final Runnable openIfSlow = () -> {
            if (landed.get()) return;
            WidgetDiag.record(context, "no-controller",
                    action + " after " + (System.currentTimeMillis() - tapAt) + "ms");
            landed.set(true);
            refreshFromPrefs(context);
        };
        slow.postDelayed(openIfSlow, 3500);
        try {
            SessionToken token = new SessionToken(context,
                    new ComponentName(context, MediaPlaybackService.class));
            com.google.common.util.concurrent.ListenableFuture<MediaController> future =
                    new MediaController.Builder(context, token).buildAsync();
            future.addListener(() -> {
                try {
                    MediaController controller = future.get();
                    try {
                        // Nothing in the session: the service has just been started by
                        // this tap, so its player is empty and every command below would
                        // be a no-op - which is exactly what he reported as a dead
                        // button. Put the last track back first, the same way the
                        // headphone route receiver does, then run the command.
                        boolean empty = controller.getMediaItemCount() == 0
                                && controller.getCurrentMediaItem() == null;
                        boolean restored = false;
                        if (empty) {
                            String why = restoreLast(context, controller);
                            if (why != null) {
                                // Nothing to restore: the press still does not open the app.
                                // The reason is written down, so an empty preference and a
                                // broken one do not read the same.
                                WidgetDiag.record(context, "nothing-to-restore", action + ": " + why);
                                landed.set(true);
                                slow.removeCallbacks(openIfSlow);
                                return;
                            }
                            restored = true;
                        }
                        // After a restore the queue holds one item, so a skip has nowhere
                        // to go and a toggle has nothing to toggle - and none of them
                        // would make a sound, which is the same dead button in a smaller
                        // size. On a cold widget every control can only mean "start the
                        // music", so the flags are set and the track plays.
                        if (restored) {
                            if (ACTION_SHUFFLE.equals(action)) controller.setShuffleModeEnabled(true);
                            else if (ACTION_REPEAT.equals(action)) controller.setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ALL);
                            controller.play();
                        }
                        // one handler for the widget and the notification, so a command
                        // cannot mean two different things in two places
                        else PlaybackCommands.run(controller, action);
                        // the card must reflect what the tap just did
                        refresh(context, controller.getMediaMetadata(), controller.isPlaying(), null);
                        landed.set(true);
                        slow.removeCallbacks(openIfSlow);
                        WidgetDiag.record(context, "tap-ok",
                                action + " in " + (System.currentTimeMillis() - tapAt) + "ms");
                    } finally {
                        controller.release();
                    }
                } catch (Throwable err) {
                    WidgetDiag.record(context, "command-failed", action + ": " + err);
                    landed.set(true);
                    slow.removeCallbacks(openIfSlow);
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(context));
        } catch (Throwable err) {
            WidgetDiag.record(context, "command-failed", action + ": " + err);
            landed.set(true);
            slow.removeCallbacks(openIfSlow);
        }
    }

    /** Redraw the cards from what was last shown, so a press that could not be carried
     *  out leaves the card honest instead of stale. */
    static void refreshFromPrefs(Context context) {
        try {
            android.content.SharedPreferences p = context.getSharedPreferences("venx_prefs", Context.MODE_PRIVATE);
            String title = p.getString("lastTitle", null);
            String artist = p.getString("lastArtist", null);
            boolean playing = p.getBoolean("lastPlaying", false);
            refresh(context, title == null ? null : new androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title).setArtist(artist == null ? "" : artist).build(), playing, null,
                    0, 0);
        } catch (Throwable ignored) { /* the card is never worth breaking playback for */ }
    }

    /** Puts the last track back into an empty session. Returns false when there is
     *  nothing remembered to put back. */
    private static String restoreLast(Context context, MediaController controller) {
        try {
            android.content.SharedPreferences sp =
                    context.getSharedPreferences("venx_prefs", Context.MODE_PRIVATE);
            String uri = sp.getString("lastUri", null);
            if (uri == null || uri.isEmpty()) return "no lastUri";
            androidx.media3.common.MediaMetadata md = new androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(sp.getString("lastTitle", ""))
                    .setArtist(sp.getString("lastArtist", ""))
                    .build();
            controller.setMediaItem(new androidx.media3.common.MediaItem.Builder()
                    .setUri(android.net.Uri.parse(uri))
                    .setMediaMetadata(md)
                    .build(), Math.max(0L, sp.getLong("lastPosMs", 0)));
            controller.prepare();
            WidgetDiag.record(context, "restore", uri);
            return null;
        } catch (Throwable err) {
            return "restore failed: " + err;
        }
    }

    /** What the card would show, as one string. If it is unchanged, the card is
     *  unchanged: a full bitmap render and a launcher update would be work with no
     *  picture at the end of it. */
    private static volatile String sLastSig = null;

    private static String signature(Context context) {
        StringBuilder b = new StringBuilder(128);
        b.append(sTitle).append('\u0001').append(sArtist).append('\u0001')
                .append(sPlaying ? '1' : '0').append('\u0001')
                .append(isRtl(context) ? 'r' : 'l').append('\u0001')
                .append(context.getString(R.string.widget_idle)).append('\u0001')
                .append(progressStep())
                .append('\u0001').append(sPlaying ? sEqFrame : -1);
        int[] p = sPalette;
        if (p == null) {
            b.append("\u0001-");
        } else {
            for (int v : p) b.append('\u0001').append(v);
        }
        return b.toString();
    }

    /** The bar moves in visible steps, not in milliseconds: fifty across a track is a
     *  step of about two dp on a card this size, which is the finest anyone can see. */
    private static int progressStep() {
        if (sDurMs <= 0) return -1;
        // 200 steps over the track: a five-minute song moves a step roughly every
        // 1.5 seconds, which reads as motion rather than as a bar that jumps.
        return Math.round(Math.max(0f, Math.min(1f, sProgress)) * 200f);
    }

    /** Is there a card on any home screen? With none placed, advancing one is pure cost. */
    public static boolean isPlaced(Context context) {
        try {
            return AppWidgetManager.getInstance(context)
                    .getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class)).length > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Called by the service whenever what is playing changes. */
    private static volatile boolean sArtDirty = false;
    // one step of the little equaliser per redraw; the service redraws once a second
    // while it plays, so the bars move at a rate a widget can afford
    private static volatile int sEqFrame = 0;
    private static volatile float sProgress = 0f;
    private static volatile long sPosMs = -1;
    private static volatile long sDurMs = -1;

    public static void refresh(Context context, MediaMetadata meta, boolean playing, Bitmap art) {
        // A button tap is not a move: carry the position the card already shows, so the
        // bar does not jump back to zero and the card is not redrawn for it.
        refresh(context, meta, playing, art, sPosMs, sDurMs);
    }

    /** The playhead, so the card can draw where the track is. Called at most every two
     *  seconds while playing, and never while paused: a card that re-renders for a bar
     *  that has not moved is a battery cost with no picture. */
    public static void refresh(Context context, MediaMetadata meta, boolean playing, Bitmap art,
                               long posMs, long durMs) {
        if (posMs >= 0 && durMs > 0) {
            sPosMs = posMs;
            sDurMs = durMs;
            sProgress = Math.max(0f, Math.min(1f, posMs / (float) durMs));
        } else if (durMs <= 0) {
            sPosMs = -1;
            sDurMs = -1;
            sProgress = 0f;
        }
        if (meta != null) {
            String fromMeta = meta.title == null ? "" : meta.title.toString();
            sTitle = sAppTitle.isEmpty() ? fromMeta : sAppTitle;
            sArtist = meta.artist == null ? "" : meta.artist.toString();
            // A null artwork here used to mean "clear the cover", but the same
            // call is used after a button tap, where the art simply was not
            // passed along - so pressing pause wiped the picture. Only a track
            // change clears it, and a track change always arrives with metadata.
            if (art != null) {
                sArt = scaleForCard(art, context);
                sPalette = paletteOf(sArt);
                sArtDirty = true;
            }
        } else {
            sPlaying = playing;
        }
        sPlaying = playing;
        save(context);
        // Nothing it shows has changed: no render, no launcher update.
        final String sig = signature(context);
        if (sig.equals(sLastSig)) return;
        sLastSig = sig;
        if (sPlaying) sEqFrame = (sEqFrame + 1) % 4;
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class));
            int ok = 0;
            String lastError = null;
            for (int id : ids) {
                try { manager.updateAppWidget(id, build(context, id)); ok++; }
                catch (Throwable err) { lastError = String.valueOf(err.getMessage()); }
            }
            // the count and the last failure are what Device check reads: a card
            // that stopped updating and one that is working look identical from
            // inside the app otherwise
            WidgetDiag.recordUpdate(context, ok, ids.length, lastError);
        } catch (Throwable err) {
            WidgetDiag.recordUpdate(context, 0, 0, String.valueOf(err.getMessage()));
        }
    }

    /** The card never draws a cover larger than about 240px, and save() writes this
     *  bitmap to disk on every update: at the cover's own resolution that is a
     *  multi-megabyte PNG written on every play, pause and next. */
    private static Bitmap scaleForCard(Bitmap src, Context context) {
        try {
            float density = context.getResources().getDisplayMetrics().density;
            int max = Math.min(320, Math.round(96 * density));
            int longest = Math.max(src.getWidth(), src.getHeight());
            if (longest <= max) return src;
            float k = max / (float) longest;
            return Bitmap.createScaledBitmap(src,
                    Math.max(1, Math.round(src.getWidth() * k)),
                    Math.max(1, Math.round(src.getHeight() * k)), true);
        } catch (Throwable ignored) { return src; }
    }

    /** Writes down what the card shows, for whatever process draws it next. */
    private static void save(Context context) {
        try {
            android.content.SharedPreferences.Editor e = context
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
            e.putString(K_TITLE, sTitle);
            e.putString(K_ARTIST, sArtist);
            e.putBoolean(K_PLAYING, sPlaying);
            int[] p = sPalette;
            e.putString(K_PALETTE, p == null ? ""
                    : p[0] + "," + p[1] + "," + p[2] + "," + p[3] + "," + p[4] + "," + p[5]);
            e.apply();
            // The cover is a PNG compress and a file write, and the progress tick calls
            // this every two seconds: only write it when the art actually changed.
            if (sArt != null && sArtDirty) {
                sArtDirty = false;
                java.io.File out = new java.io.File(context.getFilesDir(), K_ART_FILE);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                    sArt.compress(Bitmap.CompressFormat.PNG, 100, fos);
                }
            }
        } catch (Throwable ignored) { /* the card still draws, just from memory */ }
    }

    /** Reads the card back after a restart, if this process has nothing yet. */
    private static void load(Context context) {
        if (!sTitle.isEmpty() && sArt != null) return;
        try {
            android.content.SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String t = p.getString(K_TITLE, "");
            if (t != null && !t.isEmpty() && sTitle.isEmpty()) sTitle = t;
            String a = p.getString(K_ARTIST, "");
            if (a != null && !a.isEmpty() && sArtist.isEmpty()) sArtist = a;
            if (p.contains(K_PLAYING)) sPlaying = p.getBoolean(K_PLAYING, false);
            String pal = p.getString(K_PALETTE, "");
            if (sPalette == null && pal != null && pal.contains(",")) {
                String[] parts = pal.split(",");
                if (parts.length == 6) {
                    int[] v = new int[6];
                    for (int i = 0; i < 6; i++) v[i] = Integer.parseInt(parts[i].trim());
                    sPalette = v;
                }
            }
            if (sArt == null) {
                java.io.File f = new java.io.File(context.getFilesDir(), K_ART_FILE);
                if (f.exists()) sArt = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            }
        } catch (Throwable ignored) { /* an unreadable record just means no colours */ }
    }

    /**
     * The card's fill: the cover's colour to its second colour, at the card's own
     * proportions so the 20dp corners stay round when the launcher stretches it.
     */
    private static Bitmap cardBackground(Context context, int[] p, int widthDp, int heightDp) {
        int w = Math.max(32, Math.min(720, widthDp * 3));
        int h = Math.max(32, Math.min(720, heightDp * 3));
        try {
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            int from = p == null ? 0xE60B0B0F : android.graphics.Color.rgb(p[0], p[1], p[2]);
            int to = p == null ? 0xF00B0B0F : android.graphics.Color.rgb(p[3], p[4], p[5]);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new android.graphics.LinearGradient(0, 0, w, h, from, to,
                    android.graphics.Shader.TileMode.CLAMP));
            float r = 20f * context.getResources().getDisplayMetrics().density * 3f / 3f;
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int[] paletteOf(Bitmap art) {
        try {
            int size = Math.min(art.getWidth(), art.getHeight());
            Bitmap small = Bitmap.createScaledBitmap(art, 36, 36, true);
            int[] px = new int[36 * 36];
            small.getPixels(px, 0, 36, 0, 0, 36, 36);
            return ArtPalette.palette(px);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static RemoteViews build(Context context, int id) {
        load(context);
        Bundle options = optionsOf(context, id);
        float density = context.getResources().getDisplayMetrics().density;
        // The card is drawn at the size the launcher will actually give it. The minimum
        // is the guaranteed size, but a launcher usually hands out more, and drawing at
        // the minimum left the bitmap short of the view - which is how a second row of
        // buttons appeared to sit below the card on his home screen.
        int widthPx = Math.max(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0));
        int heightPx = Math.max(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 64),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0));
        int widthDp = Math.round(widthPx / density);
        int heightDp = Math.round(heightPx / density);
        boolean tall = heightDp >= 96;

        // Which of the four compositions this instance is. The drawing code owns the
        // rule, so the layout cannot disagree with the bitmap about the shape or the
        // cover - the cover is one number, computed once, inside render().
        // Arabic mirrors the whole card, so the tap targets come in two directions too.
        boolean rtl = isRtl(context);
        int comp = WidgetCard.composition(widthDp, heightDp);
        // Five controls only where the drawing puts five; a narrow 3x1 gets the three-
        // control layout, which is a different file because the buttons are wider and
        // the row has its own spacing.
        boolean five = comp == WidgetCard.TALL
                || (comp == WidgetCard.SHORT && widthDp >= WidgetCard.FIVE_FIT_DP);
        int layout = comp == WidgetCard.TALL
                ? (rtl ? R.layout.venx_widget_rtl : R.layout.venx_widget)
                : comp == WidgetCard.SQUARE
                    ? (widthDp >= WidgetCard.SQUARE_WIDE_DP
                        ? (rtl ? R.layout.venx_widget_square_rtl : R.layout.venx_widget_square)
                        : (rtl ? R.layout.venx_widget_square_narrow_rtl : R.layout.venx_widget_square_narrow))
                    : !five
                        ? (rtl ? R.layout.venx_widget_short3_rtl : R.layout.venx_widget_short3)
                        : (rtl ? R.layout.venx_widget_short_rtl : R.layout.venx_widget_short);
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);

        // One bitmap holds the whole card: gradient field, cover, words and glyphs.
        try {
            Bitmap card = WidgetCard.render(context, widthDp, heightDp, sPalette,
                    sTitle.isEmpty() ? context.getString(R.string.app_name) : sTitle,
                    sArtist, sPlaying, sArt, sProgress, sPosMs, sDurMs,
                    context.getString(R.string.widget_idle), rtl,
                    sPlaying ? sEqFrame : 0);
            if (card != null) views.setImageViewBitmap(R.id.widget_card, card);
        } catch (Throwable err) {
            NativeDiag.record(context, "widget-card", err);
        }

        // Controls are dropped rather than squeezed: five where the drawing puts five,
        // three where it does not, and the invisible buttons line up with the drawn
        // glyphs because both are generated from WidgetCard.geo().
        // Only the ids this layout actually has. The three-control layouts carry no shuffle
        // or repeat view, and a RemoteViews action aimed at an id the layout does not have is
        // not refused here - it fails later, in the launcher, when the whole card is applied.
        // That is why a narrow card's buttons did nothing: the update was rejected after the
        // card's own click was already in place.
        int gone = android.view.View.GONE, shown = android.view.View.VISIBLE;
        if (five) {
            try { views.setViewVisibility(R.id.widget_shuffle, shown); } catch (Throwable ignored) {}
            try { views.setViewVisibility(R.id.widget_repeat, shown); } catch (Throwable ignored) {}
        }
        views.setContentDescription(R.id.widget_play,
                context.getString(sPlaying ? R.string.widget_pause : R.string.widget_play));

        Intent open = new Intent(context, MainActivity.class)
                .putExtra("venx.open", "player")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openPi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        int wired = setIfPresent(context, views, R.id.widget_card, openPi) ? 1 : 0;

        // Nothing loaded and nothing remembered: there is no track to shuffle, skip or
        // play and no last track to restore, so the controls open the app instead,
        // through the activity intent the card uses. With a remembered track the
        // commands are wired even on an empty card - the tap restores and plays.
        boolean canRestore = false;
        try {
            canRestore = context.getSharedPreferences("venx_prefs", Context.MODE_PRIVATE)
                    .getString("lastUri", null) != null;
        } catch (Throwable ignored) {}
        // Every transport control keeps its OWN command, even on a card with nothing
        // loaded. It used to fall back to the open-the-app intent, so play, previous
        // and next all just launched Venx - he pressed them and ended up inside the app.
        // The receiver already handles an empty session: it puts the last track back and
        // then runs the command, and only opens the app when there is nothing at all to
        // play. Opening the app belongs to the card body alone.

        // A track is loaded, so the controls are commands. All five go through our own
        // receiver with distinct request codes; the three transport buttons used to be
        // synthetic media-button broadcasts to media3's receiver, a path that needs a
        // resolvable session and an allowed background service start and drops the tap
        // silently when either is missing.
        wired += setIfPresent(context, views, R.id.widget_prev, pending(context, ACTION_PREV, 1)) ? 1 : 0;
        wired += setIfPresent(context, views, R.id.widget_play, pending(context, ACTION_PLAY_PAUSE, 2)) ? 1 : 0;
        wired += setIfPresent(context, views, R.id.widget_next, pending(context, ACTION_NEXT, 3)) ? 1 : 0;
        if (five) {
            wired += setIfPresent(context, views, R.id.widget_shuffle, pending(context, ACTION_SHUFFLE, 4)) ? 1 : 0;
            wired += setIfPresent(context, views, R.id.widget_repeat, pending(context, ACTION_REPEAT, 5)) ? 1 : 0;
        }
        // Each button's own handler, counted: a tap that opens the app instead of running
        // its command is either a handler that never applied or a touch box that is not
        // over its glyph. The size is here because the layout files are generated for one
        // width per composition (250, 180, 160, 110dp) while the card is drawn at the
        // width the launcher gives it: if those two differ, the drawn glyphs and the
        // invisible boxes are not in the same places, and the card body takes the tap.
        String layoutName = String.valueOf(layout);
        try { layoutName = context.getResources().getResourceEntryName(layout); } catch (Throwable ignored) { }
        WidgetDiag.recordCard(context, (comp == WidgetCard.TALL ? "tall" : comp == WidgetCard.SQUARE ? "square" : "short")
                + " " + widthDp + "x" + heightDp + "dp " + layoutName
                + " wired=" + wired + "/" + (1 + (five ? 5 : 3)));
        return views;
    }

    /** Rebuilds every placed card. Called when the language changes, because the card
     *  mirrors and the tap targets move with it. */
    public static void refreshAll(Context context) {
        sLastSig = null;   // the language changed: everything is drawn again
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class));
            for (int id : ids) {
                try { manager.updateAppWidget(id, build(context, id)); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    /** After an update the cards on his home screen still hold the intents the previous
     *  build created. They are rebuilt here so every button carries this build's intent
     *  rather than a leftover that may point at a receiver that no longer handles it. */
    static void rebuildAfterUpgrade(Context context) {
        try {
            android.content.SharedPreferences sp = context.getSharedPreferences("venx_prefs", Context.MODE_PRIVATE);
            int seen = sp.getInt("widgetBuild", 0);
            int now = 0;
            try {
                now = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
            } catch (Throwable ignored) { return; }
            if (seen == now) return;
            sp.edit().putInt("widgetBuild", now).apply();
            sLastSig = null;
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, VenxWidgetProvider.class));
            for (int id : ids) {
                try { manager.updateAppWidget(id, build(context, id)); } catch (Throwable ignored) {}
            }
            WidgetDiag.record(context, "rebuilt", "after upgrade to " + now + ", cards " + ids.length);
        } catch (Throwable ignored) { /* a rebuild that fails leaves the old card, not a broken one */ }
    }

    /** The language the app itself is in. The widget is part of the app, so it follows
     *  the app's choice, not the phone's. */
    static boolean isRtl(Context context) {
        try {
            String tag = context.getSharedPreferences("venx_prefs", Context.MODE_PRIVATE)
                    .getString("appLang", "ar");
            return tag != null && tag.startsWith("ar");
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** The size the launcher gave this instance, or a sane default. */
    private static Bundle optionsOf(Context context, int id) {
        try {
            Bundle b = AppWidgetManager.getInstance(context).getAppWidgetOptions(id);
            if (b != null) return b;
        } catch (Throwable ignored) { /* fall through */ }
        return new Bundle();
    }

    /** A click listener is only set on a view the layout actually has. Returns true when
     *  the handler went on, so a card can report how many of its buttons are wired. */
    private static boolean setIfPresent(Context context, RemoteViews views, int id, PendingIntent pi) {
        if (pi == null) return false;
        try { views.setOnClickPendingIntent(id, pi); return true; }
        catch (Throwable err) {
            // Not in this layout, or the RemoteViews refused it. Either way the button
            // is dead, so it goes in the record Device check reads instead of vanishing.
            WidgetDiag.record(context, "wire", "id " + id + ": " + err);
            return false;
        }
    }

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

    /**
     * Transport buttons are handed to the media session the way a headset button
     * is, not through a broadcast of our own. A media-button intent is delivered
     * to the session even when the app has been killed and no activity or
     * receiver of ours is alive, which is exactly the case where the old path
     * fell back to "open the app" and looked like a dead button.
     */

    private static PendingIntent pending(Context context, String action, int code) {
        // Explicit, immutable, and aimed at the private command receiver: the launcher
        // relays our own intent, and nothing else can send to it.
        Intent intent = new Intent(context, VenxWidgetCommands.class).setAction(action);
        return PendingIntent.getBroadcast(context, code, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
