package com.venx.music;

import android.content.Context;

/**
 * A short record of the failures the app used to swallow.
 *
 * Most of the catches in the native code are cleanup paths - releasing a codec,
 * closing a socket - where doing nothing is right. The ones recorded here are the
 * other kind: a cover that could not be decoded, a resume position that could not
 * be written, a sleep timer that was ignored. Those used to fail in silence, which
 * is how a dead control looks exactly like a working one. Each of them now leaves a
 * line that Device check can show.
 *
 * Bounded on purpose: the last 40 events, no file, no growth.
 */
public final class NativeDiag {

    private static final String PREFS = "venx_native_diag";
    private static final String KEY = "lines";
    private static final int MAX = 40;

    private NativeDiag() {}

    /** Records a failure without changing what the caller does about it. */
    public static void record(Context context, String where, Throwable err) {
        String what = err == null ? "failed" : (err.getClass().getSimpleName() + ": " + err.getMessage());
        note(context, where, what);
    }

    /**
     * A diagnostic is read off a screenshot or pasted into a report, so it carries a
     * count and a status, not something private. An error message is the one place a
     * path or a file name arrives on its own - a recording folder is named after
     * whoever was on the call - so paths and file names are replaced here, at the one
     * door every line goes through, rather than trusted to each caller.
     */
    public static String scrub(String what) {
        if (what == null) return "";
        String s = what;
        s = s.replaceAll("content://\\S+", "[path]");
        s = s.replaceAll("(?:[A-Za-z]:\\\\|/)(?:[^\\s/\\\\]+[/\\\\])+[^\\s/\\\\]*", "[path]");
        s = s.replaceAll("\\b[\\w .'-]+\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|amr|3gp|mp4|m4b|mka)\\b",
                "[file]");
        return s;
    }

    public static void note(Context context, String where, String what) {
        try {
            android.content.SharedPreferences p =
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String all = p.getString(KEY, "");
            StringBuilder sb = new StringBuilder();
            sb.append(where).append(": ").append(trim(scrub(what)));
            if (all != null && !all.isEmpty()) {
                String[] lines = all.split("\n");
                int from = Math.max(0, lines.length - (MAX - 1));
                for (int i = from; i < lines.length; i++) sb.append('\n').append(lines[i]);
            }
            p.edit().putString(KEY, sb.toString()).apply();
        } catch (Throwable ignored) { /* recording a failure must not fail */ }
    }

    /** The last few failures, newest first, short enough for one screen line. */
    public static String summary(Context context) {
        try {
            String all = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY, "");
            if (all == null || all.isEmpty()) return "";
            String[] lines = all.split("\n");
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (int i = 0; i < lines.length && shown < 3; i++) {
                String line = lines[i].trim();
                if (line.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" | ");
                sb.append(line);
                shown++;
            }
            if (lines.length > 3) sb.append(" | +").append(lines.length - 3);
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void clear(Context context) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
        } catch (Throwable ignored) {}
    }

    private static String trim(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').trim();
        return t.length() > 90 ? t.substring(0, 90) + "…" : t;
    }
}
