package com.venx.music;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/** Limits and parsing shared by the Android listener and local regression tests. */
final class WifiTransferPolicy {
    static final long MAX_FILE = 32L * 1024 * 1024;
    static final long MAX_SESSION = 128L * 1024 * 1024;
    static final int MAX_HEADERS = 8192;
    static final long WINDOW_MS = 10L * 60 * 1000;

    static String line(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < max; i++) {
            int next = in.read();
            if (next < 0) throw new EOFException();
            if (next == '\r') {
                if (in.read() != '\n') throw new IOException();
                return new String(bytes.toByteArray(), StandardCharsets.US_ASCII);
            }
            if (next < 32 || next > 126) throw new IOException();
            bytes.write(next);
        }
        throw new IOException();
    }

    static Map<String, String> query(URI uri) throws IOException {
        Map<String, String> out = new HashMap<>();
        String raw = uri.getRawQuery();
        if (raw == null) return out;
        for (String part : raw.split("&", -1)) {
            int at = part.indexOf('=');
            if (at < 1) throw new IOException();
            String key = URLDecoder.decode(part.substring(0, at), "UTF-8");
            String value = URLDecoder.decode(part.substring(at + 1), "UTF-8");
            if (out.put(key, value) != null) throw new IOException();
        }
        return out;
    }

    static boolean authorized(String expected, String supplied) {
        return expected != null && supplied != null && MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    static String safeName(String name) throws IOException {
        if (name == null || name.length() > 140 || !name.matches("(?iu).+\\.(mp3|m4a|aac|flac|ogg|wav|opus)$")) throw new IOException();
        String safe = name.replaceAll("[^\\p{L}\\p{M}\\p{N} ._-]", "_").trim();
        if (safe.isEmpty() || safe.startsWith(".")) throw new IOException();
        return safe;
    }

    static long length(String value, long remaining) throws IOException {
        if (value == null || !value.matches("[0-9]{1,9}")) throw new IOException();
        long length = Long.parseLong(value);
        if (length < 1 || length > MAX_FILE || length > remaining) throw new IOException();
        return length;
    }

    static void copyExactly(InputStream in, OutputStream out, long remaining) throws IOException {
        byte[] bytes = new byte[32768];
        while (remaining > 0) {
            int n = in.read(bytes, 0, (int) Math.min(remaining, bytes.length));
            if (n < 0) throw new EOFException();
            out.write(bytes, 0, n);
            remaining -= n;
        }
    }
}
