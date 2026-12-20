package com.venx.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The whole home-screen card, drawn as one bitmap.
 *
 * RemoteViews could not hold the design he approved: every attempt lost the cover
 * size, the gradient, the spacing and a control or two, because a launcher widget
 * can only compose stock views with fixed dp. So the card is drawn here, at the
 * exact pixel size the launcher reports, and the widget shows one ImageView with
 * this bitmap; invisible buttons sit over the controls for the taps.
 *
 * One composition at every size, which is what makes the four read as one family:
 * the cover is the card's full height on the left, the words sit beside it, and the
 * control group is centred under them. Geometry is in dp and scales with density,
 * so a 3x1 and a 4x2 are drawn at their own proportions rather than scaled.
 */
public final class WidgetCard {

    private static final float RADIUS_DP = 20f;
    private static final float COVER_RADIUS_DP = 16f;
    private static final float INSET_DP = 4f;
    private static final float PAD_DP = 8f;
    private static final float GAP_DP = 6f;
    private static final float CONTROL_H_DP = 30f;

    private WidgetCard() {}

    /** The number of controls the card shows at this size. */
    public static int controlCount(int widthDp, int heightDp) {
        if (widthDp >= 220) return 5;   // 4x2, 4x1
        if (widthDp >= 150) return 3;   // 3x1
        return 3;                        // 2x2
    }

    public static Bitmap render(Context context, int widthDp, int heightDp, int coverWdp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art) {
        float density = context.getResources().getDisplayMetrics().density;
        int w = Math.max(60, Math.round(widthDp * density));
        int h = Math.max(40, Math.round(heightDp * density));
        // RemoteViews has a bitmap ceiling, and a card over it makes the update throw -
        // which is how a widget stops following playback without saying anything. Cap
        // the longest side at 512px; a card is never wider than that on a phone.
        int longest = Math.max(w, h);
        if (longest > 512) {
            float k = 512f / longest;
            w = Math.round(w * k);
            h = Math.round(h * k);
            density = density * k;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        int primary = palette == null ? 0xff1a1113 : android.graphics.Color.rgb(palette[0], palette[1], palette[2]);
        int second = palette == null ? 0xff0b0b0f : android.graphics.Color.rgb(palette[3], palette[4], palette[5]);
        int ink = palette == null ? 0xffffffff : ArtPalette.onColor(primary & 0xffffff);
        int inkSoft = (ink == 0xffffffff) ? 0xccffffff : 0x99101014;

        // the field: the cover's colour into its second colour, corners cut in
        p.setShader(new LinearGradient(0, 0, w, h, primary, second, Shader.TileMode.CLAMP));
        float radius = RADIUS_DP * density;
        c.drawRoundRect(new RectF(0, 0, w, h), radius, radius, p);
        p.setShader(null);

        float inset = INSET_DP * density;
        float pad = PAD_DP * density;
        float controlH = CONTROL_H_DP * density;
        // The cover is the row's height, never the card's: on a tall card that is the
        // space above the control row, on a short card the whole card is the row. It
        // is a square tile with margin around it, which is the shape he approved -
        // a slab running edge to edge is what made the last one stop looking like it.
        boolean squareCard = widthDp < 150;
        // 4x2: the row above the controls. 4x1 and 3x1: the card's height. 2x2: a
        // 56dp tile at the top, because a taller one leaves the words nowhere.
        float coverH = tallComposition(heightDp) ? (h - 2 * pad - controlH)
                : (squareCard ? 44 * density : (widthDp < 200 ? 40 * density : 48 * density));
        float coverW = coverH;
        float coverTop = (tallComposition(heightDp) || squareCard) ? pad : inset;
        float coverLeft = (tallComposition(heightDp) || squareCard) ? pad : inset;
        RectF cover = new RectF(coverLeft, coverTop, coverLeft + coverW, coverTop + coverH);
        float cr = COVER_RADIUS_DP * density;
        if (art != null) {
            Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
            Bitmap square = squareCrop(art);
            float sx = coverW / square.getWidth();
            float sy = coverH / square.getHeight();
            img.setShader(new android.graphics.BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .getClass() == null ? null : null);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(sx, sy);
            android.graphics.BitmapShader sh = new android.graphics.BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            img.setShader(sh);
            c.drawRoundRect(cover, cr, cr, img);
        } else {
            p.setColor(0x33ffffff);
            c.drawRoundRect(cover, cr, cr, p);
        }

        int controls = controlCount(widthDp, heightDp);
        float controlsTop = h - inset - controlH;
        // where the words go, and where the controls go: the words stop where the
        // controls begin, so the two can never run into each other
        float textLeft = cover.right + pad;
        float textWidth = Math.max(10, (w - pad) - textLeft);
        boolean square = squareCard;
        // a short card has less width to share, so its glyphs are drawn smaller: the
        // title has to stay readable, and a control is a target, not a picture
        boolean shortCard = !tallComposition(heightDp) && !squareCard;
        float[] widths = controls == 5
                ? (shortCard ? new float[]{22, 22, 26, 22, 22} : new float[]{26, 26, 32, 26, 26})
                : (shortCard ? new float[]{26, 30, 26} : new float[]{30, 36, 30});
        float total = 0;
        for (float x : widths) total += x * density;
        total += (shortCard ? 4f : GAP_DP) * density * (widths.length - 1);
        float gx = shortCard ? (w - total - pad) : (w - total) / 2f;
        if (shortCard) textWidth = Math.max(10, (gx - pad) - textLeft);
        float cy = shortCard ? (h / 2f) : (controlsTop + controlH / 2f);
        float titleSize = (square ? 13f : (tallComposition(heightDp) ? 15f : 12f)) * density;
        float artistSize = titleSize * 0.78f;
        boolean showArtist = !square && textWidth > 60 * density;

        float coverCentre = coverTop + coverH / 2f;

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(titleSize);
        text.setColor(ink);
        // the block's centre is the cover's centre: the title's baseline sits above it
        // and the artist's below, so the two read as one block against the tile
        float baseline = coverCentre - artistSize * 0.1f;
        if (square) {
            // the words go under the tile at 2x2: beside it there is no room for a word
            textLeft = coverLeft;
            textWidth = w - coverLeft - pad;
            baseline = cover.bottom + titleSize * 1.05f;
            showArtist = false;
        }
        c.drawText(ellipsize(title, text, textWidth), textLeft, baseline, text);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        if (showArtist) {
            text.setTextSize(artistSize);
            text.setColor(inkSoft);
            c.drawText(ellipsize(artist == null ? "" : artist, text, textWidth), textLeft,
                    baseline + artistSize * 1.45f, text);
        }

        // One tight group with even 6dp gaps, centred in the card - not a row spread
        // across it. The invisible buttons in the layout use the same widths and the
        // same centring, so a tap lands on the glyph it looks like it lands on.
        Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyph.setColor(ink);
        glyph.setStyle(Paint.Style.FILL);
        for (int i = 0; i < controls; i++) {
            float cx = gx + widths[i] * density / 2f;
            if (controls == 5) {
                if (i == 0) drawShuffle(c, glyph, cx, cy, density);
                else if (i == 1) drawPrev(c, glyph, cx, cy, density);
                else if (i == 2) drawPlayPause(c, glyph, cx, cy, density, playing);
                else if (i == 3) drawNext(c, glyph, cx, cy, density);
                else drawRepeat(c, glyph, cx, cy, density);
            } else {
                if (i == 0) drawPrev(c, glyph, cx, cy, density);
                else if (i == 1) drawPlayPause(c, glyph, cx, cy, density, playing);
                else drawNext(c, glyph, cx, cy, density);
            }
            gx += widths[i] * density + (shortCard ? 4f : GAP_DP) * density;
        }
        return out;
    }

    private static boolean tallComposition(int heightDp) { return heightDp >= 96; }

    private static Bitmap squareCrop(Bitmap src) {
        int size = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - size) / 2;
        int y = (src.getHeight() - size) / 2;
        return Bitmap.createBitmap(src, x, y, size, size);
    }

    private static String ellipsize(String s, Paint p, float maxWidth) {
        if (s == null) return "";
        if (p.measureText(s) <= maxWidth) return s;
        String cut = s;
        while (cut.length() > 1 && p.measureText(cut + "…") > maxWidth) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    private static void drawPlayPause(Canvas c, Paint p, float cx, float cy, float d, boolean playing) {
        float s = 9f * d;
        if (playing) {
            c.drawRoundRect(new RectF(cx - s * 0.55f, cy - s, cx - s * 0.12f, cy + s), 2 * d, 2 * d, p);
            c.drawRoundRect(new RectF(cx + s * 0.12f, cy - s, cx + s * 0.55f, cy + s), 2 * d, 2 * d, p);
        } else {
            Path t = new Path();
            t.moveTo(cx - s * 0.55f, cy - s);
            t.lineTo(cx + s * 0.85f, cy);
            t.lineTo(cx - s * 0.55f, cy + s);
            t.close();
            c.drawPath(t, p);
        }
    }

    private static void drawPrev(Canvas c, Paint p, float cx, float cy, float d) {
        float s = 7f * d;
        c.drawRect(cx - s * 0.9f, cy - s, cx - s * 0.55f, cy + s, p);
        Path t = new Path();
        t.moveTo(cx + s * 0.8f, cy - s);
        t.lineTo(cx - s * 0.45f, cy);
        t.lineTo(cx + s * 0.8f, cy + s);
        t.close();
        c.drawPath(t, p);
    }

    private static void drawNext(Canvas c, Paint p, float cx, float cy, float d) {
        float s = 7f * d;
        c.drawRect(cx + s * 0.55f, cy - s, cx + s * 0.9f, cy + s, p);
        Path t = new Path();
        t.moveTo(cx - s * 0.8f, cy - s);
        t.lineTo(cx + s * 0.45f, cy);
        t.lineTo(cx - s * 0.8f, cy + s);
        t.close();
        c.drawPath(t, p);
    }

    private static void drawShuffle(Canvas c, Paint p, float cx, float cy, float d) {
        float s = 7f * d;
        Paint line = new Paint(p);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.6f * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - s, cy + s * 0.8f, cx + s, cy - s * 0.8f, line);
        c.drawLine(cx - s, cy - s * 0.8f, cx + s, cy + s * 0.8f, line);
        c.drawLine(cx + s * 0.45f, cy - s * 0.8f, cx + s, cy - s * 0.8f, line);
        c.drawLine(cx + s * 0.45f, cy + s * 0.8f, cx + s, cy + s * 0.8f, line);
    }

    private static void drawRepeat(Canvas c, Paint p, float cx, float cy, float d) {
        float s = 7f * d;
        Paint line = new Paint(p);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.6f * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawRoundRect(new RectF(cx - s, cy - s * 0.75f, cx + s, cy + s * 0.75f), s * 0.6f, s * 0.6f, line);
        Path t = new Path();
        t.moveTo(cx + s * 0.35f, cy - s * 0.75f);
        t.lineTo(cx + s, cy - s * 0.75f);
        t.lineTo(cx + s, cy - s * 0.15f);
        c.drawPath(t, line);
    }
}
