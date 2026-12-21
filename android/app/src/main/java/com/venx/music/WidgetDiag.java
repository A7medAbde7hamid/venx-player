package com.venx.music;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the widget has actually done lately: the last tap it received, and the
 * last time it rebuilt its cards (and how many succeeded). A widget that stopped
 * updating and a widget that is fine look exactly the same from inside the app,
 * so these two facts are written down where Device check can read them.
 */
public final class WidgetDiag {

    private static final String FILE = "venx_widget_diag";

    private WidgetDiag() { }

    public static void record(Context context, String kind, String detail) {
        try {
            SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            p.edit()
                    .putString("lastKind", kind)
                    .putString("lastDetail", detail == null ? "" : detail)
                    .putLong("lastAt", System.currentTimeMillis())
                    .putInt("taps", p.getInt("taps", 0) + ("tap".equals(kind) ? 1 : 0))
                    .apply();
        } catch (Throwable ignored) { /* diagnostics must never break the widget */ }
    }

    public static void recordUpdate(Context context, int ok, int total, String error) {
        try {
            SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            p.edit()
                    .putInt("updatedOk", ok)
                    .putInt("updatedTotal", total)
                    .putString("updateError", error == null ? "" : error)
                    .putLong("updatedAt", System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) { /* same */ }
    }

    /** An add that the host accepted or refused: the one event we could not see before. */
    public static void recordAdd(Context context, int ok, int total, String error) {
        try {
            SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            p.edit()
                    .putInt("addOk", ok)
                    .putInt("addTotal", total)
                    .putString("addError", error == null ? "" : error)
                    .putLong("addAt", System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) { /* same */ }
    }

    /** The block Device check shows. Plain strings, no secrets. */
    public static String summary(Context context) {
        try {
            SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            long lastAt = p.getLong("lastAt", 0);
            long updatedAt = p.getLong("updatedAt", 0);
            return "last action: " + p.getString("lastKind", "none")
                    + (lastAt > 0 ? " at " + new java.util.Date(lastAt).toString() : "")
                    + (p.getString("lastDetail", "").isEmpty() ? "" : " (" + p.getString("lastDetail", "") + ")")
                    + " | taps: " + p.getInt("taps", 0)
                    + " | cards updated: " + p.getInt("updatedOk", 0) + "/" + p.getInt("updatedTotal", 0)
                    + (updatedAt > 0 ? " at " + new java.util.Date(updatedAt).toString() : "")
                    + (p.getString("updateError", "").isEmpty() ? "" : " | last error: " + p.getString("updateError", ""))
                    + " | adds: " + p.getInt("addOk", 0) + "/" + p.getInt("addTotal", 0)
                    + (p.getLong("addAt", 0) > 0 ? " at " + new java.util.Date(p.getLong("addAt", 0)).toString() : "")
                    + (p.getString("addError", "").isEmpty() ? "" : " | add error: " + p.getString("addError", ""))
                    + (p.getString("card", "").isEmpty() ? "" : " | card: " + p.getString("card", ""));
        } catch (Throwable err) {
            return "widget diagnostics unavailable";
        }
    }

    /**
     * The card as it was last built: which composition, the size in dp the launcher gave
     * it, how many click handlers were actually applied out of how many the row has, and
     * any that the RemoteViews refused. A tap that opens the app instead of running its
     * command is either a handler that was never applied or a touch box that is not where
     * the glyph is; this line separates those two, and the size says whether the card is
     * the width the layout files were generated for.
     */
    public static void recordCard(Context context, String detail) {
        try {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                    .putString("card", detail == null ? "" : detail).apply();
        } catch (Throwable ignored) { /* same */ }
    }
}
