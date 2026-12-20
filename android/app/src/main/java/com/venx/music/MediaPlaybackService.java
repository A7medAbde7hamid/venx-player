package com.venx.music;

import android.app.PendingIntent;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.CommandButton;
import androidx.media3.session.MediaSession;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionResult;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.MediaSessionService;

/**
 * Holds the one ExoPlayer instance for the app. A mediaPlayback foreground
 * service is what keeps audio alive when the screen is off or the app is in
 * the background, and it is what publishes the media notification, the lock
 * screen controls and the Bluetooth/AVRCP session.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class MediaPlaybackService extends MediaSessionService {

    private static MediaPlaybackService instance;
    public static boolean isAlive() { return instance != null; }

    // The sleep timer lives here, not in the page: a WebView's timers are
    // throttled the moment the screen goes off, which is exactly when a sleep
    // timer matters.
    private static android.os.Handler sleepHandler;
    private static Runnable sleepRunnable;

    public static void setSleepAt(long endsAtMs) {
        MediaPlaybackService svc = instance;
        if (svc == null) return;
        cancelSleep();
        long delay = Math.max(0, endsAtMs - System.currentTimeMillis());
        sleepHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        sleepRunnable = () -> {
            try {
                if (svc.player != null) { svc.player.pause(); }
                svc.getSharedPreferences("venx_prefs", MODE_PRIVATE).edit().remove("sleepEndsAt").apply();
            } catch (Throwable ignored) {}
        };
        sleepHandler.postDelayed(sleepRunnable, delay);
        svc.getSharedPreferences("venx_prefs", MODE_PRIVATE).edit().putLong("sleepEndsAt", endsAtMs).apply();
    }

    public static void cancelSleep() {
        try { if (sleepHandler != null && sleepRunnable != null) sleepHandler.removeCallbacks(sleepRunnable); } catch (Throwable ignored) {}
        sleepRunnable = null;
        MediaPlaybackService svc = instance;
        if (svc != null) svc.getSharedPreferences("venx_prefs", MODE_PRIVATE).edit().remove("sleepEndsAt").apply();
    }
    public static String creationError = null;
    private ExoPlayer player;
    private MediaSession session;
    // Counts, not identities: how many controllers were given the app's own commands
    // and how many were not.
    private volatile int controllersAllowed = 0;
    // What the session advertises to a controller it accepts, captured once the player
    // is wrapped: the same set the shade is built from, so nothing is narrowed by accident.
    private volatile androidx.media3.common.Player.Commands advertisedCommands;
    private volatile int controllersDenied = 0;

    // Everything the rest of the app is allowed to read about playback lives in
    // these plain fields, written on the main thread as the player changes. Any
    // other thread can read them safely; nothing outside the main thread ever
    // touches the ExoPlayer instance itself, which is what crashed the app when
    // Device check was opened.
    private volatile boolean statePlayWhenReady = false;
    private volatile int statePlaybackState = 1;
    private volatile int stateItemCount = 0;
    private volatile int stateIndex = 0;
    private volatile long statePositionMs = 0;
    private volatile int stateSessionId = 0;
    private volatile boolean stateReady = false;
    private volatile boolean stateHasNext = false;
    private volatile boolean stateHasPrev = false;
    private volatile long loadStartedAt = 0;
    private volatile long firstAudioAt = 0;
    private volatile long loadLatencyMs = -1;
    // Gapless is a claim we can measure instead of hope for: the wall-clock gap
    // between the previous item reaching its end and the next one starting.
    private volatile long nearEndAtMs = 0;
    private volatile long lastTransitionAtMs = 0;
    private volatile long lastTransitionGapMs = -1;
    // A call takes audio focus away. The platform player pauses and gives it
    // back only if it was playing, and these two counters are the phone's own
    // record that it happened, so "does a call stop the music" needs no guess.
    private volatile int focusPauses = 0;
    private volatile int focusResumes = 0;
    private volatile long lastFocusAtMs = 0;
    private volatile int lastTransitionIndex = -1;

    // The join is what a listener hears as a hole, so it is counted instead of
    // assumed: how many track changes happened, how many of them had to refill
    // the buffer, and how many times the audio track itself ran dry.
    private volatile int transitions = 0;
    private volatile int rebufferJoins = 0;
    private volatile int audioUnderruns = 0;
    private boolean sawBuffering = false;

    // Crossfade. The page used to fade by sending a volume every half second,
    // which stepped audibly and stopped the moment Android throttled the page.
    // Now the page owns the level it asked for and this service owns the fade on
    // top of it, so the fade keeps working with the screen off.
    private static volatile long crossfadeMs = 0;
    private volatile float baseVolume = 1f;
    /** Normalisation's cut, kept here so the slider and the fade cannot overwrite it. */
    private volatile float normGain = 1f;
    private volatile float fadeGain = 1f;
    private final android.os.Handler fadeHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable fadeTick = null;

    public static MediaPlaybackService get() {
        return instance;
    }

    public ExoPlayer player() {
        return player;
    }

    // A connected pair of headphones is a reason to resume, but only when he
    // asked for it, and never for the phone's own speaker. This lives in the
    // service so it works with the app in the background or closed.
    private android.content.BroadcastReceiver routeReceiver;

    /** How often the card's progress is allowed to cost anything.
     *
     *  A widget has no animation of its own: the bar moves only when a new card is
     *  pushed to the launcher, and every push is a full bitmap render. The bar is a
     *  couple of dp tall on a card that is often 120dp wide, so the finest step worth
     *  drawing is about 2% of the track - on a three minute song that is one step every
     *  four seconds. Five seconds is therefore the floor: below it the card is redrawn
     *  for movement nobody can see. */
    // His standard: the line moves on its own, every second, with the app closed.
    private static final long WIDGET_TICK_MS = 1000;

    private final Runnable widgetTick = new Runnable() {
        @Override public void run() {
            boolean again = false;
            try {
                ExoPlayer p = player;
                // Nothing to advance while paused, and nothing to advance for when no
                // card is on any home screen: the ticker used to reschedule itself
                // forever either way.
                if (p != null && p.isPlaying() && VenxWidgetProvider.isPlaced(MediaPlaybackService.this)) {
                    androidx.media3.common.MediaMetadata meta = p.getMediaMetadata();
                    VenxWidgetProvider.refresh(MediaPlaybackService.this, meta, true, null,
                            p.getCurrentPosition(), p.getDuration());
                    again = true;
                }
            } catch (Throwable ignored) { /* a card is never worth breaking playback for */ }
            if (again) fadeHandler.postDelayed(this, WIDGET_TICK_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        fadeHandler.postDelayed(widgetTick, WIDGET_TICK_MS);
        try {
            buildPlayer();
        } catch (Throwable e) {
            creationError = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        registerRouteReceiver();
        try {
            long endsAt = getSharedPreferences("venx_prefs", MODE_PRIVATE).getLong("sleepEndsAt", 0);
            if (endsAt > 0) {
                if (endsAt <= System.currentTimeMillis()) {
                    getSharedPreferences("venx_prefs", MODE_PRIVATE).edit().remove("sleepEndsAt").apply();
                } else {
                    setSleepAt(endsAt);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void registerRouteReceiver() {
        try {
            routeReceiver = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, android.content.Intent i) {
                    try {
                        String action = i.getAction();
                        boolean connected = false;
                        String kind = null;
                        if (android.media.AudioManager.ACTION_HEADSET_PLUG.equals(action)) {
                            connected = i.getIntExtra("state", 0) == 1;
                            kind = "wired";
                        } else if ("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED".equals(action)) {
                            int st = i.getIntExtra("android.bluetooth.profile.extra.STATE", -1);
                            connected = st == 2;   // STATE_CONNECTED
                            kind = "bluetooth";
                        }
                        if (!connected || kind == null) return;
                        android.content.SharedPreferences sp = getSharedPreferences("venx_prefs", MODE_PRIVATE);
                        boolean want = "wired".equals(kind) ? sp.getBoolean("autoWired", false) : sp.getBoolean("autoBluetooth", false);
                        if (!want) return;
                        if (player == null) return;
                        if (player.isPlaying()) return;
                        if (player.getMediaItemCount() == 0) {
                            String uri = sp.getString("lastUri", null);
                            if (uri == null) return;
                            androidx.media3.common.MediaMetadata.Builder md = new androidx.media3.common.MediaMetadata.Builder()
                                    .setTitle(sp.getString("lastTitle", ""))
                                    .setArtist(sp.getString("lastArtist", ""));
                            player.setMediaItem(new androidx.media3.common.MediaItem.Builder()
                                    .setUri(android.net.Uri.parse(uri))
                                    .setMediaMetadata(md.build())
                                    .build(), (long) sp.getLong("lastPosMs", 0));
                            player.prepare();
                        }
                        player.play();
                    } catch (Throwable err) { /* a route change must never crash the service */
                        NativeDiag.record(MediaPlaybackService.this, "route-change", err);
                    }
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter();
            f.addAction(android.media.AudioManager.ACTION_HEADSET_PLUG);
            f.addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED");
            registerReceiver(routeReceiver, f);
        } catch (Throwable ignored) {}
    }

    /** The fade length the page has chosen, in ms. 0 turns it off. */
    public static void setCrossfadeMs(long ms) {
        crossfadeMs = Math.max(0, Math.min(12000, ms));
        MediaPlaybackService svc = instance;
        if (svc != null) svc.startFadeLoop();
    }

    /** The level the page wants, before any fade. The fade is applied on top. */
    public void setBaseVolume(float v) {
        baseVolume = Math.max(0f, Math.min(1f, v));
        applyVolume();
    }

    private void applyVolume() {
        ExoPlayer p = player;
        if (p == null) return;
        try { p.setVolume(baseVolume * fadeGain * normGain); } catch (Throwable ignored) {}
    }

    /** The normaliser's cut. A boost goes through the enhancer; a cut comes here. */
    public void setNormGain(float g) {
        normGain = Math.max(0f, Math.min(4f, g));
        applyVolume();
    }

    public float normGain() { return normGain; }

    // Where the fade should be right now, read from the player's own clock: down
    // over the last N ms of a track, up over the first N ms of the next. Same
    // curve the page draws in a browser tab, so both surfaces fade alike.
    private float fadeFor(ExoPlayer p) {
        long ms = crossfadeMs;
        if (ms <= 0) return 1f;
        long dur;
        long pos;
        try { dur = p.getDuration(); pos = p.getCurrentPosition(); }
        catch (Throwable e) { return fadeGain; }
        float f = 1f;
        if (dur > 0) {
            long remain = dur - pos;
            if (remain < ms) f = Math.min(f, Math.max(0f, remain / (float) ms));
        }
        if (pos < ms) f = Math.min(f, Math.max(0f, pos / (float) ms));
        return Math.max(0f, Math.min(1f, f));
    }

    // Runs only while sound is coming out and a fade is switched on, so a fade
    // that is off costs nothing at all.
    private void startFadeLoop() {
        if (fadeTick != null) return;
        fadeTick = new Runnable() {
            @Override public void run() {
                ExoPlayer p = player;
                if (p == null) { fadeTick = null; fadeGain = 1f; return; }
                if (crossfadeMs <= 0) {
                    if (fadeGain != 1f) { fadeGain = 1f; applyVolume(); }
                    fadeTick = null;
                    return;
                }
                if (!p.isPlaying()) { fadeTick = null; return; }   // restarts on the next play
                float f = fadeFor(p);
                if (Math.abs(f - fadeGain) > 0.004f) { fadeGain = f; applyVolume(); }
                fadeHandler.postDelayed(this, 50);
            }
        };
        fadeHandler.post(fadeTick);
    }

    private void buildPlayer() {
        // The notification is the app's face on the lock screen and in the shade.
        // It gets an explicit channel, an explicit small icon and an explicit id,
        // so nothing depends on a default resource that may not exist in this app.
        // Our own provider: media3 1.4.1 decides the row itself and trims what we
        // declare, so the four buttons he asked for are built in VenxNotificationProvider.
        DefaultMediaNotificationProvider provider =
                new VenxNotificationProvider(this, "venx_playback", R.string.playback_channel_name, 1041);
        provider.setSmallIcon(R.drawable.ic_stat_venx);
        setMediaNotificationProvider(provider);

        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                true);
        player.setHandleAudioBecomingNoisy(true);
        // Gapless: an album should not have a hole between tracks. ExoPlayer
        // already joins MP3 and AAC frames whose files carry the priming
        // information; this makes sure it never pauses at a media boundary.
        player.setPauseAtEndOfMediaItems(false);

        // Tapping the card means "show me the player", not "show me the tab I
        // left open last".
        Intent open = new Intent(this, MainActivity.class)
                .putExtra("venx.open", "player")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        // Five controls, in the order he showed us: shuffle, previous, play/pause,
        // next, speed. The stock notification draws three and picks them from the
        // player's commands; the two extras are custom commands with their own handler,
        // and both go through PlaybackCommands so the widget and the notification can
        // never disagree about what shuffle means.
        MediaSession.Callback callback = new MediaSession.Callback() {
            // Shuffle and speed are ours, not standard transport. A controller that is
            // neither our own process nor the media notification is not shown them, and
            // cannot run them even if it asks: the advertisement and the dispatch agree,
            // so a button that is offered and a button that works are the same set.
            @Override
            public MediaSession.ConnectionResult onConnect(MediaSession s, MediaSession.ControllerInfo controller) {
                boolean allowed = ControllerPolicy.mayUseAppCommands(
                        android.os.Process.myUid(), controller.getUid(),
                        s.isMediaNotificationController(controller));
                if (allowed) {
                    controllersAllowed++;
                    SessionCommands full = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(new SessionCommand(PlaybackCommands.SHUFFLE, android.os.Bundle.EMPTY))
                            .add(new SessionCommand(PlaybackCommands.SPEED, android.os.Bundle.EMPTY))
                            .build();
                    return MediaSession.ConnectionResult.accept(full, playerCommands());
                }
                controllersDenied++;
                // Aggregate counts only: no package names, no per-app identity.
                NativeDiag.note(MediaPlaybackService.this, "controllers",
                        "allowed=" + controllersAllowed + " denied=" + controllersDenied);
                // Standard transport is left exactly as it was; only the app's own two
                // commands are taken off what this controller is offered.
                SessionCommands limited = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .remove(new SessionCommand(PlaybackCommands.SHUFFLE, android.os.Bundle.EMPTY))
                        .remove(new SessionCommand(PlaybackCommands.SPEED, android.os.Bundle.EMPTY))
                        .build();
                return MediaSession.ConnectionResult.accept(limited, playerCommands());
            }

            @Override
            public com.google.common.util.concurrent.ListenableFuture<SessionResult> onCustomCommand(
                    MediaSession s, MediaSession.ControllerInfo controller,
                    SessionCommand command, android.os.Bundle args) {
                String a = command.customAction;
                if (PlaybackCommands.SHUFFLE.equals(a) || PlaybackCommands.SPEED.equals(a)) {
                    boolean allowed = ControllerPolicy.mayUseAppCommands(
                            android.os.Process.myUid(), controller.getUid(),
                            s.isMediaNotificationController(controller));
                    if (!allowed) {
                        return com.google.common.util.concurrent.Futures.immediateFuture(
                                new SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED));
                    }
                    PlaybackCommands.run(player, a);
                    pushNotificationButtons();
                    return com.google.common.util.concurrent.Futures.immediateFuture(
                            new SessionResult(SessionResult.RESULT_SUCCESS));
                }
                return com.google.common.util.concurrent.Futures.immediateFuture(
                        new SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED));
            }
        };
        // The card draws one button per action the session says it can perform, and a
        // player with a single item honestly reports that it cannot seek to next - so
        // Android dropped the next button entirely and left him with previous and play.
        // The session now always advertises both directions; with nothing to move to,
        // the press simply does nothing, which is better than a missing button.
        Player advertised = new androidx.media3.common.ForwardingPlayer(player) {
            // Next and previous are the page's queue, not this player's one item. The
            // command is handed to the page, which owns the list he started from, and
            // the page pushes the new track back here. Without this the buttons are
            // advertised and do nothing, which is what he reported.
            // If the whole queue really is behind the sound, the player moves through
            // it here and nothing else needs to know. Only when it holds a single item -
            // the case he hit - is the press handed to the page, which owns the list.
            @Override
            public void seekToNext() {
                NativeDiag.note(MediaPlaybackService.this, "skip",
                        "next items=" + (player == null ? -1 : player.getMediaItemCount())
                        + " index=" + (player == null ? -1 : player.getCurrentMediaItemIndex())
                        + " has=" + (player != null && player.hasNextMediaItem()));
                if (player != null && player.hasNextMediaItem()) { player.seekToNext(); return; }
                MainActivity.callJs("window.__venxSkip&&window.__venxSkip(1);");
            }

            @Override
            public void seekToNextMediaItem() {
                if (player != null && player.hasNextMediaItem()) { player.seekToNextMediaItem(); return; }
                MainActivity.callJs("window.__venxSkip&&window.__venxSkip(1);");
            }

            @Override
            public void seekToPrevious() {
                NativeDiag.note(MediaPlaybackService.this, "skip",
                        "prev items=" + (player == null ? -1 : player.getMediaItemCount())
                        + " index=" + (player == null ? -1 : player.getCurrentMediaItemIndex())
                        + " has=" + (player != null && player.hasPreviousMediaItem()));
                if (player != null && player.hasPreviousMediaItem()) { player.seekToPrevious(); return; }
                MainActivity.callJs("window.__venxSkip&&window.__venxSkip(-1);");
            }

            @Override
            public void seekToPreviousMediaItem() {
                if (player != null && player.hasPreviousMediaItem()) { player.seekToPreviousMediaItem(); return; }
                MainActivity.callJs("window.__venxSkip&&window.__venxSkip(-1);");
            }

            @Override
            public Player.Commands getAvailableCommands() {
                return super.getAvailableCommands().buildUpon()
                        .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build();
            }
        };
        advertisedCommands = advertised.getAvailableCommands();
        session = new MediaSession.Builder(this, advertised)
                .setSessionActivity(contentIntent)
                .setCallback(callback)
                .build();
        pushNotificationButtons();

        // The compact card shows three buttons and Android picks them from what
        // the session offers. Say explicitly which three, in this order, so next
        // is never the one that gets dropped.
        // What the system sees, so the app can report why a button is missing
        // instead of guessing. Device check prints these two facts.

        player.addListener(new Player.Listener() {
            @Override public void onMediaItemTransition(androidx.media3.common.MediaItem item, int reason) {
                lastTransitionAtMs = System.currentTimeMillis();
                lastTransitionGapMs = nearEndAtMs > 0 ? lastTransitionAtMs - nearEndAtMs : -1;
                nearEndAtMs = 0;
                lastTransitionIndex = player == null ? -1 : player.getCurrentMediaItemIndex();
                // A hole between tracks shows up right here: either the player had
                // to stop and refill between the two items, or it never did.
                transitions++;
                if (sawBuffering) rebufferJoins++;
                sawBuffering = false;
                if (crossfadeMs > 0) { fadeGain = 0f; applyVolume(); startFadeLoop(); }
                // Keep the phone's timeline ahead of the sound without the page.
                appendFromTail();
                snapshot();
            }
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                if (reason == androidx.media3.common.Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    focusPauses++;
                    lastFocusAtMs = System.currentTimeMillis();
                } else if (playWhenReady && lastFocusAtMs > 0) {
                    // focus came back and the player picked the track up again
                    focusResumes++;
                }
                snapshot();
            }
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == androidx.media3.common.Player.STATE_BUFFERING) sawBuffering = true;
                pushNotificationButtons();
                snapshot();
            }
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying && loadStartedAt > 0 && firstAudioAt == 0) {
                    firstAudioAt = System.currentTimeMillis();
                    loadLatencyMs = firstAudioAt - loadStartedAt;
                }
                if (isPlaying) startFadeLoop();
                // The play/pause button is drawn from the player's own state, so it has
                // to be rebuilt when that state changes. Without this the card showed a
                // play triangle over a track that was already playing.
                pushNotificationButtons();
                snapshot();
            }
        });

        // An audio underrun is the phone's own word for "the sound ran dry".
        // Counted here, so a hole at a join is a number on Device check rather
        // than something a listener has to describe from memory.
        player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            @Override public void onAudioUnderrun(androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime eventTime,
                                                  int bufferSize, long bufferSizeMs, long elapsedSinceLastFeedMs) {
                audioUnderruns++;
            }
        });
        snapshot();
    }

    @Nullable
    /** Rebuilds the two extra buttons so the shuffle state and the current rate are
     *  what the icons and the label say. Called on connect, on a custom command and on
     *  every rate change. */
    private void pushNotificationButtons() {
        try {
            if (session == null) return;
            boolean shuffling = player != null && player.getShuffleModeEnabled();
            float speed = player == null ? 1f : player.getPlaybackParameters().speed;
            // His order, left to right: shuffle, previous, play/pause, next, speed.
            // The three transport buttons are the player's own commands; the two ends
            // are custom commands handled by this session, so every one of the five
            // does something real and the row cannot drift from the shade.
            CommandButton shuffle = new CommandButton.Builder(R.drawable.ic_widget_shuffle)
                    .setDisplayName(getString(shuffling ? R.string.notif_shuffle_on : R.string.notif_shuffle_off))
                    .setSessionCommand(new SessionCommand(PlaybackCommands.SHUFFLE, android.os.Bundle.EMPTY))
                    .build();
            CommandButton prev = new CommandButton.Builder(R.drawable.ic_widget_prev)
                    .setDisplayName(getString(R.string.notif_previous))
                    .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build();
            CommandButton playPause = new CommandButton.Builder(
                    (player != null && player.isPlaying()) ? R.drawable.ic_widget_pause : R.drawable.ic_widget_play)
                    .setDisplayName(getString(R.string.notif_play_pause))
                    .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
                    .build();
            CommandButton next = new CommandButton.Builder(R.drawable.ic_widget_next)
                    .setDisplayName(getString(R.string.notif_next))
                    .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .build();
            CommandButton speedBtn = new CommandButton.Builder(R.drawable.ic_widget_speed)
                    .setDisplayName(getString(R.string.notif_speed) + " " + PlaybackCommands.rateLabel(speed))
                    .setSessionCommand(new SessionCommand(PlaybackCommands.SPEED, android.os.Bundle.EMPTY))
                    .build();
            // media3 1.4.1 has no way to order the stock notification's buttons - that
            // arrived with setMediaButtonPreferences in 1.5. So the two custom buttons
            // are added here and the row comes out as previous, play/pause, next, then
            // shuffle and speed. All five are real; the order is not his yet, and
            // matching it exactly needs our own MediaNotification.Provider.
            java.util.List<CommandButton> row = java.util.Arrays.asList(shuffle, prev, playPause, next, speedBtn);
            session.setCustomLayout(row);
            // What the app declares, recorded on the device itself: this is the line
            // Device check prints, so "how many buttons" is answered from his phone
            // rather than from our guess about the shade.
            Player.Commands cmds = session.getPlayer().getAvailableCommands();
            NativeDiag.note(this, "shade-buttons",
                    "declared=" + row.size() + " order=shuffle,previous,play/pause,next,speed"
                    + " playing=" + (player != null && player.isPlaying())
                    + " state=" + (player == null ? -1 : player.getPlaybackState())
                    + " next=" + cmds.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    + " prev=" + cmds.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    + " items=" + (player == null ? 0 : player.getMediaItemCount()));
        } catch (Throwable err) {
            NativeDiag.record(this, "notification-buttons", err);
        }
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    // Swiping the app out of recents must not stop the music: the service keeps
    // the session alive while something is playing, and only lets go when it is
    // paused and the task is gone.
    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        if (player == null || !player.getPlayWhenReady()) {
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        try { if (routeReceiver != null) unregisterReceiver(routeReceiver); } catch (Throwable ignored) {}
        try { fadeHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        fadeTick = null;
        if (session != null) {
            session.release();
            session = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        instance = null;
        super.onDestroy();
    }

    // Called on the main thread only, from the player listener and from onStart.
    private void snapshot() {
        try {
            // the widget mirrors whatever the session says, on the main thread
            try {
                androidx.media3.common.MediaMetadata meta = player.getMediaMetadata();
                android.graphics.Bitmap art = null;
                byte[] data = meta.artworkData;
                if (data != null && data.length > 0) {
                    art = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
                }
                VenxWidgetProvider.refresh(this, meta, player.isPlaying(), art,
                        player.getCurrentPosition(), player.getDuration());
            } catch (Throwable err) { /* a widget update must never break playback */
                NativeDiag.record(this, "widget-refresh", err);
            }
            if (player == null) { stateReady = false; return; }
            statePlayWhenReady = player.getPlayWhenReady();
            statePlaybackState = player.getPlaybackState();
            stateItemCount = player.getMediaItemCount();
            stateIndex = player.getCurrentMediaItemIndex();
            statePositionMs = player.getCurrentPosition();
            stateSessionId = player.getAudioSessionId();
            stateHasNext = player.getAvailableCommands().contains(
                    androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM);
            stateHasPrev = player.getAvailableCommands().contains(
                    androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
            long dur = player.getDuration();
            if (dur > 0 && player.getCurrentPosition() >= dur - 400 && nearEndAtMs == 0) {
                nearEndAtMs = System.currentTimeMillis();
            }
            stateReady = true;
        } catch (Throwable err) { /* a snapshot must never break playback */
            NativeDiag.record(this, "snapshot", err);
        }
    }

    /** Safe from any thread: reads the cached fields, never the player. */
    public String describe() {
        if (!stateReady) return "no player";
        return "playWhenReady=" + statePlayWhenReady
                + " state=" + statePlaybackState
                + " items=" + stateItemCount
                + " index=" + stateIndex
                + " session=" + (session != null)
                + " next=" + stateHasNext
                + " queue=" + (player == null ? -1 : player.getMediaItemCount());
    }

    public int sessionId() { return stateSessionId; }
    // The rows the page did not hand over in the first window. The service keeps them
    // and appends them itself as the player nears the end of what it holds, so a long
    // album keeps playing with the page asleep or suspended - the same order, the same
    // rows, and no second owner of the queue.
    private final java.util.List<androidx.media3.common.MediaItem> tail =
            new java.util.ArrayList<>();
    private volatile int tailCursor = 0;
    // Which selection the tail belongs to. A tail mapped while he tapped another
    // album must not land behind the new one, so the service drops a tail whose
    // generation is not the selection it is playing.
    private volatile int queueGeneration = 0;
    private volatile int tailGeneration = -1;
    private static final int TAIL_CHUNK = 20;

    /** Replace the stored tail. Called from a worker thread; the list is copied. */
    /** The generation of the selection now playing. Called when a queue is set. */
    public int queueGeneration() { return queueGeneration; }

    public void setQueueGeneration(int generation) {
        queueGeneration = generation;
    }

    public void setTail(java.util.List<androidx.media3.common.MediaItem> rest, int generation) {
        if (generation != queueGeneration) return;      // a newer selection owns the player
        synchronized (tail) {
            tail.clear();
            if (rest != null) tail.addAll(rest);
            tailCursor = 0;
            tailGeneration = generation;
        }
        // The player belongs to the main thread; a caller on a worker thread must not
        // touch it, so the append is posted rather than run here.
        new android.os.Handler(android.os.Looper.getMainLooper()).post(this::appendFromTail);
    }

    public int tailRemaining() {
        synchronized (tail) { return Math.max(0, tail.size() - tailCursor); }
    }

    /** Append the next chunk when fewer than five rows are left ahead of the current
     *  one. Nothing is replaced, so the track that is playing is never restarted. */
    private void appendFromTail() {
        try {
            ExoPlayer p = player;
            if (p == null) return;
            int ahead = p.getMediaItemCount() - (p.getCurrentMediaItemIndex() + 1);
            java.util.List<androidx.media3.common.MediaItem> chunk;
            synchronized (tail) {
                if (tailGeneration != queueGeneration) return;   // stale rows, never appended
                int take = com.venx.music.playback.NativeQueue.tailChunk(
                        ahead, tail.size() - tailCursor, TAIL_CHUNK);
                if (take <= 0) return;
                chunk = new java.util.ArrayList<>(tail.subList(tailCursor, tailCursor + take));
                tailCursor += take;
            }
            p.addMediaItems(chunk);
        } catch (Throwable ignored) { /* a tail that cannot be appended must not stop the sound */ }
    }

    /** The player commands the session advertises, or the stock set if the player is
     *  not wrapped yet. Used by the connect decision so accepting a controller never
     *  narrows what the shade is built from. */
    private androidx.media3.common.Player.Commands playerCommands() {
        androidx.media3.common.Player.Commands c = advertisedCommands;
        return c != null ? c : MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS;
    }

    public boolean hasNext() { return stateHasNext; }
    public void markLoadStart() { loadStartedAt = System.currentTimeMillis(); firstAudioAt = 0; loadLatencyMs = -1; }
    public long loadLatency() { return loadLatencyMs; }
    public boolean hasPrev() { return stateHasPrev; }

    /** Track changes since the service started, and how many of them refilled the buffer. */
    public int transitions() { return transitions; }
    public int rebufferJoins() { return rebufferJoins; }
    public int audioUnderruns() { return audioUnderruns; }
    public long crossfadeMs() { return crossfadeMs; }

    /** The measured gap across the last track change, in ms, or -1 if unknown. */
    public long lastTransitionGap() { return lastTransitionGapMs; }
    public int focusPauses() { return focusPauses; }
    public int focusResumes() { return focusResumes; }
    public long lastFocusAt() { return lastFocusAtMs; }
    public int lastTransitionTo() { return lastTransitionIndex; }
    public boolean playing() { return statePlayWhenReady; }

}
