package com.venx.music;

import android.content.Context;

/**
 * The last thing that killed the app, written down before it dies.
 *
 * A process that dies a few seconds after launch leaves nothing behind: no screen, no
 * diagnostic, no clue. This installs the smallest possible handler on the default
 * uncaught path, records which thread threw and the first frames, and then lets the
 * system handle it exactly as before. The record is scrubbed by NativeDiag like every
 * other line, and Device check shows it on the next launch.
 */
public final class CrashLog {

    private static volatile boolean installed = false;

    private CrashLog() {}

    private static boolean isPluginThread(Thread thread) {
        if (thread == null || thread.getName() == null) return false;
        String n = thread.getName();
        return n.startsWith("CapacitorPlugins") || n.startsWith("Capacitor");
    }

    /** The cause's first frames, which is where the method name lives. */
    static String framesOf(Throwable error) {
        Throwable cause = error;
        while (cause != null && cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        if (cause == null) return "unknown";
        StringBuilder b = new StringBuilder(cause.getClass().getSimpleName());
        if (cause.getMessage() != null) b.append(": ").append(cause.getMessage());
        StackTraceElement[] trace = cause.getStackTrace();
        for (int i = 0; i < Math.min(4, trace.length); i++) {
            b.append(' ').append(trace[i].getClassName()).append('.')
                    .append(trace[i].getMethodName()).append(':').append(trace[i].getLineNumber());
        }
        return b.toString();
    }

    public static void install(Context context) {
        if (installed) return;
        installed = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                String where = thread == null ? "unknown" : thread.getName();
                String what = error == null ? "unknown" : error.getClass().getSimpleName() + ": " + error.getMessage();
                StringBuilder frames = new StringBuilder();
                StackTraceElement[] trace = error == null ? new StackTraceElement[0] : error.getStackTrace();
                for (int i = 0; i < Math.min(3, trace.length); i++) {
                    frames.append(' ').append(trace[i].getClassName()).append('.')
                            .append(trace[i].getMethodName()).append(':').append(trace[i].getLineNumber());
                }
                NativeDiag.note(app, "crash", where + " " + what + frames);
            } catch (Throwable ignored) { /* the handler must never make it worse */ }
            // A plugin method that throws is a failed call, not a dead app. Capacitor
            // rethrows it on its own thread, and that rethrow used to take the whole
            // process down a few seconds after launch with nothing on screen. It is
            // recorded - the frames name the method - and the process survives; the page
            // sees a call that never answered, which is a visible error rather than a
            // closed app.
            if (isPluginThread(thread)) {
                NativeDiag.note(app, "plugin-crash", framesOf(error));
                return;
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }
}
