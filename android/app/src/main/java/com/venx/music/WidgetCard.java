package com.venx.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The home-screen card, drawn as one bitmap.
 *
 * RemoteViews could not hold this design: a launcher widget can only compose stock
 * views at fixed dp, and every attempt lost the cover, the glass, the spacing or a
 * control. So the card is drawn here at the exact pixel size the launcher reports and
 * the widget shows one ImageView with this bitmap. Invisible buttons sit over the
 * glyphs for the taps, at the positions this file computes - {@link #geo} is the only
 * place that geometry is written down, and the layout files are generated to match it.
 *
 * The look he approved: a dark glass capsule, the artwork on the leading edge, two
 * lines, a quiet progress line and one row of plain glyphs. The tint is the artwork's
 * own colour, so the card changes with the song; with no artwork the card is grey.
 * Arabic mirrors the composition - artwork on the right, words right-aligned, the bar
 * filling from the right - from the same numbers through one direction flag. The
 * transport itself keeps its left-to-right order in every language.
 */
public final class WidgetCard {

    /** The three compositions. 4x1 and 3x1 share one: the column simply has more room. */
    public static final int TALL = 0, SQUARE = 1, SHORT = 2;

    public static int composition(int widthDp, int heightDp) {
        if (heightDp < 96) return SHORT;            // 4x1 and 3x1
        if (widthDp >= heightDp * 1.4f) return TALL; // 4x2 and anything wider than tall
        return SQUARE;                               // 2x2, and square cells on any grid
    }

    /** Every number the card is drawn from, in dp, for one size and one direction.
     *  Public so the tap targets can be checked against it rather than guessed. */
    public static final class Geo {
        public int w, h, count;
        public float pad, artSize, artX, artY;
        public float colLeft, colW, titleY, titleSize, artistY, artistSize, barY;
        public float rowLeft, rowCentreY, rowW, btnW, gap, glyph, radius;
        public boolean rtl, centre;
    }

    /** The width below which five controls pinch in a 4x1: at 198dp the column is 124dp,
     *  five 20dp boxes and four 6dp gaps. Narrower than that, three controls with the
     *  room they need read better than five squeezed together. */
    public static final int FIVE_FIT_DP = 198;

    /** Below this a square card is too narrow for the wide three-control row. */
    public static final int SQUARE_WIDE_DP = 146;

    public static Geo geo(int w, int h, boolean rtl) {
        Geo g = new Geo();
        g.w = w; g.h = h; g.rtl = rtl;
        int comp = composition(w, h);
        if (comp == TALL) {
            g.pad = 12; g.artSize = 86; g.artY = 12;
            g.colW = Math.max(70, w - 110 - 12);
            g.colLeft = rtl ? 12 : 110;
            g.titleY = 16; g.titleSize = 15; g.artistY = 38; g.artistSize = 11.5f;
            // The glyph spacing and the layout's weighted spacers are derived from the
            // same numbers, so a wider button alone moves the taps off the glyphs; the
            // width stays 20 and the row keeps its 28dp height. Enlarging it needs the
            // drawing and the layout changed together, which is a design change.
            g.count = 5; g.btnW = 20; g.glyph = 18;
            g.barY = h - 46; g.rowCentreY = h - 26;
            spread(g);
        } else if (comp == SQUARE) {
            // One design at 160dp. The artwork and the words scale with the cell but stop
            // before they reach the bar; the controls keep their real dp, so the tap
            // targets sit exactly on the glyphs, and they narrow below 146dp where the
            // wide row would run off a small card.
            float k = Math.min(w, h) / 160f;
            float kt = Math.min(k, Math.max(0.4f, (h - 58) / 101f));
            g.centre = true;
            g.pad = 10; g.artSize = 62 * kt; g.artY = 12 * kt;
            g.colW = w - 20; g.colLeft = 10;
            g.titleY = 84 * kt; g.titleSize = 14.5f * kt;
            g.artistY = 102 * kt; g.artistSize = 11 * kt;
            g.barY = h - 38;
            g.count = 3;
            boolean wide = w >= SQUARE_WIDE_DP;
            g.btnW = wide ? 26 : 22;
            g.gap = wide ? 24 : 12;
            g.glyph = wide ? 18 : 16;
            g.rowCentreY = h - 20;
            g.rowW = 3 * g.btnW + 2 * g.gap;
            g.rowLeft = (w - g.rowW) / 2f;
            g.artX = (w - g.artSize) / 2f;
        } else {
            // A one-row card is about 40dp tall. A fixed 44dp cover starting 10dp down
            // therefore ended 14dp below the card, and the card's own bounds sliced it:
            // the cover sat flush on the bottom edge with the card's fill beside it,
            // which is exactly what he photographed. The cover now fits the height it
            // has, centred, and the text column starts after whatever width it takes.
            g.pad = 10;
            g.artSize = Math.max(22f, Math.min(44f, h - 16));
            g.artY = (h - g.artSize) / 2f;
            g.colW = Math.max(56, w - 2 * g.pad - g.artSize - 10);
            g.colLeft = rtl ? g.pad : g.pad + g.artSize + 10;
            g.titleY = 6; g.titleSize = 13; g.artistY = 21; g.artistSize = 10.5f;
            g.glyph = 18;
            g.barY = h - 30; g.rowCentreY = h - 15;
            boolean five = w >= FIVE_FIT_DP;
            g.count = five ? 5 : 3;
            g.btnW = five ? 20 : 26;
            spread(g);
        }
        if (comp != SQUARE) g.artX = rtl ? w - g.pad - g.artSize : g.pad;
        // The card's own corner, as a share of the card rather than a fixed number, so the
        // 4x2 and a 2x2 of the same height read as one family. The floor keeps the short
        // cards from turning into rectangles; the cap keeps a big square from becoming a
        // circle.
        g.radius = Math.max(10f, Math.min(Math.min(w, h) * 0.11f, Math.min(h / 2f, 24f)));
        return g;
    }

    /** The glyph row fills the text column: the bar and the buttons share both edges at
     *  every width, so the row never floats in the middle of an empty half-card. */
    private static void spread(Geo g) {
        int n = g.count;
        g.gap = n > 1 ? Math.max(6f, (g.colW - n * g.btnW) / (n - 1)) : 0;
        g.rowW = g.colW;
        g.rowLeft = g.colLeft;
    }

    private WidgetCard() {}

    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art,
                                float progress, long posMs, long durMs) {
        return render(context, widthDp, heightDp, palette, title, artist, playing, art,
                progress, posMs, durMs, null, false);
    }

    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art,
                                float progress, long posMs, long durMs, String idle, boolean rtl) {
        return render(context, widthDp, heightDp, palette, title, artist, playing, art,
                progress, posMs, durMs, idle, rtl, 0);
    }

    /** The same card, with one frame of the little equaliser that moves while it plays.
     *  A widget cannot run an animation, so the frames are drawn and swapped on the
     *  service's one-second tick: motion he can see, at a rate the launcher accepts. */
    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art,
                                float progress, long posMs, long durMs, String idle, boolean rtl,
                                int eqFrame) {
        float density = context.getResources().getDisplayMetrics().density;
        int w = Math.max(60, Math.round(widthDp * density));
        int h = Math.max(40, Math.round(heightDp * density));
        int longest = Math.max(w, h);
        if (longest > 512) {
            float k = 512f / longest;
            w = Math.round(w * k);
            h = Math.round(h * k);
            density = density * k;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float d = density;
        Geo g = geo(Math.round(w / d), Math.round(h / d), rtl);

        // The tint is the artwork's colour. No artwork means no colour at all: a grey
        // card, not a brand colour pretending to be the song.
        int tr, tg, tb;
        if (palette == null) { tr = 118; tg = 118; tb = 118; }
        else { tr = clamp255(palette[0]); tg = clamp255(palette[1]); tb = clamp255(palette[2]); }
        int tint = android.graphics.Color.rgb(tr, tg, tb);
        int accent = lighten(tint);

        drawGlass(c, w, h, g, tint, tr, tg, tb, d);
        if (art != null) drawArt(c, art, g, d);

        String t = title == null ? "" : title;
        String a = (artist == null || artist.trim().isEmpty()) ? (idle == null ? "" : idle) : artist;

        // the bars take the end of the title line, so the title is measured against
        // what is left of it: a title that runs under the bars is a title half read
        drawWords(c, g, t, a, d, playing ? EQ_RESERVE_DP : 0f);
        if (playing) drawEq(c, g, accent, d, eqFrame);
        drawBar(c, g, progress, accent, d);
        drawControls(c, g, playing, accent, d);
        return out;
    }

    // ---------- the glass -------------------------------------------------------

    private static void drawGlass(Canvas c, float w, float h, Geo g, int tint, int tr, int tg, int tb, float d) {
        float radius = g.radius * d;   // one share of the card, whatever its size
        RectF box = new RectF(0, 0, w, h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // translucent, so his wallpaper shows through the card and moves as he scrolls
        p.setColor(0xB00A0B0E);
        c.drawRoundRect(box, radius, radius, p);

        // the song's colour, laid over it
        p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{withAlpha(tint, 96), withAlpha(tint, 34), withAlpha(tint, 66)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(null);

        // a bloom of the same colour behind the artwork, so the tint looks lit
        float bx = g.artX * d + g.artSize * d / 2f;
        float by = g.artY * d + g.artSize * d / 2f;
        p.setShader(new RadialGradient(bx, by, Math.max(1f, g.artSize * d * 1.7f),
                withAlpha(tint, 120), withAlpha(tint, 0), Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(null);

        // light along the top edge, shade along the bottom
        p.setShader(new LinearGradient(0, 0, 0, h * 0.45f,
                withAlpha(0xffffff, 40), withAlpha(0xffffff, 0), Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(new LinearGradient(0, h * 0.55f, 0, h,
                withAlpha(0x000000, 0), withAlpha(0x000000, 90), Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(null);

        // the rim: one hairline, brighter along the top
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d));
        p.setColor(withAlpha(0xffffff, 38));
        c.drawRoundRect(new RectF(d * 0.5f, d * 0.5f, w - d * 0.5f, h - d * 0.5f), radius, radius, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawArt(Canvas c, Bitmap art, Geo g, float d) {
        float size = g.artSize * d;
        float left = g.artX * d, top = g.artY * d;
        RectF box = new RectF(left, top, left + size, top + size);
        int s = Math.min(art.getWidth(), art.getHeight());
        int sx = (art.getWidth() - s) / 2, sy = (art.getHeight() - s) / 2;
        Bitmap square = Bitmap.createBitmap(art, sx, sy, s, s);
        Matrix m = new Matrix();
        m.setScale(size / s, size / s);
        m.postTranslate(left, top);
        android.graphics.BitmapShader sh = new android.graphics.BitmapShader(
                square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        sh.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(sh);
        float r = size * 0.22f;
        c.drawRoundRect(box, r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d));
        p.setColor(withAlpha(0xffffff, 30));
        c.drawRoundRect(box, r, r, p);
    }

    // ---------- words, bar, glyphs ----------------------------------------------

    private static final float EQ_RESERVE_DP = 13f;

    private static void drawWords(Canvas c, Geo g, String title, String artist, float d) {
        drawWords(c, g, title, artist, d, 0f);
    }

    private static void drawWords(Canvas c, Geo g, String title, String artist, float d, float reserveDp) {
        float colLeft = g.colLeft * d, colW = Math.max(20f * d, g.colW * d - reserveDp * d);

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tp.setTextSize(g.titleSize * d);
        tp.setColor(0xF2FFFFFF);
        String t = ellipsize(title, tp, colW);
        c.drawText(t, alignX(t, tp, colLeft, colW, g.rtl, g.centre), g.titleY * d + g.titleSize * d * 0.80f, tp);

        if (artist == null || artist.isEmpty()) return;
        Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
        ap.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        ap.setTextSize(g.artistSize * d);
        ap.setColor(0x99FFFFFF);
        String a = ellipsize(artist, ap, colW);
        c.drawText(a, alignX(a, ap, colLeft, colW, g.rtl, g.centre), g.artistY * d + g.artistSize * d * 0.80f, ap);
    }

    /** Text sits at its own leading edge: left in English, right in Arabic. */
    private static float alignX(String s, Paint p, float colLeft, float colW, boolean rtl, boolean centre) {
        if (centre) return colLeft + (colW - p.measureText(s)) / 2f;
        return rtl ? colLeft + colW - p.measureText(s) : colLeft;
    }

    // Three bars that rise and fall on the tick. Heights are a fixed table, not a
    // measurement of the audio: a widget has no access to the waveform, and a fake
    // that looks alive is honest about being decoration.
    private static final float[][] EQ_FRAMES = {
            {0.45f, 1.00f, 0.62f},
            {0.78f, 0.52f, 0.92f},
            {1.00f, 0.68f, 0.44f},
            {0.58f, 0.88f, 0.74f},
    };

    private static void drawEq(Canvas c, Geo g, int accent, float d, int frame) {
        try {
            float barW = 2.2f * d, gap = 2.4f * d;
            float maxH = Math.max(6f * d, g.titleSize * d * 0.62f);
            float totalW = barW * 3 + gap * 2;
            float x = g.rtl ? g.colLeft * d + 1.5f * d : (g.colLeft + g.colW) * d - totalW - 1.5f * d;
            float baseY = g.titleY * d + g.titleSize * d * 0.72f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor((accent & 0x00FFFFFF) | 0xCC000000);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(barW);
            float[] hs = EQ_FRAMES[Math.abs(frame) % EQ_FRAMES.length];
            for (int i = 0; i < 3; i++) {
                float hh = maxH * hs[i];
                float cx = x + i * (barW + gap) + barW / 2f;
                c.drawLine(cx, baseY, cx, baseY - hh, p);
            }
        } catch (Throwable ignored) { /* decoration never breaks the card */ }
    }

    private static void drawBar(Canvas c, Geo g, float progress, int accent, float d) {
        // the bar and the glyph row are the same width on the same axis, at every size
        float colLeft = g.rowLeft * d, colW = g.rowW * d;
        float y = g.barY * d;
        float h = Math.max(2.5f, 3f * d);
        float r = h / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x3DFFFFFF);
        c.drawRoundRect(new RectF(colLeft, y, colLeft + colW, y + h), r, r, p);

        float frac = Math.max(0f, Math.min(1f, progress));
        float fill = colW * frac;
        if (fill > 0.5f) {
            p.setColor(accent);
            float l = g.rtl ? colLeft + colW - fill : colLeft;
            c.drawRoundRect(new RectF(l, y, l + fill, y + h), r, r, p);
        }
        // the playhead, so the line reads as a position and not a rule
        float kx = g.rtl ? colLeft + colW - fill : colLeft + fill;
        p.setColor(accent);
        c.drawCircle(kx, y + h / 2f, Math.max(2.4f, 4f * d), p);
    }

    private static void drawControls(Canvas c, Geo g, boolean playing, int accent, float d) {
        // The transport is NOT mirrored. Shuffle, previous, play, next, repeat run left to
        // right in both languages, the way Samsung and Spotify do it: a mirrored next is
        // the previous icon, so a mirrored row cannot be told apart from swapped buttons.
        // The card mirrors around it - artwork, words, and the bar's fill direction.
        String[] logical = g.count == 5
                ? new String[]{"shuffle", "prev", "play", "next", "repeat"}
                : new String[]{"prev", "play", "next"};
        for (int i = 0; i < logical.length; i++) {
            String kind = logical[i];
            float cx = g.rowLeft * d + (i * (g.btnW + g.gap) + g.btnW / 2f) * d;
            float cy = g.rowCentreY * d;
            boolean play = "play".equals(kind);
            int colour = play ? accent : 0xE0FFFFFF;
            drawGlyph(c, play && playing ? "pause" : kind, cx, cy, g.glyph * d, colour, d);
        }
    }

    /**
     * Every glyph is drawn from one 24-unit box, so a single number (its size) places it.
     *
     * They are one family: the same stroke weight, the same corner rounding, and no sharp
     * point anywhere. The shapes that are solid - play, the two skips, pause - are filled
     * with rounded corners; the two arrows are stroked with round caps and round joins, so
     * every bend and every arrow head is soft. Nothing is smaller than 2 units at 24, so
     * each glyph still reads at 20dp in the 4x1.
     */
    private static void drawGlyph(Canvas c, String kind, float cx, float cy, float size, int colour,
                                  float d) {
        float k = size / 24f;
        float ox = cx - size / 2f, oy = cy - size / 2f;
        // one weight for everything: 2.4 units of the 24-unit box
        float stroke = Math.max(1.5f, 2.4f * k);
        float round = 2.3f;          // corner rounding of the solid shapes, in box units
        Path path = new Path();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        boolean stroked = false;

        switch (kind) {
            case "play":
                roundedPoly(path, ox, oy, k, round, new float[]{8.4f, 4.6f, 19.6f, 12f, 8.4f, 19.4f});
                break;
            case "pause":
                roundedBar(path, ox, oy, k, 7.1f, 4.8f, 10.1f, 19.2f, 1.5f);
                roundedBar(path, ox, oy, k, 13.9f, 4.8f, 16.9f, 19.2f, 1.5f);
                break;
            case "prev":
                roundedBar(path, ox, oy, k, 5.4f, 4.8f, 8.4f, 19.2f, 1.5f);
                roundedPoly(path, ox, oy, k, round, new float[]{19.8f, 4.6f, 19.8f, 19.4f, 9.6f, 12f});
                break;
            case "next":
                roundedBar(path, ox, oy, k, 15.6f, 4.8f, 18.6f, 19.2f, 1.5f);
                roundedPoly(path, ox, oy, k, round, new float[]{4.2f, 4.6f, 4.2f, 19.4f, 14.4f, 12f});
                break;
            case "repeat":
                stroked = true;
                // top arrow out to the right, bottom arrow back to the left, both with
                // rounded bends and a soft head
                path.moveTo(ox + 5.6f * k, oy + 11.4f * k);
                path.lineTo(ox + 5.6f * k, oy + 8.2f * k);
                path.quadTo(ox + 5.6f * k, oy + 6.4f * k, ox + 7.4f * k, oy + 6.4f * k);
                path.lineTo(ox + 16.0f * k, oy + 6.4f * k);
                path.moveTo(ox + 14.2f * k, oy + 4.3f * k);
                path.lineTo(ox + 16.6f * k, oy + 6.4f * k);
                path.lineTo(ox + 14.2f * k, oy + 8.5f * k);
                path.moveTo(ox + 18.4f * k, oy + 12.6f * k);
                path.lineTo(ox + 18.4f * k, oy + 15.8f * k);
                path.quadTo(ox + 18.4f * k, oy + 17.6f * k, ox + 16.6f * k, oy + 17.6f * k);
                path.lineTo(ox + 8.0f * k, oy + 17.6f * k);
                path.moveTo(ox + 9.8f * k, oy + 15.5f * k);
                path.lineTo(ox + 7.4f * k, oy + 17.6f * k);
                path.lineTo(ox + 9.8f * k, oy + 19.7f * k);
                break;
            default: // shuffle: two crossing arrows that bend rather than meet at a corner
                stroked = true;
                path.moveTo(ox + 4.2f * k, oy + 17.2f * k);
                path.quadTo(ox + 11.4f * k, oy + 17.2f * k, ox + 15.4f * k, oy + 9.6f * k);
                path.quadTo(ox + 16.6f * k, oy + 7.2f * k, ox + 17.8f * k, oy + 6.6f * k);
                path.moveTo(ox + 15.4f * k, oy + 4.4f * k);
                path.lineTo(ox + 18.6f * k, oy + 4.9f * k);
                path.lineTo(ox + 18.0f * k, oy + 8.1f * k);
                path.moveTo(ox + 4.2f * k, oy + 6.8f * k);
                path.quadTo(ox + 11.4f * k, oy + 6.8f * k, ox + 15.4f * k, oy + 14.4f * k);
                path.quadTo(ox + 16.6f * k, oy + 16.8f * k, ox + 17.8f * k, oy + 17.4f * k);
                path.moveTo(ox + 18.0f * k, oy + 15.9f * k);
                path.lineTo(ox + 18.6f * k, oy + 19.1f * k);
                path.lineTo(ox + 15.4f * k, oy + 19.6f * k);
        }
        if (stroked) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        } else {
            p.setStyle(Paint.Style.FILL);
        }
        c.drawPath(path, p);
    }

    /** A solid shape with every corner rounded by r, so nothing ends in a point. */
    private static void roundedPoly(Path path, float ox, float oy, float k, float r, float[] pts) {
        int n = pts.length / 2;
        float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++) { x[i] = ox + pts[i * 2] * k; y[i] = oy + pts[i * 2 + 1] * k; }
        for (int i = 0; i < n; i++) {
            int a = (i + n - 1) % n, b = (i + 1) % n;
            float ux = x[a] - x[i], uy = y[a] - y[i];
            float vx = x[b] - x[i], vy = y[b] - y[i];
            float lu = (float) Math.hypot(ux, uy), lv = (float) Math.hypot(vx, vy);
            if (lu < 0.001f || lv < 0.001f) continue;
            float rr = Math.min(r * k, Math.min(lu, lv) * 0.45f);
            float p1x = x[i] + ux / lu * rr, p1y = y[i] + uy / lu * rr;
            float p2x = x[i] + vx / lv * rr, p2y = y[i] + vy / lv * rr;
            if (i == 0) path.moveTo(p1x, p1y); else path.lineTo(p1x, p1y);
            path.quadTo(x[i], y[i], p2x, p2y);
        }
        path.close();
    }

    /** A bar with fully rounded ends. */
    private static void roundedBar(Path path, float ox, float oy, float k, float l, float t,
                                   float r, float b, float radius) {
        path.addRoundRect(new RectF(ox + l * k, oy + t * k, ox + r * k, oy + b * k),
                radius * k, radius * k, Path.Direction.CW);
    }

    // ---------- small helpers ---------------------------------------------------

    private static int clamp255(int v) { return Math.max(0, Math.min(255, v)); }

    private static int lighten(int color) {
        int r = Math.min(255, android.graphics.Color.red(color) + 62);
        int g = Math.min(255, android.graphics.Color.green(color) + 40);
        int b = Math.min(255, android.graphics.Color.blue(color) + 34);
        return android.graphics.Color.rgb(r, g, b);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | ((alpha & 0xff) << 24);
    }

    private static String ellipsize(String s, Paint p, float maxWidth) {
        if (s == null) return "";
        if (p.measureText(s) <= maxWidth) return s;
        String cut = s;
        while (cut.length() > 1 && p.measureText(cut + "\u2026") > maxWidth) cut = cut.substring(0, cut.length() - 1);
        return cut + "\u2026";
    }
}
