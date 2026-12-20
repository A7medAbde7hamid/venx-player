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
        // the cover: the card's full height, capped so the words keep their room
        float coverH = h - 2 * inset;
        // the layout puts its invisible buttons over the area right of the cover, so
        // the cover's width is a number the two share rather than one computed twice
        float coverW = coverWdp * density;
        RectF cover = new RectF(inset, inset, inset + coverW, inset + coverH);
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

        // the words, in the space the cover leaves
        float textLeft = cover.right + pad;
        float textRight = w - pad;
        float textWidth = Math.max(10, textRight - textLeft);
        float titleSize = Math.max(11f * density, Math.min(15f * density, coverH * 0.16f));
        float artistSize = titleSize * 0.8f;

        int controls = controlCount(widthDp, heightDp);
        float controlH = CONTROL_H_DP * density;
        float controlsTop = h - inset - controlH;

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(titleSize);
        text.setColor(ink);
        float baseline = (controlsTop - inset) / 2f + titleSize * 0.35f;
        if (controlsTop - inset < titleSize * 2.2f) baseline = (controlsTop + inset) / 2f;
        c.drawText(ellipsize(title, text, textWidth), textLeft, baseline, text);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        text.setTextSize(artistSize);
        text.setColor(inkSoft);
        c.drawText(ellipsize(artist == null ? "" : artist, text, textWidth), textLeft, baseline + artistSize * 1.35f, text);

        // The controls divide the area right of the cover into equal slices, and each
        // glyph is drawn centred in its slice. The invisible buttons in the layout are
        // laid out with the same equal weights over the same area, so a tap lands on
        // the glyph it looks like it lands on - no guessing at offsets.
        float areaLeft = cover.right;
        float slice = (w - areaLeft) / controls;
        float cy = controlsTop + controlH / 2f;
        Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyph.setColor(ink);
        glyph.setStyle(Paint.Style.FILL);
        for (int i = 0; i < controls; i++) {
            float cx = areaLeft + slice * (i + 0.5f);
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
        }
        return out;
    }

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
