package com.venx.music;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.mediarouter.app.MediaRouteButton;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.android.gms.cast.CastMediaControlIntent;
import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.cast.framework.CastSession;
import com.google.android.gms.cast.framework.CastState;
import com.google.android.gms.cast.framework.CastStateListener;
import com.google.android.gms.cast.framework.SessionManagerListener;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Locale;

/**
 * Casting to a TV on the same network.
 *
 * A TV cannot read the phone's files, so the track is served from a small HTTP
 * server that runs only while casting: one file, one random address, GET and
 * HEAD, with byte ranges so the TV can seek. Everything else answers 404. The
 * server stops when casting stops.
 */
@CapacitorPlugin(name = "VenxCast")
public class VenxCastPlugin extends Plugin {

    private CastContext castContext;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ServerSocket server;
    private String token;
    private File serving;
    private String contentType = "audio/mpeg";
    private MediaRouteButton routeButton;
    private boolean listenersReady = false;

    // ---------- state ----------
    private boolean playServicesPresent() {
        try {
            int status = GoogleApiAvailability.getInstance()
                    .isGooglePlayServicesAvailable(getContext());
            return status == ConnectionResult.SUCCESS;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String stateName() {
        if (!playServicesPresent()) return "unsupported";
        try {
            if (castContext == null) castContext = CastContext.getSharedInstance(getContext());
            switch (castContext.getCastState()) {
                case CastState.CONNECTED: return "connected";
                case CastState.CONNECTING: return "connecting";
                case CastState.NOT_CONNECTED: return "no-devices";
                case CastState.NO_DEVICES_AVAILABLE:
                default: return "no-devices";
            }
        } catch (Throwable ignored) {
            return "unsupported";
        }
    }

    private String deviceName() {
        try {
            CastSession s = castContext == null ? null : castContext.getSessionManager().getCurrentCastSession();
            if (s != null && s.isConnected()) return s.getCastDevice() == null ? "" : String.valueOf(s.getCastDevice().getFriendlyName());
        } catch (Throwable ignored) { /* no session */ }
        return "";
    }

    private void emit() {
        JSObject out = new JSObject();
        out.put("available", playServicesPresent());
        out.put("state", stateName());
        out.put("device", deviceName());
        out.put("serving", server != null && serving != null);
        notifyListeners("castState", out);
    }

    private void ensureListeners() {
        if (listenersReady) return;
        try {
            if (castContext == null) castContext = CastContext.getSharedInstance(getContext());
            castContext.addCastStateListener(new CastStateListener() {
                @Override public void onCastStateChanged(int newState) { emit(); }
            });
            castContext.getSessionManager().addSessionManagerListener(new SessionManagerListener<CastSession>() {
                @Override public void onSessionStarted(CastSession session, String sessionId) { emit(); }
                @Override public void onSessionResumed(CastSession session, boolean wasSuspended) { emit(); }
                @Override public void onSessionEnded(CastSession session, int error) { stopServer(); emit(); }
                @Override public void onSessionStartFailed(CastSession session, int error) { emit(); }
                @Override public void onSessionStarting(CastSession session) { emit(); }
                @Override public void onSessionEnding(CastSession session) { emit(); }
                @Override public void onSessionResuming(CastSession session, String sessionId) { emit(); }
                @Override public void onSessionResumeFailed(CastSession session, int error) { emit(); }
                @Override public void onSessionSuspended(CastSession session, int reason) { emit(); }
            }, CastSession.class);
            listenersReady = true;
        } catch (Throwable ignored) { /* no Play Services: state() reports unsupported */ }
    }

    @Override
    public void load() {
        ensureListeners();
    }

    @PluginMethod
    public void state(PluginCall call) {
        ensureListeners();
        JSObject out = new JSObject();
        out.put("available", playServicesPresent());
        out.put("state", stateName());
        out.put("device", deviceName());
        out.put("serving", server != null && serving != null);
        call.resolve(out);
    }

    /** Open the system device chooser. Used when he taps the cast button. */
    @PluginMethod
    public void showDialog(final PluginCall call) {
        if (!playServicesPresent()) {
            JSObject out = new JSObject();
            out.put("ok", false);
            out.put("reason", "unsupported");
            call.resolve(out);
            return;
        }
        ensureListeners();
        main.post(new Runnable() {
            @Override public void run() {
                try {
                    if (routeButton == null) {
                        routeButton = new MediaRouteButton(getContext());
                        routeButton.setRouteSelector(castContext.getMergedSelector());
                    }
                    routeButton.showDialog();
                    JSObject out = new JSObject();
                    out.put("ok", true);
                    out.put("state", stateName());
                    call.resolve(out);
                } catch (Throwable err) {
                    JSObject out = new JSObject();
                    out.put("ok", false);
                    out.put("reason", "dialog-failed");
                    out.put("message", String.valueOf(err.getMessage()));
                    call.resolve(out);
                }
            }
        });
    }

    /**
     * Serve one file and load it on the connected device. The URL carries a
     * random token, the server only answers that address, and it stops as soon
     * as casting stops.
     */
    @PluginMethod
    public void castTrack(final PluginCall call) {
        String path = call.getString("path", "");
        String title = call.getString("title", "");
        String artist = call.getString("artist", "");
        String mime = call.getString("contentType", "audio/mpeg");
        if (path == null || path.isEmpty()) {
            JSObject out = new JSObject(); out.put("ok", false); out.put("reason", "no-file");
            call.resolve(out); return;
        }
        File file = new File(path);
        if (!file.isFile()) {
            JSObject out = new JSObject(); out.put("ok", false); out.put("reason", "missing");
            call.resolve(out); return;
        }
        if (!playServicesPresent()) {
            JSObject out = new JSObject(); out.put("ok", false); out.put("reason", "unsupported");
            call.resolve(out); return;
        }
        try {
            ensureListeners();
            CastSession session = castContext.getSessionManager().getCurrentCastSession();
            if (session == null || !session.isConnected()) {
                JSObject out = new JSObject(); out.put("ok", false); out.put("reason", "not-connected");
                call.resolve(out); return;
            }
            String url = startServer(file, mime);
            if (url == null) {
                JSObject out = new JSObject(); out.put("ok", false); out.put("reason", "no-network");
                call.resolve(out); return;
            }
            MediaMetadata md = new MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK);
            md.putString(MediaMetadata.KEY_TITLE, title == null ? "" : title);
            md.putString(MediaMetadata.KEY_ARTIST, artist == null ? "" : artist);
            MediaInfo info = new MediaInfo.Builder(url)
                    .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                    .setContentType(mime == null || mime.isEmpty() ? "audio/mpeg" : mime)
                    .setMetadata(md)
                    .build();
            session.getRemoteMediaClient().load(info);
            JSObject out = new JSObject();
            out.put("ok", true);
            out.put("url", url);
            out.put("state", stateName());
            call.resolve(out);
        } catch (Throwable err) {
            JSObject out = new JSObject();
            out.put("ok", false);
            out.put("reason", "load-failed");
            out.put("message", String.valueOf(err.getMessage()));
            call.resolve(out);
        }
    }

    @PluginMethod
    public void stopCast(PluginCall call) {
        try {
            if (castContext != null) {
                CastSession s = castContext.getSessionManager().getCurrentCastSession();
                if (s != null) castContext.getSessionManager().endCurrentSession(true);
            }
        } catch (Throwable ignored) { /* nothing to stop */ }
        stopServer();
        JSObject out = new JSObject();
        out.put("ok", true);
        out.put("state", stateName());
        call.resolve(out);
    }

    // ---------- the server ----------
    private String lanAddress() {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) return addr.getHostAddress();
                }
            }
        } catch (Throwable ignored) { /* no network */ }
        return null;
    }

    private synchronized String startServer(File file, String mime) {
        serving = file;
        contentType = (mime == null || mime.isEmpty()) ? "audio/mpeg" : mime;
        if (server != null && token != null) {
            String ip = lanAddress();
            return ip == null ? null : "http://" + ip + ":" + server.getLocalPort() + "/" + token;
        }
        String ip = lanAddress();
        if (ip == null) return null;
        try {
            byte[] raw = new byte[12];
            new SecureRandom().nextBytes(raw);
            StringBuilder sb = new StringBuilder();
            for (byte b : raw) sb.append(String.format(Locale.ROOT, "%02x", b));
            token = sb.toString();
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(0));
            final ServerSocket listening = server;
            Thread thread = new Thread(new Runnable() {
                @Override public void run() {
                    while (!listening.isClosed()) {
                        try {
                            Socket socket = listening.accept();
                            serve(socket);
                        } catch (Throwable err) {
                            if (listening.isClosed()) return;
                        }
                    }
                }
            }, "venx-cast");
            thread.setDaemon(true);
            thread.start();
            return "http://" + ip + ":" + server.getLocalPort() + "/" + token;
        } catch (Throwable err) {
            stopServer();
            return null;
        }
    }

    private synchronized void stopServer() {
        try { if (server != null) server.close(); } catch (Throwable ignored) { /* already gone */ }
        server = null;
        token = null;
        serving = null;
    }

    private void serve(Socket socket) {
        try {
            socket.setSoTimeout(5000);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());
            String line = readLine(in);
            if (line == null) { socket.close(); return; }
            String[] parts = line.split(" ");
            if (parts.length < 2) { socket.close(); return; }
            String method = parts[0];
            String path = Uri.parse(parts[1]).getPath();
            long rangeStart = -1, rangeEnd = -1;
            while (true) {
                String header = readLine(in);
                if (header == null || header.isEmpty()) break;
                String lower = header.toLowerCase(Locale.ROOT);
                if (lower.startsWith("range:")) {
                    String value = header.substring(6).trim();
                    int dash = value.indexOf('-');
                    if (value.startsWith("bytes=") && dash > 6) {
                        try {
                            rangeStart = Long.parseLong(value.substring(6, dash).trim());
                            String tail = value.substring(dash + 1).trim();
                            if (!tail.isEmpty()) rangeEnd = Long.parseLong(tail);
                        } catch (NumberFormatException ignored) { rangeStart = -1; }
                    }
                }
            }
            File file = serving;
            String tok = token;
            if (file == null || tok == null || path == null || !path.equals("/" + tok)) {
                writeHeaders(out, "404 Not Found", "text/plain", 0, null, null);
                out.flush(); socket.close(); return;
            }
            long length = file.length();
            if (rangeStart >= 0 && rangeStart < length) {
                long end = (rangeEnd >= 0 && rangeEnd < length) ? rangeEnd : length - 1;
                long count = end - rangeStart + 1;
                writeHeaders(out, "206 Partial Content", contentType, count,
                        "bytes " + rangeStart + "-" + end + "/" + length, tok);
                if (!method.equals("HEAD")) {
                    try (FileInputStream fis = new FileInputStream(file)) {
                        long skipped = 0;
                        while (skipped < rangeStart) {
                            long n = fis.skip(rangeStart - skipped);
                            if (n <= 0) break;
                            skipped += n;
                        }
                        copyExactly(fis, out, count);
                    }
                }
            } else {
                writeHeaders(out, "200 OK", contentType, length, null, tok);
                if (!method.equals("HEAD")) {
                    try (FileInputStream fis = new FileInputStream(file)) {
                        copyExactly(fis, out, length);
                    }
                }
            }
            out.flush();
            socket.close();
        } catch (Throwable ignored) {
            try { socket.close(); } catch (Throwable ignored2) { /* gone */ }
        }
    }

    private void writeHeaders(OutputStream out, String status, String mime, long length, String contentRange, String tok) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(status).append("\r\n");
        sb.append("Content-Type: ").append(mime).append("\r\n");
        sb.append("Content-Length: ").append(length).append("\r\n");
        sb.append("Accept-Ranges: bytes\r\n");
        if (contentRange != null) sb.append("Content-Range: ").append(contentRange).append("\r\n");
        sb.append("Cache-Control: no-store\r\n");
        sb.append("Connection: close\r\n\r\n");
        out.write(sb.toString().getBytes("UTF-8"));
    }

    private static void copyExactly(InputStream in, OutputStream out, long count) throws IOException {
        byte[] buf = new byte[16 * 1024];
        long left = count;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) break;
            out.write(buf, 0, n);
            left -= n;
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 4096) throw new IOException("line too long");
        }
        if (c == -1 && sb.length() == 0) return null;
        return sb.toString();
    }
}
