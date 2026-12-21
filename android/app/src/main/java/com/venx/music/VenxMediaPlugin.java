package com.venx.music;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.app.DownloadManager;
import android.os.Environment;

import androidx.core.content.ContextCompat;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.concurrent.TimeUnit;
import android.content.ComponentName;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The Android side of Venx: reads the device media library (no copies, no
 * broad storage access) and drives the ExoPlayer in MediaPlaybackService so
 * playback survives the app going to the background.
 */
@CapacitorPlugin(name = "VenxMedia")
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class VenxMediaPlugin extends Plugin {

    private static final int REQ_PERMISSIONS = 7101;
    private static final String MEDIA_URI = "content://media/external/audio/media/";

    private PluginCall permissionCall;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable ticker;
    private boolean lastShuffleReported = false;
    private double lastPosReported = -1;
    private double lastDurReported = -1;
    private boolean lastPlayingReported = true;
    /** Where the time went on the last play: from the tap, to the service, to sound. */
    private volatile long playTapAtMs = 0;
    private volatile long playServiceMs = -1;
    private String lastRepeatReported = "off";
    private boolean endedSent = false;
    private static String lastError = null;
    private Equalizer equalizer = null;
    private android.media.audiofx.LoudnessEnhancer loudness = null;
    private int loudnessSession = -1;
    private float baseVolume = 1f;
    private int equalizerSession = -1;
    // Which player each listener is on. A boolean said "attached" for the rest of the
    // process, so a service that restarted left the new player without a listener and
    // itemChanged stopped reaching the page. The closures also capture the player they
    // were attached to, so the identity has to be the instance, and the two listeners
    // need one each or the first would block the second.
    private boolean volumeUnknownTold = false;
    private ExoPlayer itemListenersOn = null;
    private ExoPlayer errorListenersOn = null;

    // This works only on media-library audio. The original is never edited.
    private static final long MAX_RINGTONE_BYTES = 100L * 1024 * 1024;

    private static void ringtoneResult(PluginCall call, String reason) {
        JSObject result = new JSObject();
        result.put("ok", reason == null);
        if (reason != null) result.put("reason", reason);
        call.resolve(result);
    }

    // The converter sites sit behind a browser check, so the page has to be a real
    // browser that really runs: an unattached WebView never gets past the challenge.
    // It is added underneath the app's own page, so it lays out and paints at full
    // size while he never sees a pixel of it, and it is torn down the moment the
    // file is caught or the wait runs out. Nothing in it is ever heard: it needs a
    // gesture before it may play, and its media elements are muted as it loads.
    private WebView downloadWeb;
    private final Handler downloadTimer = new Handler(Looper.getMainLooper());

    // Known ad and tracker hosts, matched by host name only. Nothing is blocked by
    // keyword: the converter's own scripts and the challenge that guards them must
    // keep working, or we would break the very page we are trying to use.
    private static final String[] AD_HOSTS = {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "amazon-adsystem.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com",
            "adsterra.com", "onclickads.net", "zedo.com", "revcontent.com", "mgid.com",
            "scorecardresearch.com", "quantserve.com", "criteo.com", "pubmatic.com",
            "rubiconproject.com", "sharethrough.com", "exoclick.com", "juicyads.com",
            "trafficjunky.net", "popcash.net", "clickadu.com", "hilltopads.net"
    };

    private static String jsString(String v) {
        if (v == null) return "''";
        return "'" + v.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "") + "'";
    }

    private static boolean isAdHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        for (String bad : AD_HOSTS) {
            if (h.equals(bad) || h.endsWith("." + bad)) return true;
        }
        return false;
    }

    private static android.webkit.WebResourceResponse blockedResponse() {
        return new android.webkit.WebResourceResponse("text/plain", "utf-8",
                new java.io.ByteArrayInputStream(new byte[0]));
    }

    private void destroyDownloadWeb() {
        WebView w = downloadWeb;
        downloadWeb = null;
        downloadTimer.removeCallbacksAndMessages(null);
        if (w == null) return;
        try {
            android.view.ViewParent parent = w.getParent();
            if (parent instanceof android.view.ViewGroup) ((android.view.ViewGroup) parent).removeView(w);
        } catch (Throwable ignored) {}
        try { w.stopLoading(); w.loadUrl("about:blank"); w.destroy(); } catch (Throwable ignored) {}
    }

    @PluginMethod
    public void fetchAudio(PluginCall call) {
        try {
        final String pageUrl = call.getString("pageUrl");
        final String name = call.getString("name", "track");
        final int timeoutMs = call.getInt("timeoutMs", 45000);
        if (pageUrl == null || pageUrl.isEmpty()) {
            JSObject r = new JSObject(); r.put("ok", false); r.put("error", "no url"); call.resolve(r); return;
        }
        onMain(() -> {
            final java.util.concurrent.atomic.AtomicBoolean settled = new java.util.concurrent.atomic.AtomicBoolean(false);
            try {
                destroyDownloadWeb();
                final WebView web = new WebView(getContext());
                downloadWeb = web;
                WebSettings st = web.getSettings();
                st.setJavaScriptEnabled(true);
                st.setDomStorageEnabled(true);
                st.setMediaPlaybackRequiresUserGesture(true);
                web.setSoundEffectsEnabled(false);
                final String safe = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
                st.setSupportMultipleWindows(false);
                web.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, android.os.Message resultMsg) {
                        // their popups and ad tabs are not part of this and never open
                        return false;
                    }
                });
                final String videoUrl = call.getString("videoUrl", "");
                web.setWebViewClient(new WebViewClient() {
                    @Override
                    public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest req) {
                        try {
                            if (isAdHost(req.getUrl().getHost())) return blockedResponse();
                        } catch (Throwable ignored) {}
                        return null;
                    }

                    @Override
                    public void onPageFinished(WebView v, String url) {
                        try {
                            v.evaluateJavascript("(function(){var m=function(){try{document.querySelectorAll('video,audio').forEach(function(e){e.muted=true;try{e.pause();}catch(x){}});}catch(x){}};m();setInterval(m,1500);})()", null);
                        } catch (Throwable ignored) {}
                        // some of these pages wait for a tap on their own download control;
                        // one bounded attempt, only on something that reads like one
                        final String tap = "(function(){var v=" + jsString(videoUrl) + ";"
                                + "var ins=Array.prototype.slice.call(document.querySelectorAll('input[type=text],input[type=url],input[type=search],input:not([type])'));"
                                + "for(var i=0;i<ins.length;i++){var el=ins[i];if(el.getBoundingClientRect().width>0){el.focus();el.value=v;el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));break;}}"
                                + "var re=/(convert|download|start|تحميل|تحويل|تنزيل|mp3)/i;var els=Array.prototype.slice.call(document.querySelectorAll('a,button,[role=button],input[type=submit]'));"
                                + "for(var j=0;j<els.length;j++){var e=els[j];var s=(e.innerText||e.value||e.textContent||'').trim();if(s&&s.length<40&&re.test(s)){var r=e.getBoundingClientRect();if(r.width>0&&r.height>0){try{e.click();}catch(x){}return 'tap';}}}return 'none';})()";
                        downloadTimer.postDelayed(() -> { try { v.evaluateJavascript(tap, null); } catch (Throwable ignored) {} }, 6000);
                        downloadTimer.postDelayed(() -> { try { v.evaluateJavascript(tap, null); } catch (Throwable ignored) {} }, 15000);
                    }
                });
                web.setDownloadListener((url, ua, cd, mime, len) -> {
                    try {
                        String cookies = CookieManager.getInstance().getCookie(url);
                        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                        if (cookies != null) req.addRequestHeader("Cookie", cookies);
                        if (ua != null) req.addRequestHeader("User-Agent", ua);
                        if (mime != null) req.setMimeType(mime);
                        req.setTitle(safe);
                        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN);
                        req.setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "Venx/" + safe + ".mp3");
                        DownloadManager dm = (DownloadManager) getContext().getSystemService(Context.DOWNLOAD_SERVICE);
                        long id = dm.enqueue(req);
                        if (settled.compareAndSet(false, true)) {
                            JSObject r = new JSObject(); r.put("ok", true); r.put("id", String.valueOf(id)); r.put("name", safe);
                            call.resolve(r);
                        }
                        // the request is already the system's; give the page a moment, then go
                        downloadTimer.postDelayed(this::destroyDownloadWeb, 2500);
                    } catch (Throwable e) {
                        if (settled.compareAndSet(false, true)) {
                            JSObject r = new JSObject(); r.put("ok", false); r.put("error", String.valueOf(e.getMessage()));
                            call.resolve(r);
                        }
                        destroyDownloadWeb();
                    }
                });
                // under the app's own page: full size, fully rendered, never on his screen
                android.app.Activity act = getActivity();
                android.view.ViewGroup root = act.findViewById(android.R.id.content);
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
                root.addView(web, 0, lp);
                downloadTimer.postDelayed(() -> {
                    if (settled.compareAndSet(false, true)) {
                        JSObject r = new JSObject(); r.put("ok", false); r.put("error", "timeout");
                        call.resolve(r);
                        destroyDownloadWeb();
                    }
                }, timeoutMs);
                web.loadUrl(pageUrl);
            } catch (Throwable e) {
                if (settled.compareAndSet(false, true)) {
                    JSObject r = new JSObject(); r.put("ok", false); r.put("error", String.valueOf(e.getMessage()));
                    call.resolve(r);
                }
                destroyDownloadWeb();
            }
        });
        } catch (Throwable vxErr) { fail(call, "fetchAudio", vxErr); }
    }

    // The converter sites refuse the app's own WebView, but they are built for a
    // browser he is already signed into and already using by hand. So the app hands
    // the page over with the video already in it: one tap, no copy, no paste, and the
    // challenge is solved by the browser that is allowed to solve it.
    // After a shared file is safely in the library, the copy the browser left in
    // Downloads is only clutter. This removes exactly the handle that came in through
    // the share - never a path, never a folder - and only when the web layer asks,
    // which it does after a successful import. A refusal here is not an error: the
    // song is already in the library and that is the part that matters.
    @PluginMethod
    public void removeSharedSource(PluginCall call) {
        try {
        final String uri = call.getString("uri");
        JSObject r = new JSObject();
        if (uri == null || !uri.startsWith("content:")) { r.put("ok", false); r.put("reason", "not-shared"); call.resolve(r); return; }
        try {
            int n = getContext().getContentResolver().delete(Uri.parse(uri), null, null);
            r.put("ok", n > 0);
            r.put("removed", n);
        } catch (Throwable e) {
            r.put("ok", false);
            r.put("error", String.valueOf(e.getMessage()));
        }
        call.resolve(r);
        } catch (Throwable vxErr) { fail(call, "removeSharedSource", vxErr); }
    }

    @PluginMethod
    public void openExternal(PluginCall call) {
        try {
        final String url = call.getString("url");
        JSObject r = new JSObject();
        if (url == null || url.isEmpty()) { r.put("ok", false); r.put("error", "no url"); call.resolve(r); return; }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(view);
            r.put("ok", true);
        } catch (Throwable e) {
            r.put("ok", false);
            r.put("error", String.valueOf(e.getMessage()));
        }
        call.resolve(r);
        } catch (Throwable vxErr) { fail(call, "openExternal", vxErr); }
    }

    @PluginMethod
    public void audioStatus(PluginCall call) {
        try {
        String id = call.getString("id");
        JSObject r = new JSObject();
        try {
            DownloadManager dm = (DownloadManager) getContext().getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Query q = new DownloadManager.Query().setFilterById(Long.parseLong(id));
            Cursor c = dm.query(q);
            String state = "running";
            String path = null;
            if (c != null && c.moveToFirst()) {
                int s = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                path = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                if (s == DownloadManager.STATUS_SUCCESSFUL) state = "done";
                else if (s == DownloadManager.STATUS_FAILED) { state = "failed"; r.put("reason", reason); }
                c.close();
            }
            r.put("state", state);
            if (path != null) r.put("path", path);
        } catch (Throwable e) {
            r.put("state", "failed");
            r.put("error", String.valueOf(e.getMessage()));
        }
        call.resolve(r);
        } catch (Throwable vxErr) { fail(call, "audioStatus", vxErr); }
    }

    @PluginMethod
    public void ringtoneAccess(PluginCall call) {
        try {
        if (Build.VERSION.SDK_INT < 29) { ringtoneResult(call, "unsupported"); return; }
        ringtoneResult(call, android.provider.Settings.System.canWrite(getContext()) ? null : "permission");
        } catch (Throwable vxErr) { fail(call, "ringtoneAccess", vxErr); }
    }

    @PluginMethod
    public void openRingtoneAccess(PluginCall call) {
        try {
        if (Build.VERSION.SDK_INT < 29) { ringtoneResult(call, "unsupported"); return; }
        onMain(() -> {
            try {
                getActivity().startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.fromParts("package", getContext().getPackageName(), null)));
                ringtoneResult(call, null);
            } catch (Exception e) { ringtoneResult(call, "settings"); }
        });
        } catch (Throwable vxErr) { fail(call, "openRingtoneAccess", vxErr); }
    }

    private static String ringtoneExtension(String mime) {
        if (mime == null) return null;
        switch (mime) {
            case "audio/mpeg": case "audio/mp3": return ".mp3";
            case "audio/mp4": case "audio/m4a": case "audio/x-m4a": return ".m4a";
            case "audio/ogg": case "application/ogg": return ".ogg";
            case "audio/wav": case "audio/x-wav": return ".wav";
            case "audio/flac": case "audio/x-flac": return ".flac";
            case "audio/aac": return ".aac";
            default: return null;
        }
    }

    @PluginMethod
    public synchronized void setTrackRingtone(PluginCall call) {
        try {
        if (Build.VERSION.SDK_INT < 29) { ringtoneResult(call, "unsupported"); return; }
        Context context = getContext();
        if (!android.provider.Settings.System.canWrite(context)) { ringtoneResult(call, "permission"); return; }
        long id;
        try { id = Long.parseLong(call.getString("id", "")); }
        catch (NumberFormatException e) { ringtoneResult(call, "source"); return; }
        if (id <= 0) { ringtoneResult(call, "source"); return; }

        ContentResolver resolver = context.getContentResolver();
        Uri source = Uri.parse(MEDIA_URI + id);
        Uri created = null;
        String reason = "save";
        boolean set = false;
        int type = android.media.RingtoneManager.TYPE_RINGTONE;
        android.content.SharedPreferences history = context.getSharedPreferences("venx_ringtone", Context.MODE_PRIVATE);
        try {
            String mime;
            String name;
            long size;
            try (Cursor cursor = resolver.query(source, new String[]{MediaStore.Audio.Media.MIME_TYPE,
                    MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.SIZE}, null, null, null)) {
                if (cursor == null || !cursor.moveToFirst()) { ringtoneResult(call, "source"); return; }
                mime = cursor.getString(0);
                name = cursor.getString(1);
                size = cursor.getLong(2);
            }
            String extension = ringtoneExtension(mime);
            if (extension == null) { ringtoneResult(call, "format"); return; }
            if (size > MAX_RINGTONE_BYTES) { ringtoneResult(call, "size"); return; }
            // If the requested track is already set, do not create another copy.
            Uri existing = android.media.RingtoneManager.getActualDefaultRingtoneUri(context, type);
            if (existing != null && existing.toString().equals(history.getString("uri", ""))
                    && source.toString().equals(history.getString("source", ""))) {
                ringtoneResult(call, null);
                return;
            }
            String title = call.getString("title", "").trim();
            if (title.isEmpty()) title = name == null ? "Venx ringtone" : name.replaceFirst("\\.[^.]+$", "");
            if (title.length() > 100) title = title.substring(0, 100);
            String filename = title.replaceAll("[^\\p{L}\\p{N} ._-]", "_").trim();
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, (filename.isEmpty() ? "Venx ringtone" : filename) + extension);
            values.put(MediaStore.Audio.Media.TITLE, title);
            values.put(MediaStore.Audio.Media.MIME_TYPE, mime);
            values.put(MediaStore.Audio.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_RINGTONES + "/Venx");
            values.put(MediaStore.Audio.Media.IS_RINGTONE, true);
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);
            created = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
            if (created == null) throw new java.io.IOException();
            try (java.io.InputStream in = resolver.openInputStream(source);
                 java.io.OutputStream out = resolver.openOutputStream(created, "w")) {
                if (in == null || out == null) throw new java.io.IOException();
                byte[] buffer = new byte[64 * 1024];
                long copied = 0;
                for (int n; (n = in.read(buffer)) != -1;) {
                    copied += n;
                    if (copied > MAX_RINGTONE_BYTES) { reason = "size"; throw new java.io.IOException(); }
                    out.write(buffer, 0, n);
                }
                if (copied == 0) throw new java.io.IOException();
            }
            values.clear();
            values.put(MediaStore.Audio.Media.IS_PENDING, 0);
            if (resolver.update(created, values, null, null) != 1) throw new java.io.IOException();
            reason = "unconfirmed";
            android.media.RingtoneManager.setActualDefaultRingtoneUri(context, type, created);
            Uri actual = android.media.RingtoneManager.getActualDefaultRingtoneUri(context, type);
            set = sameMediaUri(resolver, created, actual);
            if (set) history.edit().putString("uri", actual.toString()).putString("source", source.toString()).apply();
            else reason = "unconfirmed";
        } catch (SecurityException e) {
            if (!"unconfirmed".equals(reason)) reason = android.provider.Settings.System.canWrite(context) ? "source" : "permission";
        } catch (Exception e) {
            // Do not expose provider details or file names to the UI.
        } finally {
            if (!set && created != null) {
                // Avoid deleting a copy Android might already be using when
                // readback fails or the manufacturer returns a different URI.
                if (!"unconfirmed".equals(reason)) {
                    try { resolver.delete(created, null, null); } catch (Exception ignored) {}
                }
            }
        }
        ringtoneResult(call, set ? null : reason);
        } catch (Throwable vxErr) { fail(call, "setTrackRingtone", vxErr); }
    }

    private static boolean sameMediaUri(ContentResolver resolver, Uri expected, Uri actual) {
        if (actual == null) return false;
        if (expected.equals(actual)) return true;
        Uri left = resolver.uncanonicalize(expected);
        Uri right = resolver.uncanonicalize(actual);
        return (left == null ? expected : left).equals(right == null ? actual : right);
    }

    // ---------------- permissions ----------------

    private String audioPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(getContext(), audioPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    @PluginMethod
    public void hasPermission(PluginCall call) {
        try {
        JSObject ret = new JSObject();
        ret.put("granted", hasAudioPermission());
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "hasPermission", vxErr); }
    }

    @PluginMethod
    public void requestPermission(PluginCall call) {
        try {
        if (hasAudioPermission()) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
            return;
        }
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        // Once the system has been told no twice it stops showing the dialog: the call
        // returns denied without anything appearing, so the button looks dead. In that
        // state the only thing that can grant the permission is the app's own settings
        // page, so say so instead of asking again into the void.
        if (askedBefore() && !shouldShowRationale()) {
            JSObject ret = new JSObject();
            ret.put("ok", false);
            ret.put("blocked", true);
            ret.put("message", "Venx needs access to your audio files to build the library. Android will not ask again, so this opens the app's settings page where you can allow it.");
            call.resolve(ret);
            return;
        }
        permissionCall = call;
        markAsked();
        List<String> perms = new ArrayList<>();
        perms.add(audioPermission());
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        getActivity().requestPermissions(perms.toArray(new String[0]), REQ_PERMISSIONS);
        } catch (Throwable vxErr) { fail(call, "requestPermission", vxErr); }
    }

    // ---------------- the permission that can no longer be asked for ----------------

    private static final String PERM_PREFS = "venx_permission";
    private static final String PERM_ASKED = "asked_media_once";

    private android.content.SharedPreferences permPrefs() {
        return getContext().getSharedPreferences(PERM_PREFS, Context.MODE_PRIVATE);
    }

    private boolean askedBefore() {
        return permPrefs().getBoolean(PERM_ASKED, false);
    }

    private void markAsked() {
        permPrefs().edit().putBoolean(PERM_ASKED, true).apply();
    }

    private boolean shouldShowRationale() {
        if (getActivity() == null) return false;
        return androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(getActivity(), audioPermission());
    }

    @PluginMethod
    public void openAppSettings(PluginCall call) {
        try {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.fromParts("package", getContext().getPackageName(), null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()), e);
        }
        } catch (Throwable vxErr) { fail(call, "openAppSettings", vxErr); }
    }

    @Override
    protected void handleRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == 4711 && pendingBt != null) {
            boolean ok = grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            JSObject bt = new JSObject();
            bt.put("granted", ok);
            pendingBt.resolve(bt);
            pendingBt = null;
            return;
        }
        if (requestCode != REQ_PERMISSIONS || permissionCall == null) return;
        JSObject ret = new JSObject();
        boolean granted = hasAudioPermission();
        ret.put("ok", granted);
        if (!granted) {
            ret.put("message", "Venx needs access to your audio files to build the library. Nothing leaves the device.");
        }
        permissionCall.resolve(ret);
        permissionCall = null;
    }

    // ---------------- library scan ----------------

    @PluginMethod
    public void scan(PluginCall call) {
        try {
        if (!hasAudioPermission()) {
            JSObject ret = new JSObject();
            ret.put("tracks", new JSArray());
            ret.put("needsPermission", true);
            call.resolve(ret);
            return;
        }
        final PluginCall pending = call;
        // The query can take seconds on a big library; never on the UI thread.
        new Thread(new Runnable() {
            @Override
            public void run() {
                JSArray out = new JSArray();
                int seen = 0;
                String error = null;
                ContentResolver cr = getContext().getContentResolver();
                String[] projection = new String[]{
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.ALBUM,
                        MediaStore.Audio.Media.ALBUM_ARTIST,
                        MediaStore.Audio.Media.ALBUM_ID,
                        MediaStore.Audio.Media.DURATION,
                        MediaStore.Audio.Media.SIZE,
                        MediaStore.Audio.Media.TRACK,
                        MediaStore.Audio.Media.YEAR,
                        MediaStore.Audio.Media.DATA,
                        MediaStore.Audio.Media.DISPLAY_NAME,
                        MediaStore.Audio.Media.DATE_MODIFIED,
                        MediaStore.Audio.Media.MIME_TYPE,
                };
                // No IS_MUSIC filter: Android's own flag hides plenty of real
                // files (no album tag, unusual folders). Take everything the
                // media database knows about and filter by duration below.
                String selection = MediaStore.Audio.Media.DURATION + " > 10000";
                Cursor c = null;
                try {
                    c = cr.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null,
                            MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
                    if (c != null) {
                        int idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                        int titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                        int artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                        int albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
                        int albumArtistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ARTIST);
                        int albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);
                        int durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                        int sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);
                        int trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK);
                        int yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR);
                        int dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
                        int nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
                        int modCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED);
                        int mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE);
                        while (c.moveToNext()) {
                            seen++;
                            JSObject t = new JSObject();
                            long id = c.getLong(idCol);
                            t.put("id", id);
                            t.put("uri", MEDIA_URI + id);
                            t.put("title", c.getString(titleCol));
                            t.put("artist", c.getString(artistCol));
                            t.put("album", c.getString(albumCol));
                            t.put("albumArtist", c.getString(albumArtistCol));
                            t.put("albumId", c.getLong(albumIdCol));
                            t.put("duration", c.getLong(durCol));
                            t.put("size", c.getLong(sizeCol));
                            t.put("track", c.getInt(trackCol) % 1000);
                            t.put("year", c.getString(yearCol));
                            t.put("mtime", c.getLong(modCol) * 1000L);
                            t.put("mime", c.getString(mimeCol));
                            String path = c.getString(dataCol);
                            t.put("path", path);
                            t.put("folder", folderOf(path));
                            t.put("name", c.getString(nameCol));
                            out.put(t);
                        }
                    }
                } catch (Exception e) {
                    error = e.getClass().getSimpleName() + ": " + e.getMessage();
                } finally {
                    if (c != null) c.close();
                }
                JSObject ret = new JSObject();
                ret.put("tracks", out);
                ret.put("scanned", seen);
                if (error != null) ret.put("error", error);
                pending.resolve(ret);
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "scan", vxErr); }
    }

    @PluginMethod
    public void diagnostics(PluginCall call) {
        try {
        JSObject ret = new JSObject();
        ret.put("sdk", Build.VERSION.SDK_INT);
        ret.put("permission", hasAudioPermission());
        ret.put("permissionName", audioPermission());
        ret.put("serviceAlive", MediaPlaybackService.get() != null);
        ret.put("serviceError", MediaPlaybackService.creationError);
        ret.put("lastError", lastError);
        // what the home-screen widget has actually done: its last tap and its
        // last rebuild. A frozen card and a working one look identical otherwise.
        ret.put("widget", WidgetDiag.summary(getContext()));
        // the failures that used to happen in silence: a cover that would not
        // decode, a resume position that would not save, a timer that was ignored
        ret.put("native", NativeDiag.summary(getContext()));
        // notes are not failures: the shade row, which buttons the player offers. Their
        // own field, so a count of this line can never read as a count of faults.
        ret.put("nativeNotes", NativeDiag.notesSummary(getContext()));
        // what the media session itself thinks: this is the row that says whether
        // the phone has a notification to show at all
        MediaPlaybackService svc = MediaPlaybackService.get();
        ret.put("session", svc == null ? "no service" : svc.describe());
        ret.put("playerState", svc == null ? "no service" : svc.playerState());
        // The selection the phone is holding. The page takes the larger of this and its
        // own at boot, so a page that lost its storage cannot fall behind and spend a
        // selection per track catching up.
        ret.put("queueGeneration", svc == null ? 0 : svc.queueGeneration());
        ret.put("loadLatencyMs", svc == null ? -1 : svc.loadLatency());
        // the play path, split: tap to service up, service up to first sound
        ret.put("playServiceMs", playServiceMs);
        ret.put("playTotalMs", (playServiceMs >= 0 && svc != null && svc.loadLatency() >= 0)
                ? playServiceMs + svc.loadLatency() : -1);
        ret.put("hasNext", svc != null && svc.hasNext());
        ret.put("hasPrev", svc != null && svc.hasPrev());
        ret.put("transitionGapMs", svc == null ? -1 : svc.lastTransitionGap());
        // the join, counted: changes, how many refilled the buffer, and how many
        // times the audio track ran dry
        ret.put("transitions", svc == null ? 0 : svc.transitions());
        ret.put("rebufferJoins", svc == null ? 0 : svc.rebufferJoins());
        ret.put("audioUnderruns", svc == null ? 0 : svc.audioUnderruns());
        ret.put("crossfadeMs", svc == null ? 0 : svc.crossfadeMs());
        ret.put("transitionTo", svc == null ? -1 : svc.lastTransitionTo());
        ret.put("focusPauses", svc == null ? 0 : svc.focusPauses());
        ret.put("focusResumes", svc == null ? 0 : svc.focusResumes());
        ret.put("lastFocusAtMs", svc == null ? 0 : svc.lastFocusAt());
        // Facts the phone itself can confirm, so nobody has to be asked to look.
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
            boolean posted = false;
            if (nm != null) {
                for (android.service.notification.StatusBarNotification sbn : nm.getActiveNotifications()) {
                    if (sbn.getId() == 1041) { posted = true; break; }
                }
            }
            ret.put("notificationPosted", posted);
        } catch (Throwable e) {
            ret.put("notificationPosted", "unknown");
        }
        try {
            boolean allowed = Build.VERSION.SDK_INT < 33
                    || ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
            ret.put("notificationsAllowed", allowed);
        } catch (Throwable e) {
            ret.put("notificationsAllowed", "unknown");
        }
        try {
            android.media.AudioManager am =
                    (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            ret.put("musicActive", am != null && am.isMusicActive());
        } catch (Throwable e) {
            ret.put("musicActive", "unknown");
        }
        try {
            ContentResolver cr = getContext().getContentResolver();
            Cursor c = cr.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID}, null, null, null);
            ret.put("mediaRows", c == null ? -1 : c.getCount());
            if (c != null) c.close();
        } catch (Exception e) {
            ret.put("mediaRows", -1);
            ret.put("mediaError", String.valueOf(e.getMessage()));
        }
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "diagnostics", vxErr); }
    }

    private String folderOf(String path) {
        if (path == null) return "";
        int i = path.lastIndexOf('/');
        return i > 0 ? path.substring(0, i) : "";
    }

    // Covers are held as data URLs, so an entry is hundreds of kilobytes: a plain
    // HashMap kept every cover he ever scrolled past until the process died. This is
    // an LRU with a ceiling - the least recently asked for cover goes first.
    private static final int ART_CACHE_MAX = 120;
    private static final java.util.LinkedHashMap<String, String> ART_CACHE =
            new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
                    return size() > ART_CACHE_MAX;
                }
            };

    @PluginMethod
    public void getArtwork(PluginCall call) {
        try {
        String albumId = call.getString("albumId");
        String trackId = call.getString("trackId");
        String key = (trackId != null ? trackId : "") + "/" + (albumId != null ? albumId : "");
        JSObject ret = new JSObject();
        if (ART_CACHE.containsKey(key)) {
            ret.put("dataUrl", ART_CACHE.get(key));
            call.resolve(ret);
            return;
        }
        try {
            byte[] art = null;
            if (trackId != null) art = embeddedArt(Uri.parse(MEDIA_URI + trackId));
            if (art == null && albumId != null && albumId.length() > 0) {
                Uri albumUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"), Long.parseLong(albumId));
                art = embeddedArt(albumUri);
            }
            if (art != null) {
                // Never decode a full-size scan into memory: a 4000px cover is
                // 64MB as a bitmap and that is an OOM on a phone.
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(art, 0, art.length, bounds);
                int sample = 1;
                int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
                while (maxSide / sample > 640) sample *= 2;

                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                Bitmap bmp = BitmapFactory.decodeByteArray(art, 0, art.length, opts);
                if (bmp != null) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, bos);
                    bmp.recycle();
                    String dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
                    ART_CACHE.put(key, dataUrl);
                    ret.put("dataUrl", dataUrl);
                }
            }
        } catch (Throwable err) {
            NativeDiag.record(getContext(), "artwork-encode", err);
        }
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "getArtwork", vxErr); }
    }

    private byte[] embeddedArt(Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(getContext(), uri);
            return r.getEmbeddedPicture();
        } catch (Throwable e) {
            return null;
        } finally {
            try { r.release(); } catch (Throwable ignored) {}
        }
    }

    // ---------------- playback ----------------
    // Capacitor runs plugin methods on its own "CapacitorPlugins" thread.
    // ExoPlayer is single-threaded and throws IllegalStateException if it is
    // touched from anywhere but the main thread, so every call that reaches the
    // player is posted to the main looper. One helper, used everywhere.

    /** A method that throws must answer, not kill the process. Capacitor rethrows
     *  anything a plugin method lets escape on its own thread, which is a closed app
     *  with nothing to read. The name and the first frames go to the device check, and
     *  the page gets a rejection it can show. */
    private void fail(PluginCall call, String method, Throwable error) {
        String what = error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage());
        try { NativeDiag.note(getContext(), "plugin", method + " " + what + " " + CrashLog.framesOf(error)); }
        catch (Throwable ignored) { /* recording must not fail the call twice */ }
        lastError = method + ": " + what;
        try { call.reject(method + ": " + what); } catch (Throwable ignored) { /* already answered */ }
    }

    private void onMain(Runnable work) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            work.run();
        } else {
            handler.post(work);
        }
    }



    // When ExoPlayer moves to another item on its own (the track ended, or the
    // notification's next was pressed), the web layer has to hear about it or
    // its idea of the current track drifts from what is playing.
    private void attachItemListener(ExoPlayer p) {
        if (p == null || itemListenersOn == p) return;
        itemListenersOn = p;
        p.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(androidx.media3.common.MediaItem item, int reason) {
                JSObject ev = new JSObject();
                ev.put("index", p.getCurrentMediaItemIndex());
                ev.put("reason", reason);
                notifyListeners("itemChanged", ev);
            }
        });
    }

    private ExoPlayer player() {
        MediaPlaybackService svc = MediaPlaybackService.get();
        return svc == null ? null : svc.player();
    }

    // A MediaController is how the service is meant to be started: connecting to
    // the session brings the service up and keeps the session (and therefore the
    // notification) alive, instead of starting the service and hoping a player
    // appears before the timeout.
    private MediaController controller = null;
    private ListenableFuture<MediaController> controllerFuture = null;

    /** One construction, guarded: the plugin thread and the warm path both ask for a
     *  controller, and building two left the first one connected and never released. */
    private synchronized ListenableFuture<MediaController> controllerFutureLocked() {
        if (controllerFuture == null || controllerFuture.isCancelled()) {
            Context ctx = getContext();
            SessionToken token = new SessionToken(ctx, new ComponentName(ctx, MediaPlaybackService.class));
            controllerFuture = new MediaController.Builder(ctx, token).buildAsync();
        }
        return controllerFuture;
    }

    private MediaController controllerBlocking(long ms) {
        if (controller != null && controller.isConnected()) return controller;
        try {
            controller = controllerFutureLocked().get(ms, TimeUnit.MILLISECONDS);
            return controller;
        } catch (Throwable e) {
            lastError = "controller: " + e;
            synchronized (this) { controllerFuture = null; }   // a failed future is not reused
            return null;
        }
    }

    /** Brings the session up ahead of the first tap. Called when the plugin loads,
     *  so a cold process is connecting while the page paints its shell instead of
     *  during the tap. Resolves at once; the connect finishes in the background. */
    private void warmSession() {
        try {
            Context ctx = getContext();
            try { ctx.startService(new Intent(ctx, MediaPlaybackService.class)); } catch (Throwable ignored) {}
            if (controller == null || !controller.isConnected()) {
                final ListenableFuture<MediaController> f = controllerFutureLocked();
                f.addListener(() -> {
                    try { controller = f.get(); } catch (Throwable ignored) { /* the tap retries */ }
                }, androidx.core.content.ContextCompat.getMainExecutor(ctx));
            }
        } catch (Throwable e) {
            lastError = "warm: " + e;
        }
    }

    /** Android picks its own strings - the notification, the widget labels, the
     *  permission prompts - by the phone's language, not the app's. This makes them
     *  follow the app, so an Arabic app on an English phone is not half English. */
    @PluginMethod
    public void setAppLocale(PluginCall call) {
        try {
        final String tag = call.getString("tag", "ar");
        // the widget has to know which way the app reads, and it is drawn with the
        // process dead, so the choice is written where the provider can find it
        try {
            getContext().getSharedPreferences("venx_prefs", android.content.Context.MODE_PRIVATE)
                    .edit().putString("appLang", tag == null ? "ar" : tag).apply();
            com.venx.music.VenxWidgetProvider.refreshAll(getContext());
        } catch (Throwable ignored) {}
        onMain(() -> {
            try {
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                        androidx.core.os.LocaleListCompat.forLanguageTags(tag == null ? "ar" : tag));
            } catch (Throwable e) {
                lastError = "locale: " + e;
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "setAppLocale", vxErr); }
    }

    @PluginMethod
    public void warmService(PluginCall call) {
        try {
        warmSession();
        call.resolve();
        } catch (Throwable vxErr) { fail(call, "warmService", vxErr); }
    }

    private boolean ensureService() {
        if (controllerBlocking(1500) != null) {
            // A controller only *binds*. A bound service can be torn down the
            // moment the last client goes away, which is exactly what happens
            // when the screen locks and the WebView lets go. Starting it as well
            // makes it a started service, which is what survives in the
            // background; Media3 then promotes it to foreground when playback
            // begins and posts the media notification.
            try {
                Context ctx = getContext();
                ctx.startService(new Intent(ctx, MediaPlaybackService.class));
            } catch (Throwable e) {
                lastError = "startService: " + e;
            }
            return true;
        }
        // Never call player() from this thread: the service being alive is the
        // only thing this method needs to know.
        if (MediaPlaybackService.get() != null) return true;
        Context ctx = getContext();
        try {
            ctx.startService(new Intent(ctx, MediaPlaybackService.class));
        } catch (Throwable e) {
            lastError = "startService: " + e;
            return false;
        }
        long deadline = System.currentTimeMillis() + 800;
        while (MediaPlaybackService.get() == null && System.currentTimeMillis() < deadline) {
            try { Thread.sleep(20); } catch (InterruptedException ignored) {}
        }
        return MediaPlaybackService.get() != null;
    }

    /** Puts the cover on the track that is already playing. The load path does not
     *  wait for artwork any more: the sound starts, the cover follows. */
    @PluginMethod
    public void setArt(PluginCall call) {
        try {
        final String artUrl = call.getString("artUrl");
        if (artUrl == null || !artUrl.startsWith("data:image")) { call.resolve(); return; }
        final byte[] bytes;
        try {
            int comma = artUrl.indexOf(',');
            bytes = Base64.decode(artUrl.substring(comma + 1), Base64.DEFAULT);
        } catch (Throwable e) {
            call.reject("bad artwork");
            return;
        }
        onMain(() -> {
            try {
                ExoPlayer p = player();
                MediaItem cur = p == null ? null : p.getCurrentMediaItem();
                if (cur != null) {
                    long before = p.getCurrentPosition();
                    MediaMetadata md = cur.mediaMetadata.buildUpon()
                            .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build();
                    p.replaceMediaItem(p.getCurrentMediaItemIndex(),
                            cur.buildUpon().setMediaMetadata(md).build());
                    // a metadata swap must never move the playhead
                    if (Math.abs(p.getCurrentPosition() - before) > 1000) p.seekTo(before);
                }
            } catch (Throwable e) {
                NativeDiag.record(getContext(), "artwork-after-load", e);
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "setArt", vxErr); }
    }

    @PluginMethod
    public void load(PluginCall call) {
        try {
        final JSObject ret = new JSObject();
        // The page stamps the moment the finger landed. Everything after it is timed
        // against that, so "press play, wait three seconds" can be split into the part
        // before the service exists and the part inside it.
        Double t0 = call.getDouble("t0", 0d);
        final int gen = call.getInt("gen", 0);
        playTapAtMs = (t0 != null && t0 > 0) ? t0.longValue() : System.currentTimeMillis();
        playServiceMs = -1;
        try { MediaPlaybackService svc0 = MediaPlaybackService.get(); if (svc0 != null) svc0.markLoadStart(); } catch (Throwable ignored) {}
        // The controller wait is the only thing in this method that can take seconds,
        // and this one thread serves every plugin call in the app: a cold tap used to
        // hold the next tap, the widget's calls and everything else behind it. Wait for
        // the session on a worker, then come back here for the rest.
        new Thread(() -> {
            boolean started = ensureService();
            try {
                MediaPlaybackService svcGen = MediaPlaybackService.get();
                // Same rule on the single-load path: an older load cannot pull the
                // generation back, and cannot clear a newer selection's tail.
                if (svcGen != null && gen >= svcGen.queueGeneration()) {
                    svcGen.setQueueGeneration(gen);
                    svcGen.setTail(new java.util.ArrayList<>(), gen);
                }
            } catch (Throwable ignored) {}
            long delta = System.currentTimeMillis() - playTapAtMs;
            // A duration, or nothing: a stamp from another clock (the page used to send
            // milliseconds since it loaded) would otherwise be reported as the age of the
            // epoch dressed up as a start time.
            playServiceMs = (delta >= 0 && delta < 60000) ? delta : -1;
            if (!started) {
                ret.put("error", "service");
                ret.put("message", lastError != null ? lastError
                        : (MediaPlaybackService.creationError != null ? MediaPlaybackService.creationError
                        : "player service did not start"));
                call.resolve(ret);
                return;
            }
            loadRest(call, ret);
        }, "venx-load").start();
        } catch (Throwable vxErr) { fail(call, "load", vxErr); }
    }

    /** The rest of a load, once the session is up. Never waits on the session here. */
    private void loadRest(PluginCall call, JSObject ret) {
        final String uri = call.getString("uri");
        final String title = call.getString("title", "");
        final String artist = call.getString("artist", "");
        final String album = call.getString("album", "");
        final String artUrl = call.getString("artUrl");
        final double position = call.getDouble("position", 0d);
        if (uri == null) {
            ret.put("error", "uri");
            call.resolve(ret);
            return;
        }
        // Decoding a cover is real work and it used to happen on the main looper at the
        // exact moment the tap was waiting for the player. Do it here, on the bridge
        // thread, and hand the main looper finished bytes.
        final byte[] artBytes;
        if (artUrl != null && artUrl.startsWith("data:image")) {
            byte[] b = null;
            try {
                int comma = artUrl.indexOf(',');
                if (comma > 0) b = Base64.decode(artUrl.substring(comma + 1), Base64.DEFAULT);
            } catch (Throwable err) {
                NativeDiag.record(getContext(), "artwork-into-metadata", err);
            }
            artBytes = b;
        } else {
            artBytes = null;
        }
        // the card draws the same string the app does, not a second read of it
        VenxWidgetProvider.noteTitle(title);
        onMain(() -> {
            try {
                ExoPlayer p = player();
                if (p == null) {
                    ret.put("error", "service");
                    ret.put("message", "player is null");
                    call.resolve(ret);
                    return;
                }
                MediaMetadata.Builder meta = new MediaMetadata.Builder()
                        .setTitle(title)
                        .setArtist(artist)
                        .setAlbumTitle(album);
                if (artBytes != null) {
                    try {
                        meta.setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER);
                    } catch (Throwable err) {
                        NativeDiag.record(getContext(), "artwork-into-metadata", err);
                    }
                }
                MediaItem item = new MediaItem.Builder()
                        .setUri(Uri.parse(uri))
                        .setMediaMetadata(meta.build())
                        .build();
                try {
                    getContext().getSharedPreferences("venx_prefs", android.content.Context.MODE_PRIVATE).edit()
                            .putString("lastUri", uri)
                            .putString("lastTitle", title == null ? "" : title)
                            .putString("lastArtist", artist == null ? "" : artist)
                            .putLong("lastPosMs", (long) (position * 1000))
                            .apply();
                } catch (Throwable err) {
                    NativeDiag.record(getContext(), "resume-state", err);
                }
                endedSent = false;
                attachErrorListener(p);
                MediaPlaybackService.noteTimelineChange();
                MediaController c = controller;
                if (c != null && c.isConnected()) {
                    c.setMediaItem(item);
                    c.prepare();
                    if (position > 0) c.seekTo((long) (position * 1000));
                    c.play();
                } else {
                    p.setMediaItem(item);
                    p.prepare();
                    if (position > 0) p.seekTo((long) (position * 1000));
                    p.setPlayWhenReady(true);
                }
                startTicker();
                ret.put("ok", true);
            } catch (Throwable e) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
                ret.put("error", "exception");
                ret.put("message", lastError);
            }
            call.resolve(ret);
        });    }

    // ---------------- queue playback (gapless) ----------------
    // ExoPlayer only plays seamlessly when it owns the queue, so this hands it
    // the whole list at once. The old one-file-at-a-time path stays in place as
    // the fallback; nothing here runs unless the setting turns it on.
    private static final java.util.concurrent.atomic.AtomicInteger queueSeq =
            new java.util.concurrent.atomic.AtomicInteger();

    /**
     * The rest of the queue, for the service to append itself. Mapped off the main
     * thread and stored without touching the player, so it cannot sit in front of the
     * first sample: the seed has already started the sound by the time this arrives.
     */
    /** More rows for the same selection, appended to the tail the service already holds.
     *  The page sends the queue in chunks so the phone can hold the whole of it. */
    @PluginMethod
    public void extendTail(PluginCall call) {
        try {
        final JSArray items = call.getArray("items");
        final int gen = call.getInt("gen", 0);
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                java.util.List<MediaItem> list = tailItems(items);
                MediaPlaybackService svc = MediaPlaybackService.get();
                boolean ok = svc != null && svc.extendTail(list, gen);
                ret.put("ok", ok);
                ret.put("count", list.size());
                call.resolve(ret);
            } catch (Throwable e) {
                lastError = "extendTail: " + e;
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
                call.resolve(ret);
            }
        }, "venx-tail-more").start();
        } catch (Throwable vxErr) { fail(call, "extendTail", vxErr); }
    }

    /** A new order for the same selection - after a shuffle change - without touching
     *  what is already in the timeline or restarting the playing track. */
    @PluginMethod
    public void resetTail(PluginCall call) {
        try {
        final JSArray items = call.getArray("items");
        final int gen = call.getInt("gen", 0);
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                java.util.List<MediaItem> list = tailItems(items);
                MediaPlaybackService svc = MediaPlaybackService.get();
                boolean ok = svc != null && svc.resetTail(list, gen);
                ret.put("ok", ok);
                ret.put("count", list.size());
                call.resolve(ret);
            } catch (Throwable e) {
                lastError = "resetTail: " + e;
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
                call.resolve(ret);
            }
        }, "venx-tail-order").start();
        } catch (Throwable vxErr) { fail(call, "resetTail", vxErr); }
    }

    /** The bridge's row shape, in one place for the three tail calls. */
    private java.util.List<MediaItem> tailItems(JSArray items) throws org.json.JSONException {
        java.util.List<MediaItem> list = new java.util.ArrayList<>();
        if (items == null) return list;
        for (int i = 0; i < items.length(); i++) {
            org.json.JSONObject row = items.getJSONObject(i);
            String uri = row.optString("uri", null);
            if (uri == null || uri.isEmpty()) continue;
            MediaMetadata.Builder meta = new MediaMetadata.Builder()
                    .setTitle(row.optString("title", ""))
                    .setArtist(row.optString("artist", ""))
                    .setAlbumTitle(row.optString("album", ""));
            list.add(new MediaItem.Builder().setUri(Uri.parse(uri))
                    .setMediaMetadata(meta.build()).build());
        }
        return list;
    }

    @PluginMethod
    public void setTail(PluginCall call) {
        try {
        final JSArray items = call.getArray("items");
        final int gen = call.getInt("gen", 0);
        if (items == null || items.length() == 0) {
            MediaPlaybackService svc = MediaPlaybackService.get();
            if (svc != null) svc.setTail(new java.util.ArrayList<>(), gen);
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("count", 0);
            call.resolve(ret);
            return;
        }
        new Thread(() -> {
            try {
                java.util.List<MediaItem> list = new java.util.ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    org.json.JSONObject row = items.getJSONObject(i);
                    String uri = row.optString("uri", null);
                    if (uri == null || uri.isEmpty()) continue;
                    MediaMetadata.Builder meta = new MediaMetadata.Builder()
                            .setTitle(row.optString("title", ""))
                            .setArtist(row.optString("artist", ""))
                            .setAlbumTitle(row.optString("album", ""));
                    list.add(new MediaItem.Builder().setUri(Uri.parse(uri))
                            .setMediaMetadata(meta.build()).build());
                }
                MediaPlaybackService svc = MediaPlaybackService.get();
                // The store refuses rows that belong to a selection the phone has already
                // left. That refusal used to be invisible here, so the page was told its
                // tail had landed, kept the phone as the owner, and never appended the
                // rows itself: the queue stopped at the seed with a green diagnostic.
                boolean took = svc != null && svc.setTail(list, gen);
                // Redundant: the whole queue is already in the timeline for this
                // selection, so the phone holds these rows without storing them again.
                // The count has to say zero, or the page records a batch that was never
                // written - and a zero that the page reads as "no count given" is the
                // same lie from the other side, so the flag travels with it.
                boolean redundant = took && svc.tailIsAuthoritative(gen);
                JSObject ret = new JSObject();
                ret.put("ok", took);
                if (!took) {
                    // Three different refusals, three different words: the service was not
                    // there, the generation has moved on, or the page owns this
                    // continuation itself. Calling all three "stale" made the next
                    // debugging pass read a current selection as an old one.
                    ret.put("error", svc == null ? "service"
                            : (svc.tailIsPageOwned(gen) ? "page-owns" : "stale"));
                }
                ret.put("count", took && !redundant ? list.size() : 0);
                if (redundant) ret.put("redundant", true);
                call.resolve(ret);
            } catch (Throwable e) {
                lastError = "setTail: " + e;
                JSObject ret = new JSObject();
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
                call.resolve(ret);
            }
        }, "venx-tail").start();
        } catch (Throwable vxErr) { fail(call, "setTail", vxErr); }
    }

    @PluginMethod
    public void setPlaylist(PluginCall call) {
        try {
        // Two quick taps start two of these. Whichever lands last used to win, which
        // could be the older album, so the newest call is the only one allowed to
        // touch the player.
        final int seq = queueSeq.incrementAndGet();
        Double t0q = call.getDouble("t0", 0d);
        final boolean hasTap = t0q != null && t0q > 0;
        if (hasTap) {
            playTapAtMs = t0q.longValue();
            // Cleared here, on the calling thread, so a diagnostics call between the tap
            // and the service coming up reads "not measured yet" rather than the last
            // tap's number dressed up as this one's.
            playServiceMs = -1;
        }
        // A queue edit has to bring the service up itself. Without this, an edit
        // made while the process was dead failed and the app could only say that it
        // would apply from the next track - a race, not a guarantee.
        // The service still has to come up, but not on this thread: this is the same
        // 1.5s wait a tap pays, and a queue set happens on every album, playlist and
        // folder, so it used to hold every other plugin call behind it.
        new Thread(() -> {
        ensureService();
        // The queue path is the one a folder or an album tap takes, and it was the only
        // one that never recorded the wait: playServiceMs stayed at -1 for the whole
        // session, so the next dump could not say whether the seconds were the service
        // coming up or something inside it. Guarded by the same seq that decides who may
        // touch the player, so a superseded call cannot write its timing over the winner's.
        if (hasTap && seq == queueSeq.get()) {
            long delta = System.currentTimeMillis() - playTapAtMs;
            // A duration, or nothing: a stamp from another clock (the page used to send
            // milliseconds since it loaded) would otherwise be reported as the age of the
            // epoch dressed up as a start time.
            playServiceMs = (delta >= 0 && delta < 60000) ? delta : -1;
        }
        try { MediaPlaybackService svc1 = MediaPlaybackService.get(); if (svc1 != null) svc1.markLoadStart(); } catch (Throwable ignored) {}
        final JSArray items = call.getArray("items");
        final int startIndex = call.getInt("startIndex", 0);
        final double position = call.getDouble("position", 0d);
        final int gen = call.getInt("gen", 0);
        // The whole queue, not the window a tap sends. When this lands, the phone's
        // timeline is the queue, so any rows still waiting as a tail are already in it
        // and must not be appended again at the end.
        final boolean full = call.getBoolean("full", false);
        onMain(() -> {
            JSObject ret = new JSObject();
            if (seq != queueSeq.get()) {
                ret.put("ok", false);
                ret.put("error", "superseded");
                call.resolve(ret);
                return;
            }
            try {
                ExoPlayer p = player();
                if (p == null) { ret.put("ok", false); ret.put("error", "service"); call.resolve(ret); return; }
                if (items == null || items.length() == 0) { ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return; }
                java.util.List<MediaItem> list = new java.util.ArrayList<>();
                // Every row keeps its position here, including the ones with no address,
                // because the requested start is an index into what the page sent. The
                // filtering happens inside plan(), which is where the start is mapped onto
                // the rows that survive - doing it here first made a dropped row shift
                // playback one row later than the row he tapped.
                java.util.List<String> rawUris = new java.util.ArrayList<>();
                java.util.List<org.json.JSONObject> keptRows = new java.util.ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    org.json.JSONObject row = items.getJSONObject(i);
                    String uri = row.optString("uri", null);
                    rawUris.add(uri == null ? "" : uri);
                    if (uri != null && !uri.isEmpty()) keptRows.add(row);
                }
                // Which rows survive and where playback starts is decided by NativeQueue,
                // in plain Java, so the phone's own behaviour is tested on a desk rather
                // than argued about (app/src/test/.../NativeQueueTest).
                com.venx.music.playback.NativeQueue.Planned plan =
                        com.venx.music.playback.NativeQueue.plan(rawUris, startIndex);
                for (org.json.JSONObject row : keptRows) {
                    MediaMetadata.Builder meta = new MediaMetadata.Builder()
                            .setTitle(row.optString("title", ""))
                            .setArtist(row.optString("artist", ""))
                            .setAlbumTitle(row.optString("album", ""));
                    list.add(new MediaItem.Builder().setUri(Uri.parse(row.optString("uri", "")))
                            .setMediaMetadata(meta.build()).build());
                }
                if (list.isEmpty()) { ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return; }
                NativeDiag.note(getContext(), "queue-set",
                        "asked=" + startIndex + " start=" + plan.start + " sent=" + plan.sent
                        + " kept=" + plan.size() + " full=" + full
                        + " first=" + (plan.size() > 0 ? plan.uris.get(plan.start) : "none"));
                if (plan.start != Math.max(0, startIndex)) {
                    // The row that was asked for is not the row that will play: it carried no
                    // address, so the start was clamped to whatever row is now at that
                    // position. A different song playing in silence is worse than saying so.
                    NativeDiag.note(getContext(), "queue-substituted",
                            "asked=" + startIndex + " start=" + plan.start);
                }
                if (plan.dropped() > 0) {
                    // rows with no uri are dropped here, so say how many: a queue that
                    // lands short is the difference between next working and not
                    NativeDiag.note(getContext(), "queue",
                            "sent=" + plan.sent + " kept=" + list.size());
                }
                endedSent = false;
                // An older selection arriving late must not touch the playlist at all:
                // a generation behind the one the service holds is refused before
                // anything is set, so it cannot reset the counter backwards either.
                MediaPlaybackService svcGen = MediaPlaybackService.get();
                if (svcGen != null && gen < svcGen.queueGeneration()) {
                    ret.put("ok", false);
                    ret.put("error", "superseded");
                    call.resolve(ret);
                    return;
                }
                if (svcGen != null) svcGen.setQueueGeneration(gen);
                attachErrorListener(p);
                attachItemListener(p);
                int index = plan.start;
                MediaController c = controller;
                if (c != null && c.isConnected()) {
                    c.setMediaItems(list, index, (long) (position * 1000));
                    c.prepare();
                    c.play();
                } else {
                    p.setMediaItems(list, index, (long) (position * 1000));
                    p.prepare();
                    p.setPlayWhenReady(true);
                }
                MediaPlaybackService.noteTimelineChange();
                if (full && svcGen != null) svcGen.timelineAuthoritative(gen);
                startTicker();
                ret.put("ok", true);
                ret.put("count", list.size());
            } catch (Throwable e) {
                lastError = "setPlaylist: " + e;
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        }, "venx-setqueue").start();
        } catch (Throwable vxErr) { fail(call, "setPlaylist", vxErr); }
    }

    // Asked once at boot: did the app come up from the card or the widget?
    @PluginMethod
    public void takeOpenRequest(PluginCall call) {
        try {
        JSObject ret = new JSObject();
        ret.put("open", MainActivity.takeOpen());
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "takeOpenRequest", vxErr); }
    }

    // Queue edits happen on the phone's own player, not by re-sending the whole
    // list. Re-sending restarts the current track; moving one item does not.
    @PluginMethod
    public void moveQueueItem(PluginCall call) {
        try {
        final int from = call.getInt("from", -1);
        final int to = call.getInt("to", -1);
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                ExoPlayer p = player();
                int n = p == null ? 0 : p.getMediaItemCount();
                if (p == null || from < 0 || to < 0 || from >= n || to >= n) {
                    ret.put("ok", false); ret.put("error", "range"); call.resolve(ret); return;
                }
                MediaPlaybackService.noteTimelineChange();
                p.moveMediaItem(from, to);
                ret.put("ok", true);
            } catch (Throwable e) {
                ret.put("ok", false); ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "moveQueueItem", vxErr); }
    }

    @PluginMethod
    public void removeQueueItem(PluginCall call) {
        try {
        final int index = call.getInt("index", -1);
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                ExoPlayer p = player();
                int n = p == null ? 0 : p.getMediaItemCount();
                if (p == null || index < 0 || index >= n) {
                    ret.put("ok", false); ret.put("error", "range"); call.resolve(ret); return;
                }
                MediaPlaybackService.noteTimelineChange();
                p.removeMediaItem(index);
                ret.put("ok", true);
            } catch (Throwable e) {
                ret.put("ok", false); ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "removeQueueItem", vxErr); }
    }

    /** The storage volume a MediaStore uri names, or null when the uri names none. */
    private String volumeOf(Uri uri) {
        try {
            if (uri == null || !"media".equals(uri.getAuthority())) return null;
            java.util.List<String> segments = uri.getPathSegments();
            if (segments == null || segments.size() < 2) return null;
            return segments.get(0);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Whether the volume that holds a uri is mounted. Unknown counts as mounted: a
     *  missing row on a volume we cannot identify is still best read as a missing file. */
    private boolean volumeMounted(String volume) {
        try {
            if (volume == null || "external".equals(volume) || "external_primary".equals(volume)) {
                return android.os.Environment.MEDIA_MOUNTED.equals(android.os.Environment.getExternalStorageState());
            }
            if (Build.VERSION.SDK_INT >= 29) {
                android.os.storage.StorageManager sm = (android.os.storage.StorageManager)
                        getContext().getSystemService(android.content.Context.STORAGE_SERVICE);
                if (sm != null) {
                    for (android.os.storage.StorageVolume v : sm.getStorageVolumes()) {
                        String name = null;
                        try { name = v.getMediaStoreVolumeName(); } catch (Throwable ignored) {}
                        if (volume.equals(name) || volume.equals(v.getUuid())) {
                            return android.os.Environment.MEDIA_MOUNTED.equals(v.getState());
                        }
                    }
                }
            }
            // A named volume that is not in the list is not mounted: after a reboot with an
            // SD card still out, Android does not list it at all. Reporting it as mounted
            // made every track on it read as deleted, which is the case this check exists
            // for.
            return false;
        } catch (Throwable ignored) { /* an unreadable storage service is not evidence */ }
        return true;
    }

    /** Rows appended to the end of the phone's timeline, for a given selection. No
     *  index is read and then used, so there is nothing for a concurrent change to
     *  move them past. */
    /** Whether one row's file is still there. A scan can come back short for reasons
     *  that have nothing to do with his files - a permission that lapsed, storage that
     *  was busy - so a row is only ever called missing after it has been asked about on
     *  its own. */
    @PluginMethod
    public void exists(PluginCall call) {
        try {
        final String uri = call.getString("uri", "");
        final JSObject ret = new JSObject();
        if (uri == null || uri.isEmpty()) { ret.put("ok", false); ret.put("error", "uri"); call.resolve(ret); return; }
        new Thread(() -> {
            try {
                android.database.Cursor c = getContext().getContentResolver()
                        .query(Uri.parse(uri), new String[]{"_id"}, null, null, null);
                boolean there = c != null && c.getCount() > 0;
                if (c != null) c.close();
                // No row means one of two very different things: the file is gone, or the
                // volume it lives on is not mounted right now. An SD card that is out is
                // not a deleted track, and marking it deleted told him his music had
                // vanished when it was sitting in a drawer.
                String volume = volumeOf(Uri.parse(uri));
                if (!there && !volumeMounted(volume)) {
                    // Below Android 10, and on any uri whose volume segment does not match,
                    // this answer is "unknown" for a file that really is gone - so the
                    // missing badge will not appear. Said once, where it can be read,
                    // instead of being left for someone to discover.
                    if (!volumeUnknownTold) {
                        volumeUnknownTold = true;
                        NativeDiag.note(getContext(), "exists",
                                "unknown volume=" + (volume == null ? "none" : volume));
                    }
                    ret.put("ok", false);
                    ret.put("error", "volume");
                    call.resolve(ret);
                    return;
                }
                ret.put("ok", true);
                ret.put("exists", there);
            } catch (Throwable e) {
                // A query that throws is not evidence the file is gone.
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        }, "venx-exists").start();
        } catch (Throwable vxErr) { fail(call, "exists", vxErr); }
    }

    @PluginMethod
    public void appendQueueItems(PluginCall call) {
        try {
        final JSArray items = call.getArray("items");
        final int gen = call.getInt("gen", 0);
        onMain(() -> {
            JSObject ret = new JSObject();
            MediaPlaybackService svcGen = null;
            try {
                svcGen = MediaPlaybackService.get();
                if (svcGen != null && gen != svcGen.queueGeneration()) {
                    ret.put("ok", false); ret.put("error", "stale"); call.resolve(ret); return;
                }
                ExoPlayer p = player();
                if (p == null || items == null || items.length() == 0) {
                    ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return;
                }
                java.util.List<MediaItem> list = new java.util.ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    org.json.JSONObject row = items.getJSONObject(i);
                    String uri = row.optString("uri", null);
                    if (uri == null || uri.isEmpty()) continue;
                    MediaMetadata.Builder meta = new MediaMetadata.Builder()
                            .setTitle(row.optString("title", ""))
                            .setArtist(row.optString("artist", ""))
                            .setAlbumTitle(row.optString("album", ""));
                    list.add(new MediaItem.Builder().setUri(Uri.parse(uri))
                            .setMediaMetadata(meta.build()).build());
                }
                MediaPlaybackService.noteTimelineChange();
                p.addMediaItems(list);
                // Marked only once the rows are in the timeline: marking first meant a
                // failed append left the generation page-owned with nothing appended, and
                // every later tail for it refused.
                if (svcGen != null) svcGen.pageOwnsTail(gen);
                ret.put("ok", true);
                ret.put("count", list.size());
            } catch (Throwable e) {
                if (svcGen != null) svcGen.pageReleasedTail(gen);
                lastError = "appendQueueItems: " + e;
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "appendQueueItems", vxErr); }
    }

    @PluginMethod
    public void insertQueueItems(PluginCall call) {
        try {
        final JSArray items = call.getArray("items");
        final int at = call.getInt("index", -1);
        final int gen = call.getInt("gen", 0);
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                // Rows for a selection he has already left must not land in the new one.
                MediaPlaybackService svcGen = MediaPlaybackService.get();
                if (svcGen != null && gen != svcGen.queueGeneration()) {
                    ret.put("ok", false); ret.put("error", "stale"); call.resolve(ret); return;
                }
                ExoPlayer p = player();
                if (p == null || items == null || items.length() == 0) {
                    ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return;
                }
                java.util.List<MediaItem> list = new java.util.ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    org.json.JSONObject row = items.getJSONObject(i);
                    String uri = row.optString("uri", null);
                    if (uri == null || uri.isEmpty()) continue;
                    MediaMetadata.Builder meta = new MediaMetadata.Builder()
                            .setTitle(row.optString("title", ""))
                            .setArtist(row.optString("artist", ""))
                            .setAlbumTitle(row.optString("album", ""));
                    list.add(new MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(meta.build()).build());
                }
                if (list.isEmpty()) { ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return; }
                if (at >= 0 && at < items.length()) {
                    VenxWidgetProvider.noteTitle(items.optJSONObject(at) == null ? null
                        : items.optJSONObject(at).optString("title", ""));
                }
                int n = p.getMediaItemCount();
                int index = at < 0 ? n : Math.min(at, n);
                MediaPlaybackService.noteTimelineChange();
                p.addMediaItems(index, list);
                ret.put("ok", true);
                ret.put("count", list.size());
            } catch (Throwable e) {
                ret.put("ok", false); ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "insertQueueItems", vxErr); }
    }

    @PluginMethod
    public void skipToIndex(PluginCall call) {
        try {
        final int index = call.getInt("index", 0);
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                MediaController c = controller;
                if (c != null && c.isConnected()) {
                    if (index < 0 || index >= c.getMediaItemCount()) { ret.put("ok", false); ret.put("error", "range"); call.resolve(ret); return; }
                    c.seekToDefaultPosition(index);
                    c.play();
                    ret.put("ok", true);
                    call.resolve(ret);
                    return;
                }
                ExoPlayer p = player();
                if (p == null) { ret.put("ok", false); call.resolve(ret); return; }
                int count = p.getMediaItemCount();
                if (index < 0 || index >= count) { ret.put("ok", false); ret.put("error", "range"); call.resolve(ret); return; }
                p.seekTo(index, 0);
                p.setPlayWhenReady(true);
                ret.put("ok", true);
            } catch (Throwable e) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "skipToIndex", vxErr); }
    }

    private void attachErrorListener(ExoPlayer p) {
        if (p == null || errorListenersOn == p) return;
        errorListenersOn = p;
        p.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                lastError = "playback: " + error.getErrorCodeName() + " " + error.getMessage();
                JSObject ev = new JSObject();
                ev.put("message", lastError);
                notifyListeners("error", ev);
            }

            @Override
            public void onMediaItemTransition(MediaItem item, int reason) {
                JSObject ev = new JSObject();
                ev.put("index", p.getCurrentMediaItemIndex());
                ev.put("reason", reason);
                notifyListeners("itemChanged", ev);
            }
        });
    }

    @PluginMethod
    public void play(PluginCall call) {
        try {
        onMain(() -> {
            MediaController c = controller;
            if (c != null && c.isConnected()) { c.play(); startTicker(); call.resolve(); return; }
            ExoPlayer p = player();
            if (p != null) {
                p.setPlayWhenReady(true);
                startTicker();
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "play", vxErr); }
    }

    @PluginMethod
    public void pause(PluginCall call) {
        try {
        onMain(() -> {
            MediaController c = controller;
            if (c != null && c.isConnected()) { c.pause(); call.resolve(); return; }
            ExoPlayer p = player();
            if (p != null) p.setPlayWhenReady(false);
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "pause", vxErr); }
    }

    @PluginMethod
    public void seek(PluginCall call) {
        try {
        final double seconds = call.getDouble("position", 0d);
        onMain(() -> {
            MediaController c = controller;
            if (c != null && c.isConnected()) { c.seekTo((long) (seconds * 1000)); call.resolve(); return; }
            ExoPlayer p = player();
            if (p != null) p.seekTo((long) (seconds * 1000));
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "seek", vxErr); }
    }

    @PluginMethod
    public void setVolume(PluginCall call) {
        try {
        final double v = call.getDouble("volume", 1d);
        onMain(() -> {
            // The level the page asked for. The service multiplies its own fade
            // on top, so a crossfade and the volume slider cannot overwrite
            // each other.
            MediaPlaybackService svc = MediaPlaybackService.get();
            if (svc != null) svc.setBaseVolume((float) v);
            else {
                ExoPlayer p = player();
                if (p != null) p.setVolume((float) v);
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "setVolume", vxErr); }
    }

    // Fade length in seconds at the join between two tracks. 0 is off. The
    // service keeps this and applies it itself, so the fade still happens when
    // the screen is off and the page's timers are throttled.
    @PluginMethod
    public void setCrossfade(PluginCall call) {
        try {
        final double sec = call.getDouble("seconds", 0d);
        onMain(() -> {
            MediaPlaybackService.setCrossfadeMs(Math.round(Math.max(0d, Math.min(12d, sec)) * 1000));
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "setCrossfade", vxErr); }
    }

    // A script error in the web layer is a crash to the person holding the
    // phone, so it belongs in the same file the Device check reads.
    @PluginMethod
    public void appendCrash(PluginCall call) {
        try {
        final String body = call.getString("text", "");
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                java.io.File f = new java.io.File(getContext().getFilesDir(), VenxApp.CRASH_FILE);
                java.io.FileWriter w = new java.io.FileWriter(f, true);
                w.write("\n--- script error " + new java.util.Date() + " ---\n" + body + "\n");
                w.close();
                ret.put("ok", true);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "appendCrash", vxErr); }
    }

    // Reads the same file back. Without this the Device check row could only
    // ever say "no crash recorded", because writing and reading are separate
    // plugin methods and only the writer existed.
    @PluginMethod
    public void getCrashLog(PluginCall call) {
        try {
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                java.io.File f = new java.io.File(getContext().getFilesDir(), VenxApp.CRASH_FILE);
                if (!f.exists()) { ret.put("log", ""); call.resolve(ret); return; }
                java.io.FileInputStream in = new java.io.FileInputStream(f);
                byte[] buf = new byte[(int) Math.min(f.length(), 40000L)];
                int n = in.read(buf);
                in.close();
                String s = new String(buf, 0, Math.max(n, 0), "UTF-8");
                if (s.length() > 12000) s = s.substring(s.length() - 12000);
                ret.put("log", s);
            } catch (Throwable t) {
                ret.put("log", "");
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "getCrashLog", vxErr); }
    }

    @PluginMethod
    public void clearCrashLog(PluginCall call) {
        try {
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                java.io.File f = new java.io.File(getContext().getFilesDir(), VenxApp.CRASH_FILE);
                ret.put("ok", !f.exists() || f.delete());
            } catch (Throwable t) {
                ret.put("ok", false);
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "clearCrashLog", vxErr); }
    }

    // ---------------- equaliser ----------------
    // An Android audio effect bound to the player's session. Everything here is
    // optional: a phone that refuses the effect still plays, it just sounds flat.

    // Loudness of a file, measured by decoding a slice of it. This is what makes
    // normalisation honest: the number comes from the audio, not from a tag the
    // file probably does not carry. Runs on a worker thread with a hard ceiling,
    // so a bad file costs one skipped track and never the app.

    // Hand a file to the rest of the phone through the share sheet. The WebView
    // download path is unreliable on Android and fails silently, which is the
    // worst way to fail when the user believes they just made a backup.

    // Headphones or a car kit appearing is a moment the app can act on: some
    // people want music to start, most do not want it starting at a desk. The
    // app only reports what was plugged in; the decision lives in settings.
    private android.media.AudioDeviceCallback deviceCallback;



    // A file downloaded by URL, straight to disk. The web layer cannot fetch a
    // Drive link (redirects, then CORS), so the phone does it and hands back a
    // path. HTML coming back instead of audio is the "not shared publicly" case.

    // The file another app handed over, taken once and then forgotten.
    @PluginMethod
    public void takeIncomingFile(PluginCall call) {
        try {
        final String uri = MainActivity.pendingUri;
        final String name = MainActivity.pendingName;
        MainActivity.pendingUri = null;
        MainActivity.pendingName = null;
        // Only content: URIs carry the sender's grant. A file: URI would be a
        // raw path from another app, so it is refused rather than read.
        if (uri == null || uri.startsWith("file:")) {
            JSObject none = new JSObject();
            none.put("uri", "");
            none.put("name", "");
            none.put("path", "");
            call.resolve(none);
            return;
        }
        // The file is copied now, not later: the sender's permission to read it
        // belongs to the intent that delivered it, and the page may ask for the
        // bytes after the app has been through a pause, when that permission is
        // gone. A copy in our own cache cannot expire.
        new Thread(() -> {
            JSObject ret = new JSObject();
            ret.put("uri", uri);
            String display = name == null ? "" : name;
            try {
                Uri u = Uri.parse(uri);
                String real = displayName(u);
                if (real != null && !real.isEmpty()) display = real;
                String path = stageContent(u, display.isEmpty() ? "shared-audio.bin" : display);
                String mime = getContext().getContentResolver().getType(u);
                ret.put("path", path);
                ret.put("name", display);
                ret.put("mime", mime == null ? "" : mime);
            } catch (Throwable e) {
                ret.put("path", "");
                ret.put("name", display);
                ret.put("error", String.valueOf(e.getMessage()));
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "takeIncomingFile", vxErr); }
    }

    // ---------- staging: a content:// handle the page can actually read ----------
    // The WebView cannot read a media-library URI, so a copy is made in the app's
    // own cache. Copies are swept, keeping only the newest few: this is a bridge,
    // not a second library.
    private static final int STAGE_KEEP = 4;

    private String stageContent(Uri uri, String name) throws java.io.IOException {
        String safe = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.isEmpty() || safe.startsWith(".")) safe = "audio.bin";
        java.io.File out = new java.io.File(getContext().getCacheDir(),
                "venx-stage-" + System.currentTimeMillis() + "-" + safe);
        java.io.InputStream in = getContext().getContentResolver().openInputStream(uri);
        if (in == null) throw new java.io.IOException("this file cannot be read");
        java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        fos.flush();
        fos.close();
        in.close();
        sweepStaged(out);
        return out.getAbsolutePath();
    }

    private void sweepStaged(java.io.File keep) {
        try {
            java.io.File[] all = getContext().getCacheDir().listFiles((d, f) -> f.startsWith("venx-stage-"));
            if (all == null) return;
            java.util.Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = STAGE_KEEP; i < all.length; i++) if (!all[i].equals(keep)) all[i].delete();
        } catch (Throwable ignored) { /* a cache that will not tidy is not a failure */ }
    }

    private String displayName(Uri uri) {
        try {
            Cursor c = getContext().getContentResolver().query(uri,
                    new String[]{ android.provider.OpenableColumns.DISPLAY_NAME }, null, null, null);
            if (c != null) {
                try { if (c.moveToFirst()) return c.getString(0); } finally { c.close(); }
            }
        } catch (Throwable ignored) { /* the sender may not offer a name */ }
        return null;
    }

    @PluginMethod
    public void stageFile(PluginCall call) {
        try {
        final String uriStr = call.getString("uri");
        if (uriStr == null) { call.reject("missing uri"); return; }
        new Thread(() -> {
            try {
                String path = stageContent(Uri.parse(uriStr), "track.bin");
                JSObject ret = new JSObject();
                ret.put("path", path);
                call.resolve(ret);
            } catch (Throwable e) {
                call.reject("could not stage this file: " + e.getMessage());
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "stageFile", vxErr); }
    }

    @PluginMethod
    public void prepareTrack(PluginCall call) {
        try {
        final String id = call.getString("id");
        if (id == null) { call.reject("missing id"); return; }
        new Thread(() -> {
            try {
                Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, Long.parseLong(id));
                String name = displayName(uri);
                String path = stageContent(uri, name == null || name.isEmpty() ? "track.bin" : name);
                JSObject ret = new JSObject();
                ret.put("url", path);
                call.resolve(ret);
            } catch (Throwable e) {
                call.reject("could not prepare this track: " + e.getMessage());
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "prepareTrack", vxErr); }
    }

    /** A download that finished and was never published stays in the app's own folder
     *  for three days, then goes: the folder used to only ever grow. */
    private static void pruneDownloads(java.io.File dir) {
        try {
            long cutoff = System.currentTimeMillis() - 3L * 24 * 3600 * 1000;
            java.io.File[] files = dir.listFiles();
            if (files == null) return;
            for (java.io.File f : files) if (f.isFile() && f.lastModified() < cutoff) f.delete();
        } catch (Throwable ignored) { /* nothing here is worth failing a download for */ }
    }

    @PluginMethod
    public void downloadUrl(PluginCall call) {
        try {
        final String url = call.getString("url", "");
        final String name = call.getString("name", "download.mp3");
        if (url == null || url.isEmpty()) { call.reject("no url"); return; }
        new Thread(() -> {
            JSObject ret = new JSObject();
            java.net.HttpURLConnection conn = null;
            java.io.File out = null;
            try {
                java.io.File dir = new java.io.File(getContext().getFilesDir(), "downloads");
                if (!dir.exists()) dir.mkdirs();
                pruneDownloads(dir);
                String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_");
                out = new java.io.File(dir, System.currentTimeMillis() + "-" + safe);
                long room = dir.getUsableSpace();
                if (room > 0 && room < 32L * 1024 * 1024) {
                    // a download that cannot finish is better refused than half written
                    ret.put("ok", false);
                    ret.put("reason", "no-space");
                    call.resolve(ret);
                    return;
                }
                java.net.URL u = new java.net.URL(url);
                for (int hop = 0; hop < 6; hop++) {
                    conn = (java.net.HttpURLConnection) u.openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "Venx/1.0");
                    int code = conn.getResponseCode();
                    String location = conn.getHeaderField("Location");
                    if (code >= 300 && code < 400 && location != null) {
                        u = new java.net.URL(u, location);
                        conn.disconnect();
                        continue;
                    }
                    break;
                }
                String type = conn == null ? "" : String.valueOf(conn.getContentType());
                if (type != null && type.contains("text/html")) {
                    // Drive answers with a page when the file is not public, or
                    // when it wants the virus-scan confirmation.
                    java.io.InputStream es = conn.getErrorStream() != null ? conn.getErrorStream() : conn.getInputStream();
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[8192]; int r;
                    while ((r = es.read(b)) > 0 && bos.size() < 400000) bos.write(b, 0, r);
                    String html = bos.toString("UTF-8");
                    String token = null;
                    int at = html.indexOf("confirm=");
                    if (at > 0) {
                        int end = at + 8;
                        while (end < html.length() && "0123456789".indexOf(html.charAt(end)) >= 0) end++;
                        token = html.substring(at + 8, end);
                    }
                    if (token != null && !token.isEmpty()) {
                        String sep = url.contains("?") ? "&" : "?";
                        String retry = url + sep + "confirm=" + token;
                        ret.put("retry", retry);
                        ret.put("ok", false);
                        ret.put("reason", "confirm");
                        call.resolve(ret);
                        return;
                    }
                    ret.put("ok", false);
                    ret.put("reason", "not-shared");
                    call.resolve(ret);
                    return;
                }
                java.io.InputStream in = conn.getInputStream();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
                byte[] buf = new byte[128 * 1024];
                long total = 0; int read;
                while ((read = in.read(buf)) > 0) { fos.write(buf, 0, read); total += read; }
                fos.close(); in.close();
                ret.put("ok", total > 1024);
                ret.put("path", out.getAbsolutePath());
                ret.put("bytes", total);
                ret.put("type", type);
                if (total <= 1024) { out.delete(); ret.put("reason", "empty"); }
                else if (safe.matches("(?iu).+\\.(mp3|m4a|aac|flac|ogg|opus|wav)$") && android.os.Build.VERSION.SDK_INT >= 29) {
                    // A downloaded song belongs with the rest of the music, not in
                    // a private folder the media scanner never looks at.
                    try {
                        ret.put("folder", publishAudioToMusic(out, safe, total, call.getString("folder", "")));
                        out.delete();
                        ret.put("saved", true);
                    } catch (Throwable failed) {
                        ret.put("saved", false);
                    }
                }
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("reason", "network");
                ret.put("error", String.valueOf(t.getMessage()));
                // a half-written file is not a download: it fills the disk and shows
                // up as a track that will not play
                try { if (out != null && out.exists()) out.delete(); } catch (Throwable ignored) {}
            } finally {
                try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "downloadUrl", vxErr); }
    }

    /** Publish a finished audio file into Music/<folder> through MediaStore.
     *  The folder is what makes a folder made in the app a real one: MediaStore
     *  builds every directory named in RELATIVE_PATH as it writes the file. */
    private String publishAudioToMusic(java.io.File source, String name, long size, String folder) throws java.io.IOException {
        String target = safeFolderName(folder);
        if (target.isEmpty()) target = "Venx";
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        String mime;
        switch (ext) {
            case "m4a": mime = "audio/mp4"; break;
            case "opus": case "ogg": mime = "audio/ogg"; break;
            case "mp3": mime = "audio/mpeg"; break;
            default: mime = "audio/" + ext;
        }
        android.content.ContentResolver resolver = getContext().getContentResolver();
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Audio.Media.MIME_TYPE, mime);
        values.put(MediaStore.Audio.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_MUSIC + "/" + target);
        values.put(MediaStore.Audio.Media.IS_PENDING, 1);
        android.net.Uri entry = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (entry == null) throw new java.io.IOException();
        boolean published = false;
        try {
            try (java.io.InputStream in = new java.io.FileInputStream(source);
                 java.io.OutputStream out = resolver.openOutputStream(entry, "w")) {
                if (out == null) throw new java.io.IOException();
                WifiTransferPolicy.copyExactly(in, out, size);
            }
            values.clear();
            values.put(MediaStore.Audio.Media.IS_PENDING, 0);
            published = resolver.update(entry, values, null, null) == 1;
            if (!published) throw new java.io.IOException();
        } finally {
            if (!published) resolver.delete(entry, null, null);
        }
        return target;
    }

    // ---------- Wi-Fi transfer ----------
    // A tiny HTTP server on the local network: the phone shows an address, the
    // computer opens it and drops files in. Nothing leaves the network, there is
    // no account, and it stops when the person leaves the screen or says stop.
    private static final java.security.SecureRandom WIFI_RANDOM = new java.security.SecureRandom();
    private WifiSession wifi;
    private final class WifiSession implements AutoCloseable {
        final java.net.ServerSocket server;
        final String id = java.util.UUID.randomUUID().toString();
        final String folder;
        final String code = String.format(java.util.Locale.ROOT, "%08d", WIFI_RANDOM.nextInt(100000000));
        final String url;
        volatile boolean closed;
        volatile java.net.Socket active;
        long total;
        int files;
        int rejects;

        WifiSession(java.net.Inet4Address address, String folder) throws java.io.IOException {
            this.folder = folder == null ? "" : folder;
            server = new java.net.ServerSocket();
            try { server.bind(new java.net.InetSocketAddress(address, 0), 2); }
            catch (java.io.IOException e) { server.close(); throw e; }
            url = "http://" + address.getHostAddress() + ":" + server.getLocalPort();
        }

        @Override public void close() {
            closed = true;
            try { server.close(); } catch (java.io.IOException ignored) {}
            try { if (active != null) active.close(); } catch (java.io.IOException ignored) {}
        }

        void serve() {
            while (!closed) {
                try (java.net.Socket socket = server.accept()) {
                    active = socket;
                    if (!closed) handleWifi(this, socket);
                } catch (java.io.IOException ignored) {
                    if (closed || server.isClosed()) break;
                } finally { active = null; }
            }
        }
    }

    // Is the network we would serve on one he controls? An open network or a
    // VPN in front of it means someone else may be able to read the traffic.
    // This never blocks the transfer; the screen warns and he decides.
    @PluginMethod
    public void wifiPrivacy(PluginCall call) {
        try {
        JSObject r = new JSObject();
        boolean open = false, vpn = false;
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                getContext().getApplicationContext().getSystemService(android.content.Context.WIFI_SERVICE);
            android.net.wifi.WifiInfo info = wm == null ? null : wm.getConnectionInfo();
            if (info != null && Build.VERSION.SDK_INT >= 30) {
                int sec = info.getCurrentSecurityType();
                open = sec == android.net.wifi.WifiInfo.SECURITY_TYPE_OPEN
                    || sec == android.net.wifi.WifiInfo.SECURITY_TYPE_OWE
                    || sec == android.net.wifi.WifiInfo.SECURITY_TYPE_UNKNOWN;
            }
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                getContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                for (android.net.Network n : cm.getAllNetworks()) {
                    android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
                    if (c != null && c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) { vpn = true; break; }
                }
            }
        } catch (Throwable ignored) { /* unknown means we do not warn */ }
        r.put("private", !open && !vpn);
        r.put("open", open);
        r.put("vpn", vpn);
        call.resolve(r);
        } catch (Throwable vxErr) { fail(call, "wifiPrivacy", vxErr); }
    }

    @PluginMethod
    public synchronized void startWifiTransfer(PluginCall call) {
        try {
        JSObject result = new JSObject();
        try {
            if (Build.VERSION.SDK_INT < 29) { result.put("ok", false); result.put("reason", "version"); call.resolve(result); return; }
            if (wifi == null || wifi.closed) {
                java.net.Inet4Address address = wifiAddress();
                if (address == null) { result.put("ok", false); result.put("reason", "wifi"); call.resolve(result); return; }
                final WifiSession newSession = new WifiSession(address, safeFolderName(call.getString("folder", "")));
                wifi = newSession;
                Thread thread = new Thread(newSession::serve, "venx-wifi");
                thread.setDaemon(true);
                thread.start();
                handler.postDelayed(() -> {
                    stopWifi(newSession.id);
                    JSObject event = new JSObject();
                    event.put("id", newSession.id);
                    notifyListeners("wifiExpired", event);
                }, WifiTransferPolicy.WINDOW_MS);
            }
            result.put("ok", true);
            result.put("id", wifi.id);
            // the address is the address. The code is shown separately and typed on
            // the computer, so it never lands in a browser history or a screenshot
            result.put("url", wifi.url + "/");
            result.put("code", wifi.code);
        } catch (Exception e) {
            result.put("ok", false);
            result.put("reason", "start");
        }
        call.resolve(result);
        } catch (Throwable vxErr) { fail(call, "startWifiTransfer", vxErr); }
    }

    @PluginMethod
    public void stopWifiTransfer(PluginCall call) {
        try {
        String id = call.getString("id");
        if (id != null) stopWifi(id);
        JSObject result = new JSObject();
        result.put("ok", true);
        call.resolve(result);
        } catch (Throwable vxErr) { fail(call, "stopWifiTransfer", vxErr); }
    }

    private synchronized void stopWifi(String id) {
        if (wifi == null || (id != null && !wifi.id.equals(id))) return;
        wifi.close();
        wifi = null;
    }

    private java.net.Inet4Address wifiAddress() {
        android.net.ConnectivityManager manager = getContext().getSystemService(android.net.ConnectivityManager.class);
        if (manager == null) return null;
        for (android.net.Network network : manager.getAllNetworks()) {
            android.net.NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) continue;
            android.net.LinkProperties props = manager.getLinkProperties(network);
            if (props == null) continue;
            for (android.net.LinkAddress link : props.getLinkAddresses()) {
                java.net.InetAddress address = link.getAddress();
                if (address instanceof java.net.Inet4Address && !address.isLoopbackAddress() && !address.isLinkLocalAddress()) {
                    return (java.net.Inet4Address) address;
                }
            }
        }
        return null;
    }

    private static void wifiResponse(java.io.OutputStream out, String status, String type, String text) throws java.io.IOException {
        byte[] body = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + body.length
            + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n")
            .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private void handleWifi(WifiSession session, java.net.Socket socket) throws java.io.IOException {
        java.io.File target = null;
        socket.setSoTimeout(5000);
        java.io.InputStream in = new java.io.BufferedInputStream(socket.getInputStream());
        java.io.OutputStream out = socket.getOutputStream();
        try {
            String[] request = WifiTransferPolicy.line(in, 2048).split(" ", -1);
            if (request.length != 3 || !request[2].matches("HTTP/1\\.[01]")) throw new java.io.IOException();
            java.net.URI uri = java.net.URI.create(request[1]);
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawFragment() != null) throw new java.io.IOException();
            String method = request[0], path = uri.getRawPath();
            String rawLength = null;
            String headerCode = null;
            int remainingHeaders = WifiTransferPolicy.MAX_HEADERS;
            while (true) {
                String header = WifiTransferPolicy.line(in, Math.min(2048, remainingHeaders));
                remainingHeaders -= header.length() + 2;
                if (remainingHeaders < 0) throw new java.io.IOException();
                if (header.isEmpty()) break;
                int colon = header.indexOf(':');
                if (colon < 1) throw new java.io.IOException();
                String key = header.substring(0, colon).toLowerCase(java.util.Locale.ROOT);
                if (key.equals("transfer-encoding")) throw new java.io.IOException();
                if (key.equals("content-length")) {
                    if (rawLength != null) throw new java.io.IOException();
                    rawLength = header.substring(colon + 1).trim();
                }
                if (key.equals("x-venx-code")) {
                    if (headerCode != null) throw new java.io.IOException();
                    headerCode = header.substring(colon + 1).trim();
                }
            }
            java.util.Map<String, String> params = WifiTransferPolicy.query(uri);
            // The code comes from the header the page sends, or from the query for
            // a client that was written against the older address.
            String supplied = params.get("c");
            if (supplied == null) supplied = headerCode;
            // The page itself is public on purpose: it holds no data, and asking
            // for the code before showing the form would put the code back in the
            // address. Everything that carries data still needs it.
            boolean page = method.equals("GET") && "/".equals(path);
            if (!page && (session.rejects >= 20 || !WifiTransferPolicy.authorized(session.code, supplied))) {
                session.rejects++;
                wifiResponse(out, "403 Forbidden", "text/plain", "Type the code shown in Venx, or restart the transfer session.");
                return;
            }
            if (page) {
                wifiResponse(out, "200 OK", "text/html", wifiPage());
                return;
            }
            // v1 of the pairing protocol: what this phone is, what it can do, and
            // what the limits are, so a client does not have to guess or scrape
            // the transfer page. See docs/protocol/pairing-v1.md.
            if (method.equals("GET") && "/v1/hello".equals(path)) {
                wifiResponse(out, "200 OK", "application/json", helloJson(session));
                return;
            }
            if (!method.equals("POST") || !"/upload".equals(path)) {
                wifiResponse(out, "404 Not Found", "text/plain", "Not found");
                return;
            }
            long length;
            String name;
            try {
                if (session.files >= 32) throw new java.io.IOException();
                length = WifiTransferPolicy.length(rawLength, WifiTransferPolicy.MAX_SESSION - session.total);
                name = WifiTransferPolicy.safeName(params.get("name"));
            } catch (java.io.IOException invalid) {
                wifiResponse(out, "400 Bad Request", "text/plain", "Use a supported audio filename and stay within the transfer limits.");
                return;
            }
            java.io.File dir = new java.io.File(getContext().getFilesDir(), "wifi-inbox");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException();
            target = java.io.File.createTempFile("venx-", ".part", dir);
            try (java.io.OutputStream file = new java.io.FileOutputStream(target)) {
                WifiTransferPolicy.copyExactly(in, file, length);
            }
            if (session.closed) return;
            inspectWifiAudio(target);
            saveWifiAudio(session, target, name, length);
            session.total += length;
            session.files++;
            JSObject event = new JSObject();
            event.put("id", session.id);
            event.put("name", name);
            event.put("size", length);
            notifyListeners("wifiUpload", event);
            wifiResponse(out, "200 OK", "application/json", "{\"ok\":true}");
        } catch (java.io.IOException | RuntimeException invalid) {
            if (!session.closed) try { wifiResponse(out, "400 Bad Request", "text/plain", "Transfer incomplete"); }
                catch (java.io.IOException ignored) {}
        } finally {
            if (target != null) target.delete();
        }
    }

    private static void inspectWifiAudio(java.io.File file) throws java.io.IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            boolean audio = false;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) throw new java.io.IOException();
                if (mime != null && mime.startsWith("audio/")) audio = true;
            }
            if (!audio) throw new java.io.IOException();
        } finally { extractor.release(); }
    }

    private void saveWifiAudio(WifiSession session, java.io.File source, String name, long size)
            throws java.io.IOException {
        if (session.closed) throw new java.io.IOException();
        // one write path for a download and a transfer, so the two cannot drift
        publishAudioToMusic(source, name, size, session.folder);
    }
    /** The v1 handshake: identity, protocol version, capabilities and limits. */
    private String helloJson(WifiSession session) {
        String version = "";
        try {
            version = getContext().getPackageManager()
                .getPackageInfo(getContext().getPackageName(), 0).versionName;
        } catch (Throwable ignored) { /* a missing version is not a failed handshake */ }
        org.json.JSONObject out = new org.json.JSONObject();
        try {
            out.put("app", "venx");
            out.put("protocol", 1);
            out.put("device", Build.MODEL == null ? "" : Build.MODEL);
            out.put("android", Build.VERSION.SDK_INT);
            out.put("appVersion", version == null ? "" : version);
            out.put("sessionId", session.id);
            out.put("capabilities", new org.json.JSONArray().put("hello").put("upload"));
            org.json.JSONObject limits = new org.json.JSONObject();
            limits.put("maxFileBytes", WifiTransferPolicy.MAX_FILE);
            limits.put("maxSessionBytes", WifiTransferPolicy.MAX_SESSION);
            limits.put("maxFiles", 32);
            limits.put("sessionWindowMs", WifiTransferPolicy.WINDOW_MS);
            limits.put("extensions", new org.json.JSONArray()
                .put("mp3").put("m4a").put("aac").put("flac").put("ogg").put("wav").put("opus"));
            out.put("limits", limits);
        } catch (Throwable ignored) { /* JSONObject.put does not throw in practice */ }
        return out.toString();
    }

    // The transfer page. It carries no code and asks for one, so the address is
    // safe to read out, scan, or leave in a browser's history. Every request that
    // moves a file still has to prove it knows the code.
    private String wifiPage() {
        return "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
            + "<title>Venx</title><style>body{font-family:system-ui;background:#0b0b0f;color:#eee;display:grid;place-items:center;min-height:100vh;margin:0}"
            + "#d{border:2px dashed #555;border-radius:18px;padding:44px 32px;text-align:center;max-width:520px}"
            + "h1{font-size:20px;font-weight:600;margin:0 0 8px}p{color:#9a9a9a;font-size:14px;margin:0}"
            + "#f{margin-top:16px;display:flex;gap:8px;justify-content:center;flex-wrap:wrap}"
            + "input{font:inherit;font-size:18px;letter-spacing:.18em;text-align:center;width:170px;padding:12px;border-radius:12px;border:1px solid #444;background:#15151c;color:#eee}"
            + "button{font:inherit;font-size:15px;padding:12px 18px;border-radius:12px;border:0;background:#7fd4a0;color:#08240f;font-weight:600}"
            + "#l{margin-top:16px;font-size:13px;color:#9a9a9a;white-space:pre-line}"
            + "#e{color:#e0674f;margin-top:10px;font-size:13px;min-height:18px}</style>"
            + "<div id=d><h1>Drop music here</h1><p>Type the code shown on the phone. Nothing leaves your network.</p>"
            + "<div id=f><input id=c inputmode=numeric placeholder='CODE' autocomplete=off spellcheck=false><button id=b>Connect</button></div>"
            + "<div id=e></div><div id=l></div></div>"
            + "<script>const KEY='venx-wifi-code';let code=sessionStorage.getItem(KEY)||'';"
            + "const d=document.getElementById('d'),l=document.getElementById('l'),f=document.getElementById('f'),c=document.getElementById('c'),e=document.getElementById('e');"
            + "function ask(m){f.hidden=false;e.textContent=m||'';c.value='';c.focus()}"
            + "function ready(){f.hidden=true;e.textContent=''}"
            + "document.getElementById('b').onclick=()=>{const v=c.value.trim();if(!v)return;code=v;sessionStorage.setItem(KEY,code);ready()};"
            + "c.onkeydown=ev=>{if(ev.key==='Enter')document.getElementById('b').click()};"
            + "d.onclick=()=>{if(!code){ask('Type the code shown on the phone first.');return}"
            + "const i=document.createElement('input');i.type='file';i.multiple=true;i.accept='audio/*';i.onchange=()=>send(i.files);i.click()};"
            + "d.ondragover=ev=>{ev.preventDefault();d.style.borderColor='#7fd4a0'};d.ondragleave=()=>d.style.borderColor='#555';"
            + "d.ondrop=ev=>{ev.preventDefault();d.style.borderColor='#555';if(!code){ask('Type the code shown on the phone first.');return}send(ev.dataTransfer.files)};"
            + "async function send(files){let n=0;for(const file of files){l.textContent='Sending '+file.name+'…';"
            + "const r=await fetch('/upload?name='+encodeURIComponent(file.name),{method:'POST',headers:{'X-Venx-Code':code},body:file});"
            + "if(r.ok){n++;l.textContent=n+' of '+files.length+' sent'}"
            + "else if(r.status===403){l.textContent='';sessionStorage.removeItem(KEY);code='';ask('That code did not match. Type the code shown on the phone.');return}"
            + "else{l.textContent='Failed: '+file.name}}"
            + "l.textContent='Done. '+n+' file(s) sent.'}"
            + "if(code)ready();else ask('');</script>";
    }

    private PluginCall pendingBt;

    @PluginMethod
    public void ensureBluetooth(PluginCall call) {
        try {
        JSObject ret = new JSObject();
        try {
            if (android.os.Build.VERSION.SDK_INT < 31) { ret.put("granted", true); call.resolve(ret); return; }
            if (getContext().checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                ret.put("granted", true);
                call.resolve(ret);
                return;
            }
            if (getActivity() == null) { ret.put("granted", false); call.resolve(ret); return; }
            pendingBt = call;
            androidx.core.app.ActivityCompat.requestPermissions(getActivity(),
                    new String[]{android.Manifest.permission.BLUETOOTH_CONNECT}, 4711);
        } catch (Throwable t) {
            ret.put("granted", false);
            call.resolve(ret);
        }
        } catch (Throwable vxErr) { fail(call, "ensureBluetooth", vxErr); }
    }

    @PluginMethod
    public void setSleepTimer(PluginCall call) {
        try {
        try {
            double endsAt = call.getDouble("endsAt", 0d);
            if (endsAt <= 0) MediaPlaybackService.cancelSleep();
            else MediaPlaybackService.setSleepAt((long) endsAt);
        } catch (Throwable err) {
            NativeDiag.record(getContext(), "sleep-timer", err);
        }
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "setSleepTimer", vxErr); }
    }

    @PluginMethod
    public void setAutoPlay(PluginCall call) {
        try {
        try {
            getContext().getSharedPreferences("venx_prefs", android.content.Context.MODE_PRIVATE).edit()
                    .putBoolean("autoWired", Boolean.TRUE.equals(call.getBoolean("wired", false)))
                    .putBoolean("autoBluetooth", Boolean.TRUE.equals(call.getBoolean("bluetooth", false)))
                    .apply();
        } catch (Throwable err) {
            NativeDiag.record(getContext(), "audio-device-prefs", err);
        }
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
        } catch (Throwable vxErr) { fail(call, "setAutoPlay", vxErr); }
    }

    @PluginMethod
    public void watchAudioDevices(PluginCall call) {
        try {
        onMain(() -> {
            try {
                if (deviceCallback == null) {
                    android.media.AudioManager am =
                            (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                    deviceCallback = new android.media.AudioDeviceCallback() {
                        @Override
                        public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) {
                            for (android.media.AudioDeviceInfo d : added) {
                                JSObject ev = new JSObject();
                                ev.put("kind", deviceKind(d));
                                ev.put("name", String.valueOf(d.getProductName()));
                                ev.put("added", true);
                                notifyListeners("audioDevice", ev);
                            }
                        }
                        @Override
                        public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] removed) {
                            for (android.media.AudioDeviceInfo d : removed) {
                                JSObject ev = new JSObject();
                                ev.put("kind", deviceKind(d));
                                ev.put("added", false);
                                notifyListeners("audioDevice", ev);
                            }
                        }
                    };
                    am.registerAudioDeviceCallback(deviceCallback, handler);
                }
                call.resolve(new JSObject());
            } catch (Throwable t) {
                call.reject(String.valueOf(t.getMessage()));
            }
        });
        } catch (Throwable vxErr) { fail(call, "watchAudioDevices", vxErr); }
    }

    private static String deviceKind(android.media.AudioDeviceInfo d) {
        switch (d.getType()) {
            case android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case android.media.AudioDeviceInfo.TYPE_USB_HEADSET:
                return "wired";
            case android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return "bluetooth";
            default:
                return "other";
        }
    }

    @PluginMethod
    public void shareFile(PluginCall call) {
        try {
        // the caller supplies this string, so it is reduced to a bare file name:
        // a name with a slash in it used to build a path inside the cache
        String raw = call.getString("name", "venx-file");
        if (raw == null || raw.trim().isEmpty()) raw = "venx-file";
        final String name = new java.io.File(raw).getName().replaceAll("[\\\\/:*?\"<>|]", "_");
        final String text = call.getString("data", "");
        final String base64 = call.getString("base64", null);
        final String mime = call.getString("mime", "application/octet-stream");
        final String dialogTitle = call.getString("title", "");
        // The bytes are written on a worker and only the chooser goes to the main
        // looper: this used to be file IO on the UI thread.
        new Thread(() -> {
            final JSObject ret = new JSObject();
            java.io.File written = null;
            try {
                java.io.File dir = new java.io.File(getContext().getCacheDir(), "share");
                if (!dir.exists()) dir.mkdirs();
                written = new java.io.File(dir, name);
                java.io.FileOutputStream fos = new java.io.FileOutputStream(written);
                if (base64 != null) {
                    fos.write(android.util.Base64.decode(base64, Base64.DEFAULT));
                } else {
                    fos.write(text.getBytes("UTF-8"));
                }
                fos.close();
                ret.put("ok", true);
                ret.put("path", written.getAbsolutePath());
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            final java.io.File out = written;
            onMain(() -> {
                if (out != null) {
                    try {
                        android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                                getContext(), getContext().getPackageName() + ".fileprovider", out);
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType(mime);
                        send.putExtra(Intent.EXTRA_STREAM, uri);
                        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        Intent chooser = Intent.createChooser(send, dialogTitle);
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        getContext().startActivity(chooser);
                    } catch (Throwable t) {
                        ret.put("ok", false);
                        ret.put("error", String.valueOf(t.getMessage()));
                    }
                }
                call.resolve(ret);
            });
        }, "venx-share").start();
        } catch (Throwable vxErr) { fail(call, "shareFile", vxErr); }
    }

    @PluginMethod
    public void analyseLoudness(PluginCall call) {
        try {
        final String path = call.getString("path", "");
        final double maxSeconds = call.getDouble("maxSeconds", 25d);
        if (path == null || path.isEmpty()) { call.reject("no path"); return; }
        new Thread(() -> {
            JSObject ret = new JSObject();
            MediaExtractor ex = new MediaExtractor();
            MediaCodec codec = null;
            try {
                if (path.startsWith("content://")) ex.setDataSource(getContext(), android.net.Uri.parse(path), null);
                else ex.setDataSource(path);
                int track = -1;
                for (int i = 0; i < ex.getTrackCount(); i++) {
                    String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) { track = i; break; }
                }
                if (track < 0) { ret.put("ok", false); ret.put("error", "no audio track"); call.resolve(ret); return; }
                MediaFormat fmt = ex.getTrackFormat(track);
                ex.selectTrack(track);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                codec = MediaCodec.createDecoderByType(mime);
                codec.configure(fmt, null, null, 0);
                codec.start();

                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                long deadline = System.currentTimeMillis() + (long) (maxSeconds * 1000);
                double sumSq = 0;
                long samples = 0;
                boolean inputDone = false;
                int channels = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
                while (System.currentTimeMillis() < deadline) {
                    if (!inputDone) {
                        int in = codec.dequeueInputBuffer(2000);
                        if (in >= 0) {
                            java.nio.ByteBuffer buf = codec.getInputBuffer(in);
                            int size = ex.readSampleData(buf, 0);
                            if (size < 0) {
                                codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(in, 0, size, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                    int out = codec.dequeueOutputBuffer(info, 2000);
                    if (out >= 0) {
                        java.nio.ByteBuffer buf = codec.getOutputBuffer(out);
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset);
                            java.nio.ShortBuffer pcm = buf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                            int n = pcm.remaining();
                            for (int i = 0; i < n; i++) {
                                double v = pcm.get(i) / 32768.0;
                                sumSq += v * v;
                            }
                            samples += n;
                        }
                        codec.releaseOutputBuffer(out, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    }
                    if (inputDone && samples > 0 && out < 0) break;
                }
                if (samples < 1000) { ret.put("ok", false); ret.put("error", "too little audio"); call.resolve(ret); return; }
                double rms = Math.sqrt(sumSq / samples);
                double db = 20 * Math.log10(Math.max(rms, 1e-6));
                ret.put("ok", true);
                ret.put("db", Math.round(db * 10) / 10.0);
                ret.put("samples", samples);
                ret.put("channels", channels);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            } finally {
                try { if (codec != null) { codec.stop(); codec.release(); } } catch (Throwable ignored) {}
                try { ex.release(); } catch (Throwable ignored) {}
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "analyseLoudness", vxErr); }
    }

    /**
     * The level of a track, measured from the decoded audio rather than guessed
     * from the file. Bounded to the first two minutes: that is enough to tell a
     * loud master from a quiet one, and it keeps a long file from holding the
     * decoder and its buffers for minutes.
     */
    /**
     * The update check, on the phone's own HTTP stack. A WebView fetch of a
     * release asset is blocked by the host's CORS policy, so the check has to
     * happen here; the body is capped because this endpoint is a small file.
     */
    @PluginMethod
    public void updateFetch(PluginCall call) {
        try {
        final String url = call.getString("url", "");
        new Thread(() -> {
            JSObject ret = new JSObject();
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("Accept", "application/json");
                int status = c.getResponseCode();
                ret.put("status", status);
                if (status < 200 || status >= 400) { ret.put("ok", false); call.resolve(ret); return; }
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int n, total = 0;
                while ((n = in.read(chunk)) > 0) {
                    total += n;
                    if (total > 64 * 1024) break;
                    buf.write(chunk, 0, n);
                }
                in.close();
                ret.put("ok", true);
                ret.put("body", buf.toString("UTF-8"));
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            } finally {
                if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "updateFetch", vxErr); }
    }

    /**
     * Download the APK itself into the app's cache and report what actually
     * arrived: its byte count and its SHA-256, computed while writing. The web
     * layer compares those with what the version file announced before anything
     * is handed to the installer.
     */
    @PluginMethod
    public void updateDownload(PluginCall call) {
        try {
        final String url = call.getString("url", "");
        final String name = call.getString("name", "venx-update.apk");
        new Thread(() -> {
            JSObject ret = new JSObject();
            java.net.HttpURLConnection c = null;
            try {
                java.io.File dir = new java.io.File(getContext().getCacheDir(), "updates");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no dir");
                String safe = String.valueOf(name).replaceAll("[^A-Za-z0-9._-]", "_");
                java.io.File out = new java.io.File(dir, safe);
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                int status = c.getResponseCode();
                if (status < 200 || status >= 400) { ret.put("ok", false); ret.put("status", status); call.resolve(ret); return; }
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                long total = 0;
                try (java.io.InputStream in = c.getInputStream();
                     java.io.OutputStream fos = new java.io.FileOutputStream(out)) {
                    byte[] chunk = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(chunk)) > 0) {
                        fos.write(chunk, 0, n);
                        md.update(chunk, 0, n);
                        total += n;
                    }
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : md.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b));
                ret.put("ok", true);
                ret.put("path", out.getAbsolutePath());
                ret.put("size", total);
                ret.put("sha256", hex.toString());
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            } finally {
                if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "updateDownload", vxErr); }
    }

    /** Write a verified update into the app's cache, where the installer can read it. */
    @PluginMethod
    public void saveUpdate(PluginCall call) {
        try {
        final String name = call.getString("name", "venx-update.apk");
        final String base64 = call.getString("base64", "");
        new Thread(() -> {
            JSObject ret = new JSObject();
            try {
                if (base64 == null || base64.isEmpty()) { ret.put("ok", false); ret.put("error", "empty"); call.resolve(ret); return; }
                byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                java.io.File dir = new java.io.File(getContext().getCacheDir(), "updates");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no dir");
                String safe = String.valueOf(name).replaceAll("[^A-Za-z0-9._-]", "_");
                java.io.File out = new java.io.File(dir, safe);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) { fos.write(bytes); }
                ret.put("ok", true);
                ret.put("path", out.getAbsolutePath());
                ret.put("bytes", bytes.length);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        }).start();
        } catch (Throwable vxErr) { fail(call, "saveUpdate", vxErr); }
    }

    /**
     * Hand the APK to the system installer. This never installs anything by
     * itself: it opens the phone's own prompt and he decides. If the phone has
     * not allowed this app to install packages, the settings screen for that is
     * what opens, which is the only honest thing to show him.
     */
    /** null when the downloaded package is signed by the same certificate as this app,
     *  otherwise a short reason. Anything unreadable is refused: an update that cannot be
     *  checked is not an update this app should hand to the installer. */
    private String updateSignerMismatch(java.io.File apk) {
        try {
            android.content.pm.PackageManager pm = getContext().getPackageManager();
            int flags = android.os.Build.VERSION.SDK_INT >= 28
                    ? android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                    : android.content.pm.PackageManager.GET_SIGNATURES;
            android.content.pm.PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (candidate == null) return "unreadable";
            // A package with another name is another app, however it is signed: Android
            // would offer to install it beside this one instead of updating it.
            if (!getContext().getPackageName().equals(candidate.packageName)) return "package-mismatch";
            android.content.pm.PackageInfo installed = pm.getPackageInfo(getContext().getPackageName(), flags);
            java.util.List<String> want = signerDigests(installed, false);
            java.util.List<String> got = signerDigests(candidate, false);
            if (want.isEmpty() || got.isEmpty()) return "unsigned";
            for (String d : got) if (!want.contains(d)) return "signer-mismatch";
            return null;
        } catch (Throwable err) {
            NativeDiag.record(getContext(), "update-check", err);
            return "unreadable";
        }
    }

    /** The signers of this package. current=true asks for the signer the package carries
     *  now; false asks for the whole history, which is more permissive than Android's own
     *  upgrade rule and must not be used to decide whether an update may install. */
    private java.util.List<String> signerDigests(android.content.pm.PackageInfo info, boolean current) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            android.content.pm.Signature[] sigs;
            if (android.os.Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
                sigs = (!current || info.signingInfo.hasMultipleSigners())
                        ? info.signingInfo.getApkContentsSigners()
                        : info.signingInfo.getSigningCertificateHistory();
            } else {
                sigs = info.signatures;
            }
            if (sigs != null) {
                for (android.content.pm.Signature sig : sigs) {
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    out.add(android.util.Base64.encodeToString(md.digest(sig.toByteArray()), android.util.Base64.NO_WRAP));
                }
            }
        } catch (Throwable ignored) { /* an unreadable signature is caught by the caller */ }
        return out;
    }

    @PluginMethod
    public void installApk(PluginCall call) {
        try {
        final String path = call.getString("path", "");
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                java.io.File file = new java.io.File(String.valueOf(path));
                if (!file.isFile()) { ret.put("ok", false); ret.put("error", "missing"); call.resolve(ret); return; }
                // Installing an app the phone did not get from its store needs the
                // user's permission for this app. Without asking, Android refuses
                // silently and the only thing the screen could say was "the
                // installer did not open", which blames the wrong thing.
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                        && !getContext().getPackageManager().canRequestPackageInstalls()) {
                    ret.put("ok", false);
                    ret.put("needsPermission", true);
                    try {
                        android.content.Intent settings = new android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                android.net.Uri.parse("package:" + getContext().getPackageName()));
                        settings.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        getContext().startActivity(settings);
                    } catch (Throwable err) {
                        NativeDiag.record(getContext(), "install-permission", err);
                    }
                    call.resolve(ret);
                    return;
                }
                // The update comes from a feed the app cannot sign, so the one control that
                // matters is the one Android itself enforces at install time: the package
                // must carry the same signing certificate as the app already installed.
                // Checking it here means a tampered download is refused with a sentence
                // instead of being handed to the installer to fail silently.
                String signerProblem = updateSignerMismatch(file);
                if (signerProblem != null) {
                    NativeDiag.note(getContext(), "update", "refused: " + signerProblem);
                    ret.put("ok", false);
                    ret.put("error", signerProblem);
                    call.resolve(ret);
                    return;
                }
                android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                        getContext(), getContext().getPackageName() + ".fileprovider", file);
                android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                intent.setDataAndType(uri, "application/vnd.android.package-archive");
                intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                ret.put("ok", true);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "installApk", vxErr); }
    }

    @PluginMethod
    public void measureLoudness(PluginCall call) {
        try {
        final String path = call.getString("path", "");
        new Thread(() -> {
            JSObject ret = new JSObject();
            android.media.MediaExtractor ex = new android.media.MediaExtractor();
            android.media.MediaCodec codec = null;
            try {
                ex.setDataSource(path);
                int track = -1;
                android.media.MediaFormat format = null;
                for (int i = 0; i < ex.getTrackCount(); i++) {
                    android.media.MediaFormat f = ex.getTrackFormat(i);
                    String mime = f.getString(android.media.MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) { track = i; format = f; break; }
                }
                if (track < 0 || format == null) { ret.put("ok", false); ret.put("error", "no audio track"); call.resolve(ret); return; }
                ex.selectTrack(track);
                String mime = format.getString(android.media.MediaFormat.KEY_MIME);
                codec = android.media.MediaCodec.createDecoderByType(mime);
                codec.configure(format, null, null, 0);
                codec.start();
                android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
                long limitUs = 120_000_000L;
                double sum = 0;
                long count = 0;
                boolean done = false;
                while (!done) {
                    int inIndex = codec.dequeueInputBuffer(10_000);
                    if (inIndex >= 0) {
                        java.nio.ByteBuffer in = codec.getInputBuffer(inIndex);
                        int size = ex.readSampleData(in, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            done = true;
                        } else {
                            long t = ex.getSampleTime();
                            codec.queueInputBuffer(inIndex, 0, size, t, 0);
                            ex.advance();
                            if (t > limitUs) { codec.queueInputBuffer(inIndex, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM); done = true; }
                        }
                    }
                    int outIndex = codec.dequeueOutputBuffer(info, 10_000);
                    if (outIndex >= 0) {
                        java.nio.ByteBuffer out = codec.getOutputBuffer(outIndex);
                        if (out != null && info.size > 0) {
                            out.position(info.offset);
                            out.limit(info.offset + info.size);
                            java.nio.ShortBuffer shorts = out.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer();
                            while (shorts.hasRemaining()) {
                                double v = shorts.get() / 32768.0;
                                sum += v * v;
                                count++;
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false);
                    }
                    if ((info.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true;
                }
                if (count == 0) { ret.put("ok", false); ret.put("error", "no samples"); call.resolve(ret); return; }
                double rms = Math.sqrt(sum / count);
                ret.put("ok", true);
                ret.put("rmsDb", rms <= 0 ? -120 : Math.round(20 * Math.log10(rms) * 10) / 10.0);
                ret.put("samples", count);
                call.resolve(ret);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
                call.resolve(ret);
            } finally {
                try { if (codec != null) { codec.stop(); codec.release(); } } catch (Throwable ignored) {}
                try { ex.release(); } catch (Throwable ignored) {}
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "measureLoudness", vxErr); }
    }

    /**
     * The gain for the track that is playing. A boost goes through the phone's
     * loudness enhancer, which has the headroom for it; a cut is the player's own
     * volume, because turning something down needs no effect at all. The readback
     * says what the phone actually holds.
     */
    @PluginMethod
    public void setLoudness(PluginCall call) {
        try {
        final double gainDb = call.getDouble("gainDb", 0.0);
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                ExoPlayer p = player();
                if (p == null) { ret.put("ok", false); ret.put("error", "no player"); call.resolve(ret); return; }
                int session = p.getAudioSessionId();
                if (loudness == null || loudnessSession != session) {
                    if (loudness != null) { try { loudness.release(); } catch (Throwable ignored) {} }
                    loudness = new android.media.audiofx.LoudnessEnhancer(session);
                    loudnessSession = session;
                }
                if (gainDb > 0.05) {
                    loudness.setTargetGain((int) Math.round(gainDb * 100));
                    loudness.setEnabled(true);
                    // the player's volume belongs to the slider and the fade; a boost
                    // must not reset it to full
                    MediaPlaybackService svc = MediaPlaybackService.get();
                    if (svc != null) svc.setNormGain(1f);
                    ret.put("path", "enhancer");
                    ret.put("applied", gainDb);
                } else {
                    loudness.setEnabled(false);
                    double factor = Math.pow(10, gainDb / 20.0);
                    float v = (float) Math.max(0, Math.min(1, factor));
                    // the cut is a gain the service multiplies in, not the player's
                    // volume: writing that directly meant the slider and every fade
                    // tick silently undid the normalisation
                    MediaPlaybackService svc = MediaPlaybackService.get();
                    if (svc != null) svc.setNormGain(v);
                    ret.put("path", "service-gain");
                    ret.put("applied", gainDb);
                    ret.put("volume", v);
                }
                ret.put("ok", true);
                ret.put("session", session);
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "setLoudness", vxErr); }
    }

    @PluginMethod
    public void equalizerInfo(PluginCall call) {
        try {
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                ExoPlayer p = player();
                int session = p == null ? 0 : p.getAudioSessionId();
                Equalizer probe = new Equalizer(0, session);
                short bands = probe.getNumberOfBands();
                short[] range = probe.getBandLevelRange();
                int[] freqs = new int[bands];
                for (short i = 0; i < bands; i++) freqs[i] = probe.getCenterFreq(i) / 1000;
                JSArray arr = new JSArray();
                for (int f : freqs) arr.put(f);
                ret.put("ok", true);
                ret.put("bands", bands);
                ret.put("freqs", arr);
                ret.put("minLevel", range[0] / 100);
                ret.put("maxLevel", range[1] / 100);
                probe.release();
            } catch (Throwable t) {
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "equalizerInfo", vxErr); }
    }

    @PluginMethod
    public void setEqualizer(PluginCall call) {
        try {
        final boolean enabled = call.getBoolean("enabled", true);
        final JSArray bands = call.getArray("bands");
        onMain(() -> {
            JSObject ret = new JSObject();
            try {
                ExoPlayer p = player();
                if (p == null) { ret.put("ok", false); ret.put("error", "no player"); call.resolve(ret); return; }
                int session = p.getAudioSessionId();
                if (equalizer == null || equalizerSession != session) {
                    if (equalizer != null) { try { equalizer.release(); } catch (Throwable ignored) {} }
                    equalizer = new Equalizer(0, session);
                    equalizerSession = session;
                }
                equalizer.setEnabled(enabled);
                if (bands != null) {
                    short[] range = equalizer.getBandLevelRange();
                    short count = equalizer.getNumberOfBands();
                    int n = Math.min(bands.length(), count);
                    for (int i = 0; i < n; i++) {
                        double gain = bands.getDouble(i);
                        double frac = Math.max(0d, Math.min(1d, (gain + 12d) / 24d));
                        short level = (short) (range[0] + frac * (range[1] - range[0]));
                        equalizer.setBandLevel((short) i, level);
                    }
                }
                // Read the effect back and report what the phone actually holds,
                // not what we asked for. This is the difference between a screen
                // that looks right and an equaliser that is really attached.
                ret.put("ok", true);
                ret.put("session", session);
                ret.put("native", true);
                ret.put("enabled", equalizer.getEnabled());
                JSArray actual = new JSArray();
                short count = equalizer.getNumberOfBands();
                short[] range = equalizer.getBandLevelRange();
                for (short i = 0; i < count; i++) {
                    double span = Math.max(1, range[1] - range[0]);
                    actual.put(Math.round(((equalizer.getBandLevel(i) - range[0]) / span) * 24d - 12d));
                }
                ret.put("levels", actual);
            } catch (Throwable t) {
                lastError = "setEqualizer: " + t;
                ret.put("ok", false);
                ret.put("error", String.valueOf(t.getMessage()));
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "setEqualizer", vxErr); }
    }

    // Shuffle and repeat belong to the session, not to the page. The widget already
    // writes them there through a MediaController; these two give the app the same
    // door, so there is one owner instead of two flags that drift apart. Each one
    // resolves with what the player actually holds afterwards, which is what the
    // page then shows - not what it hoped to set.
    @PluginMethod
    public void setShuffleMode(PluginCall call) {
        try {
        final boolean on = call.getBoolean("on", false);
        onMain(() -> {
            JSObject out = new JSObject();
            try {
                ExoPlayer p = player();
                if (p != null) p.setShuffleModeEnabled(on);
                out.put("shuffle", p != null && p.getShuffleModeEnabled());
                out.put("repeat", repeatName(p));
            } catch (Throwable e) {
                lastError = "setShuffleMode: " + e;
            }
            call.resolve(out);
        });
        } catch (Throwable vxErr) { fail(call, "setShuffleMode", vxErr); }
    }

    @PluginMethod
    public void setRepeatMode(PluginCall call) {
        try {
        final String mode = call.getString("mode", "off");
        onMain(() -> {
            JSObject out = new JSObject();
            try {
                ExoPlayer p = player();
                if (p != null) {
                    p.setRepeatMode("one".equals(mode) ? androidx.media3.common.Player.REPEAT_MODE_ONE
                            : "all".equals(mode) ? androidx.media3.common.Player.REPEAT_MODE_ALL
                            : androidx.media3.common.Player.REPEAT_MODE_OFF);
                }
                out.put("shuffle", p != null && p.getShuffleModeEnabled());
                out.put("repeat", repeatName(p));
            } catch (Throwable e) {
                lastError = "setRepeatMode: " + e;
            }
            call.resolve(out);
        });
        } catch (Throwable vxErr) { fail(call, "setRepeatMode", vxErr); }
    }

    private static String repeatName(ExoPlayer p) {
        if (p == null) return "off";
        int rm = p.getRepeatMode();
        return rm == androidx.media3.common.Player.REPEAT_MODE_ONE ? "one"
                : rm == androidx.media3.common.Player.REPEAT_MODE_ALL ? "all" : "off";
    }

    @PluginMethod
    public void setRate(PluginCall call) {
        try {
        final double r = call.getDouble("rate", 1d);
        onMain(() -> {
            try {
                ExoPlayer p = player();
                if (p != null) p.setPlaybackSpeed((float) r);
            } catch (Throwable e) {
                lastError = "setRate: " + e;
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "setRate", vxErr); }
    }

    @PluginMethod
    public void stop(PluginCall call) {
        try {
        onMain(() -> {
            ExoPlayer p = player();
            if (p != null) {
                p.stop();
                // A stop is the end of this selection's rows: nothing from it may be
                // appended behind whatever comes next.
                try {
                    MediaPlaybackService svcGen = MediaPlaybackService.get();
                    if (svcGen != null) svcGen.setQueueGeneration(svcGen.queueGeneration() + 1);
                } catch (Throwable ignored) {}
                p.clearMediaItems();
            }
            call.resolve();
        });
        } catch (Throwable vxErr) { fail(call, "stop", vxErr); }
    }

    @PluginMethod
    public void getState(PluginCall call) {
        try {
        final JSObject ret = new JSObject();
        onMain(() -> {
            ExoPlayer p = player();
            if (p != null) {
                ret.put("position", p.getCurrentPosition() / 1000.0);
                ret.put("duration", p.getDuration() > 0 ? p.getDuration() / 1000.0 : 0);
                ret.put("playing", p.isPlaying());
                // the session owns shuffle and repeat - the widget writes them there -
                // so the app has to read them back or its buttons tell a second story
                ret.put("shuffle", p.getShuffleModeEnabled());
                int mode = p.getRepeatMode();
                ret.put("repeat", mode == androidx.media3.common.Player.REPEAT_MODE_ONE ? "one"
                        : mode == androidx.media3.common.Player.REPEAT_MODE_ALL ? "all" : "off");
                // What is in the session, not just where it is. The app is closed while
                // this keeps playing, so on a cold start the page has no track and no
                // queue of its own: without these it opens empty while the music plays
                // on, and the mini player cannot be drawn at all.
                int count = p.getMediaItemCount();
                ret.put("index", p.getCurrentMediaItemIndex());
                ret.put("count", count);
                JSArray queue = new JSArray();
                for (int i = 0; i < count && i < 500; i++) {
                    try {
                        MediaItem item = p.getMediaItemAt(i);
                        MediaMetadata md = item.mediaMetadata;
                        JSObject one = new JSObject();
                        one.put("uri", item.localConfiguration != null && item.localConfiguration.uri != null
                                ? item.localConfiguration.uri.toString() : "");
                        one.put("title", md.title == null ? "" : md.title.toString());
                        one.put("artist", md.artist == null ? "" : md.artist.toString());
                        one.put("album", md.albumTitle == null ? "" : md.albumTitle.toString());
                        queue.put(one);
                    } catch (Throwable ignored) { /* one unreadable item is not the queue */ }
                }
                ret.put("queue", queue);
            }
            call.resolve(ret);
        });
        } catch (Throwable vxErr) { fail(call, "getState", vxErr); }
    }

    private void startTicker() {
        if (ticker != null) return;
        ticker = new Runnable() {
            @Override
            public void run() {
                try {
                    tick();
                } catch (Throwable e) {
                    lastError = "ticker: " + e;
                }
                // Once a second: the bar has no animation of its own, and stepping it
                // twice a second redrew the notification for movement nobody can see.
                handler.postDelayed(this, 1000);
            }

            private void tick() {
                ExoPlayer p = player();
                if (p == null) {
                    handler.removeCallbacks(this);
                    ticker = null;
                    return;
                }
                // Paused, the position cannot move: notifying twice a second woke the
                // web view and re-rendered the bar all night for nothing. Send the first
                // one, then only when something actually changed.
                double pos = p.getCurrentPosition() / 1000.0;
                double dur = p.getDuration() > 0 ? p.getDuration() / 1000.0 : 0;
                boolean playingNow = p.isPlaying();
                if (playingNow || pos != lastPosReported || dur != lastDurReported
                        || playingNow != lastPlayingReported) {
                    lastPosReported = pos;
                    lastDurReported = dur;
                    lastPlayingReported = playingNow;
                    JSObject ev = new JSObject();
                    ev.put("position", pos);
                    ev.put("duration", dur);
                    ev.put("playing", playingNow);
                    notifyListeners("progress", ev);
                }

                // Shuffle and repeat can be changed from the widget, which talks to
                // the session and never to the page. Without this the app's own
                // buttons kept showing a mode the phone had already left.
                boolean sh = p.getShuffleModeEnabled();
                String repeat = repeatName(p);
                if (sh != lastShuffleReported || !repeat.equals(lastRepeatReported)) {
                    lastShuffleReported = sh;
                    lastRepeatReported = repeat;
                    JSObject modes = new JSObject();
                    modes.put("shuffle", sh);
                    modes.put("repeat", repeat);
                    notifyListeners("modes", modes);
                }

                boolean justSet = System.currentTimeMillis() - MediaPlaybackService.lastTimelineChangeAt() < 1200;
                if (p.getPlaybackState() == Player.STATE_ENDED && !endedSent && justSet) {
                    endedSent = true;
                    NativeDiag.note(getContext(), "ended-suppressed", "reason=just-set"
                            + " index=" + p.getCurrentMediaItemIndex() + " items=" + p.getMediaItemCount()
                            + " pos=" + p.getCurrentPosition() + " dur=" + p.getDuration());
                } else if (p.getPlaybackState() == Player.STATE_ENDED && !endedSent) {
                    endedSent = true;   // once per state, whatever the verdict below
                    long durMs = 0, posMs = 0;
                    int atIndex = -1, items = -1;
                    boolean hasNext = false, repeatAll = false;
                    try {
                        durMs = p.getDuration();
                        posMs = p.getCurrentPosition();
                        atIndex = p.getCurrentMediaItemIndex();
                        items = p.getMediaItemCount();
                        hasNext = p.hasNextMediaItem();
                        repeatAll = p.getRepeatMode() == Player.REPEAT_MODE_ALL;
                    } catch (Throwable ignored) { /* a released player answers nothing */ }
                    boolean real = com.venx.music.playback.EndedRule.isRealEnd(posMs, durMs, hasNext, repeatAll);
                    // Named either way: a suppressed end is the line that explains a queue
                    // that stopped, and a reported one explains a queue that moved.
                    NativeDiag.note(getContext(), real ? "ended" : "ended-suppressed",
                            "index=" + atIndex + " items=" + items + " pos=" + posMs + " dur=" + durMs
                            + " next=" + hasNext + " repeat=" + (repeatAll ? "all" : "off"));
                    if (real) notifyListeners("ended", new JSObject());
                }
                if (p.getPlaybackState() == Player.STATE_READY && p.getPlayWhenReady()) {
                    endedSent = false;
                }
            }
        };
        handler.post(ticker);
    }

    // ---------- writing tags back into the file ----------
    // A tag edit that only lived in this app would be a lie the moment the file
    // was rescanned, so the file itself is rewritten. Three rules, in order:
    // the new file is built in cache first, the original is copied aside before
    // anything is written, and what the file says afterwards is read back from
    // the file before this reports success. If the write leaves a file that no
    // longer decodes, the copy is put back.
    private String pendingTagTemp = null;
    private String pendingTagBackup = null;
    private String pendingTagUri = null;
    private JSObject pendingTagExpect = null;
    private PluginCall pendingTagCall = null;
    private androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest> tagConsentLauncher = null;

    @Override
    public void load() {
        try {
            tagConsentLauncher = getActivity().getActivityResultRegistry().register(
                    "venx-tag-write-consent",
                    new androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        PluginCall call = pendingTagCall;
                        pendingTagCall = null;
                        if (call == null) return;
                        if (result == null || result.getResultCode() != android.app.Activity.RESULT_OK) {
                            finishTagWrite(call, false, "cancelled");
                            return;
                        }
                        if (pendingTagUri == null) { call.reject("nothing to write"); return; }
                        performTagWrite(call, Uri.parse(pendingTagUri));
                    });
        } catch (Throwable e) {
            tagConsentLauncher = null;
        }
        // the page calls this too, but the plugin loads before the page is ready
        try { warmSession(); } catch (Throwable ignored) {}
        // leftovers from a download he abandoned go now, not the next time he happens
        // to download something
        new Thread(() -> {
            try { pruneDownloads(new java.io.File(getContext().getFilesDir(), "downloads")); }
            catch (Throwable ignored) {}
        }, "venx-prune").start();
    }

    // Reading a media-library file into the page. A tag edit is built in the
    // page, so the page needs the old bytes first. Capped: a whole song crossing
    // the bridge as text is real memory on both sides.
    private static final long MAX_READ_BYTES = 24L * 1024 * 1024;

    @PluginMethod
    public void readFile(PluginCall call) {
        try {
        final String uriStr = call.getString("uri");
        if (uriStr == null) { call.reject("missing uri"); return; }
        new Thread(() -> {
            try {
                java.io.InputStream in = getContext().getContentResolver().openInputStream(Uri.parse(uriStr));
                if (in == null) { call.reject("this file cannot be read"); return; }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[64 * 1024];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_READ_BYTES) { in.close(); call.reject("too large"); return; }
                    bos.write(buf, 0, n);
                }
                in.close();
                JSObject ret = new JSObject();
                ret.put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
                ret.put("size", total);
                call.resolve(ret);
            } catch (Throwable e) {
                call.reject("read failed: " + e.getMessage());
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "readFile", vxErr); }
    }

    @PluginMethod
    public void writeTags(PluginCall call) {
        try {
        final String uriStr = call.getString("uri");
        final String b64 = call.getString("data");
        if (uriStr == null || b64 == null) { call.reject("missing uri or data"); return; }
        final JSObject expect = call.getObject("expect", new JSObject());
        // "wt" empties the file before writing it, so writing the track that is playing
        // pulls the file out from under ExoPlayer - a stutter, a stop, or an error, for
        // the length of the write. The verify-and-restore protects the file, not the
        // playback, so say no plainly and let him pause first.
        try {
            String loaded = getContext().getSharedPreferences("venx_prefs", android.content.Context.MODE_PRIVATE)
                    .getString("lastUri", "");
            if (loaded != null && loaded.equals(uriStr) && MediaPlaybackService.get() != null) {
                call.reject("playing", "Pause the track before saving changes to it.");
                return;
            }
        } catch (Throwable ignored) { /* no stored state is not a reason to refuse */ }
        final Uri uri = Uri.parse(uriStr);
        // A tag write is a temp file, a copy of the original and a write back into
        // MediaStore - up to 24 MB of IO that used to run on the main looper.
        new Thread(() -> {
            try {
                // up to 24 MB of base64: decoded here, not on the thread every other
                // plugin call is queued behind
                final byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                if (bytes.length == 0) { call.reject("empty file"); return; }
                java.io.File temp = new java.io.File(getContext().getCacheDir(), "venx-tag-edit.bin");
                java.io.FileOutputStream fos = new java.io.FileOutputStream(temp);
                fos.write(bytes);
                fos.flush();
                fos.close();
                java.io.File backup = new java.io.File(getContext().getCacheDir(), "venx-tag-backup.bin");
                copyFromUri(uri, backup);
                pendingTagTemp = temp.getAbsolutePath();
                pendingTagBackup = backup.getAbsolutePath();
                pendingTagUri = uriStr;
                pendingTagExpect = expect;
                performTagWrite(call, uri);
            } catch (Throwable e) {
                call.reject("could not prepare the write: " + e.getMessage());
            }
        }, "venx-tag-write").start();
        } catch (Throwable vxErr) { fail(call, "writeTags", vxErr); }
    }

    private void copyFromUri(Uri uri, java.io.File out) throws java.io.IOException {
        java.io.InputStream in = getContext().getContentResolver().openInputStream(uri);
        if (in == null) throw new java.io.IOException("the file cannot be read");
        java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        fos.flush();
        fos.close();
        in.close();
    }

    private void performTagWrite(PluginCall call, Uri uri) {
        try {
            java.io.OutputStream os = getContext().getContentResolver().openOutputStream(uri, "wt");
            if (os == null) throw new java.io.IOException("the phone gave no way to write this file");
            java.io.FileInputStream in = new java.io.FileInputStream(pendingTagTemp);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.flush();
            os.close();
        } catch (SecurityException se) {
            // Android 11 and up makes the owner of the file approve a change to
            // it. The approval is asked once, and the write is retried after it.
            if (Build.VERSION.SDK_INT >= 30 && tagConsentLauncher != null) {
                try {
                    android.app.PendingIntent pi = MediaStore.createWriteRequest(
                            getContext().getContentResolver(), java.util.Collections.singletonList(uri));
                    pendingTagCall = call;
                    tagConsentLauncher.launch(new androidx.activity.result.IntentSenderRequest.Builder(pi.getIntentSender()).build());
                    return;
                } catch (Throwable e) {
                    finishTagWrite(call, false, "the phone would not ask for permission to write this file");
                    return;
                }
            }
            finishTagWrite(call, false, "the phone refused to let the app change this file");
            return;
        } catch (Throwable e) {
            finishTagWrite(call, false, "write failed: " + e.getMessage());
            return;
        }
        verifyTagWrite(call);
    }

    private void verifyTagWrite(PluginCall call) {
        String title = null, artist = null, album = null;
        long duration = -1;
        try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(getContext(), Uri.parse(pendingTagUri));
            title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) duration = Long.parseLong(d);
            r.release();
        } catch (Throwable e) { duration = -1; }

        if (duration <= 0) {
            // the file no longer reads as audio: put the copy back rather than
            // leave him with a broken song
            boolean restored = false;
            try {
                if (pendingTagBackup != null) {
                    java.io.FileInputStream in = new java.io.FileInputStream(pendingTagBackup);
                    java.io.OutputStream os = getContext().getContentResolver().openOutputStream(Uri.parse(pendingTagUri), "wt");
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    in.close();
                    os.flush();
                    os.close();
                    restored = true;
                }
            } catch (Throwable err) { restored = false; NativeDiag.record(getContext(), "tag-restore", err); }
            finishTagWrite(call, false, restored
                    ? "the file did not read back as audio, the original was put back"
                    : "the file did not read back as audio and the original could not be put back");
            return;
        }

        boolean match = true;
        if (pendingTagExpect != null) {
            String et = pendingTagExpect.getString("title", null);
            String ea = pendingTagExpect.getString("artist", null);
            String eb = pendingTagExpect.getString("album", null);
            if (et != null) match = match && et.equals(title == null ? "" : title);
            if (ea != null) match = match && ea.equals(artist == null ? "" : artist);
            if (eb != null) match = match && eb.equals(album == null ? "" : album);
        }
        rescanMedia(Uri.parse(pendingTagUri));
        JSObject back = new JSObject();
        back.put("title", title == null ? "" : title);
        back.put("artist", artist == null ? "" : artist);
        back.put("album", album == null ? "" : album);
        back.put("durationMs", duration);
        JSObject result = new JSObject();
        result.put("ok", true);
        result.put("verified", match);
        result.put("readBack", back);
        cleanupTagFiles();
        call.resolve(result);
    }

    // Other players read the media database, not the file, so it is asked to
    // look at the file again.
    private void rescanMedia(Uri uri) {
        try {
            String[] proj = { MediaStore.Audio.Media.DATA };
            Cursor c = getContext().getContentResolver().query(uri, proj, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    String path = c.getString(0);
                    if (path != null) android.media.MediaScannerConnection.scanFile(getContext(), new String[]{ path }, null, null);
                }
                c.close();
            }
        } catch (Throwable ignored) { /* the write itself already happened */ }
    }

    private void finishTagWrite(PluginCall call, boolean ok, String reason) {
        cleanupTagFiles();
        JSObject result = new JSObject();
        result.put("ok", ok);
        if (!ok) result.put("reason", reason == null ? "failed" : reason);
        call.resolve(result);
    }

    private void cleanupTagFiles() {
        try { if (pendingTagTemp != null) new java.io.File(pendingTagTemp).delete(); } catch (Throwable ignored) {}
        try { if (pendingTagBackup != null) new java.io.File(pendingTagBackup).delete(); } catch (Throwable ignored) {}
        pendingTagTemp = null;
        pendingTagBackup = null;
        pendingTagUri = null;
        pendingTagExpect = null;
        pendingTagCall = null;
    }

    // ---------- app folders on the phone ----------
    // A folder made in the app has to be a folder on the phone: it appears in
    // the file manager under Music, and a track he puts in it is really in it.
    // Android 11+ does not let an app create a directory in shared storage, so
    // this tries the path itself (allowed up to Android 10, and on 11+ only
    // with all-files access) and then asks the media database for a directory
    // row, which makes MediaProvider build the path. When neither is allowed
    // the folder is still made the moment the first track is written into it,
    // because MediaStore creates every directory named in a RELATIVE_PATH as it
    // writes the file. Either way the app shows one folder, never two.

    static String safeFolderName(String raw) {
        if (raw == null) return "";
        String name = raw.trim()
                .replaceAll("[\\\\/:*?\"<>|]", " ")
                .replaceAll("\\p{Cntrl}", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) return "";
        if (name.length() > 48) name = name.substring(0, 48).trim();
        return name;
    }

    private static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        int dot = n.lastIndexOf('.');
        String ext = dot >= 0 ? n.substring(dot + 1) : "";
        switch (ext) {
            case "mp3": return "audio/mpeg";
            case "m4a": case "mp4": return "audio/mp4";
            case "aac": return "audio/aac";
            case "flac": return "audio/flac";
            case "wav": return "audio/wav";
            case "ogg": return "audio/ogg";
            case "opus": return "audio/opus";
            case "wma": return "audio/x-ms-wma";
            case "amr": return "audio/amr";
            default: return "audio/*";
        }
    }

    @PluginMethod
    public void createMusicFolder(final PluginCall call) {
        try {
        final String name = safeFolderName(call.getString("name", ""));
        if (name.isEmpty()) { call.reject("no name"); return; }
        new Thread(new Runnable() {
            @Override
            public void run() {
                JSObject ret = new JSObject();
                String method = "";
                String error = null;
                java.io.File dir = new java.io.File(
                        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC), name);
                boolean ok = dir.isDirectory();
                if (ok) method = "existing";
                if (!ok) {
                    try {
                        ok = dir.mkdirs();
                        if (ok) method = "path";
                    } catch (Throwable t) {
                        error = t.getClass().getSimpleName() + ": " + t.getMessage();
                    }
                }
                if (!ok && Build.VERSION.SDK_INT >= 29) {
                    android.net.Uri row = null;
                    try {
                        ContentResolver cr = getContext().getContentResolver();
                        android.content.ContentValues values = new android.content.ContentValues();
                        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                        values.put(MediaStore.MediaColumns.MIME_TYPE, "vnd.android.document/directory");
                        values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_MUSIC + "/" + name);
                        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                        row = cr.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
                        if (row != null) {
                            android.content.ContentValues done = new android.content.ContentValues();
                            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                            cr.update(row, done, null, null);
                        }
                        ok = dir.isDirectory();
                        if (ok) {
                            method = "mediastore";
                            error = null;
                        } else {
                            // a row that is not a directory would sit on the phone
                            // as a stray file with the folder's name: take it back
                            if (row != null) {
                                try { cr.delete(row, null, null); } catch (Throwable ignored) {}
                            }
                            error = "media database did not make a directory";
                        }
                    } catch (Throwable t) {
                        error = t.getClass().getSimpleName() + ": " + t.getMessage();
                    }
                }
                ret.put("ok", ok);
                ret.put("name", name);
                ret.put("path", dir.getAbsolutePath());
                ret.put("relative", android.os.Environment.DIRECTORY_MUSIC + "/" + name);
                ret.put("method", method);
                ret.put("sdk", Build.VERSION.SDK_INT);
                if (error != null) ret.put("error", error);
                call.resolve(ret);
            }
        }).start();
        } catch (Throwable vxErr) { fail(call, "createMusicFolder", vxErr); }
    }

    @Override
    protected void handleOnDestroy() {
        stopWifi(null);
        if (ticker != null) handler.removeCallbacks(ticker);
        // A MediaController is a live connection to the service: not releasing it holds
        // both the connection and the service for the life of the process.
        try { if (controller != null) { controller.release(); controller = null; } } catch (Throwable ignored) {}
        synchronized (this) {
            try { if (controllerFuture != null) { controllerFuture.cancel(true); controllerFuture = null; } }
            catch (Throwable ignored) {}
        }
        itemListenersOn = null;
        errorListenersOn = null;
        super.handleOnDestroy();
    }
}
