package com.venx.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The whole home-screen card, drawn as one bitmap.
 *
 * RemoteViews could not hold this design: every attempt lost the cover size, the
 * gradient, the spacing and a control or two, because a launcher widget can only
 * compose stock views with fixed dp. So the card is drawn here, at the exact pixel
 * size the launcher reports, and the widget shows one ImageView with this bitmap;
 * invisible buttons sit over the controls for the taps.
 *
 * The finish is the one he sent: the cover is a record in a well, the progress bar
 * carries the playhead, the play button is larger and ringed in the accent colour,
 * and the card is a capsule with a hairline and a warm glow along the top.
 */
public final class WidgetCard {

    private static final float PAD_DP = 8f;
    private static final float GAP_DP = 6f;
    private static final float SHORT_COVER_DP = 34f;
    private static final float SHORT_CONTROLS_DP = 90f;
    /** A title column narrower than this is a few letters and an ellipsis. */
    private static final float MIN_TITLE_DP = 108f;

    private WidgetCard() {}

    /** The number of controls the card shows at this size. */
    public static int controlCount(int widthDp, int heightDp) {
        return (heightDp >= 96 && widthDp >= 220) ? 5 : 3;
    }

    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art,
                                float progress, long posMs, long durMs) {
        return render(context, widthDp, heightDp, palette, title, artist, playing, art,
                progress, posMs, durMs, null);
    }

    /** The same card, with the line to show when nothing is playing. A widget added
     *  before he plays anything used to be the app name alone in a corner. */
    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
                                String title, String artist, boolean playing, Bitmap art,
                                float progress, long posMs, long durMs, String idle) {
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

        int primary = palette == null ? 0xff1a1113 : android.graphics.Color.rgb(palette[0], palette[1], palette[2]);
        int second = palette == null ? 0xff0b0b0f : android.graphics.Color.rgb(palette[3], palette[4], palette[5]);
        int ink = palette == null ? 0xffffffff : ArtPalette.onColor(primary & 0xffffff);
        int inkSoft = (ink == 0xffffffff) ? 0xccffffff : 0x99101014;
        int accent = accentOf(primary);

        drawCard(c, w, h, density, primary, second, accent);

        java.util.List<RectF> boxes = new java.util.ArrayList<>();
        Bitmap card;
        if (isSquare(widthDp, heightDp)) {
            card = squareCard(c, out, w, h, density, ink, inkSoft, accent, art, title, artist, playing, progress, idle, boxes);
        } else if (!tallComposition(heightDp)) {
            card = shortCard(c, out, w, h, density, ink, inkSoft, accent, art, title, artist, playing, progress, idle, boxes);
        } else {
            card = tallCard(c, out, w, h, density, ink, inkSoft, accent, art, title, artist, playing, progress, posMs, durMs, idle, boxes);
        }
        // The rule that stops the overlaps coming back: every element lies inside the
        // card, and no two elements intersect. A failure is written to the widget
        // diagnostics rather than thrown - a widget that throws stops updating, which
        // is a worse failure than a tight margin.
        String bad = checkBoxes(w, h, boxes);
        if (bad != null) WidgetDiag.record(context, "layout", widthDp + "x" + heightDp + "dp " + bad);
        return card;
    }

    /** Returns null when every box is inside the card and no two intersect. */
    static String checkBoxes(float w, float h, java.util.List<RectF> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            RectF b = boxes.get(i);
            if (b.left < -0.5f || b.top < -0.5f || b.right > w + 0.5f || b.bottom > h + 0.5f) {
                return "box " + i + " outside the card: " + b;
            }
            for (int j = i + 1; j < boxes.size(); j++) {
                RectF o = boxes.get(j);
                if (RectF.intersects(b, o)) return "boxes " + i + " and " + j + " intersect: " + b + " / " + o;
            }
        }
        return null;
    }

    // ---------- the card itself -------------------------------------------------

    private static void drawCard(Canvas c, float w, float h, float d, int primary, int second, int accent) {
        float radius = Math.min(h / 2f, 28 * d);
        RectF box = new RectF(0, 0, w, h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.6f, h, primary, second, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        // the warm glow along the top edge, clipped to the card
        p.setShader(new LinearGradient(0, 0, 0, h * 0.42f,
                withAlpha(lighten(primary), 96), withAlpha(primary, 0), Shader.TileMode.CLAMP));
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(null);
        // a hairline inside the edge, so the card has a rim rather than a cut-out
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d));
        p.setColor(0x1fffffff);
        c.drawRoundRect(new RectF(d * 0.5f, d * 0.5f, w - d * 0.5f, h - d * 0.5f), radius, radius, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** The cover is a record: a dark disc, fine grooves, a warm centre and a label
     *  with the artist's name. It survives a missing cover and a non-square one. */
    private static void drawDisc(Canvas c, RectF well, float d, int primary, Bitmap art, String artist) {
        float r = Math.min(12 * d, well.width() / 2f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xff120a08);
        c.drawRoundRect(well, r, r, p);

        float cx = well.centerX(), cy = well.centerY();
        float rad = Math.min(well.width(), well.height()) / 2f - 2 * d;
        p.setShader(new RadialGradient(cx, cy * 0.96f, rad,
                new int[]{withAlpha(primary, 210), 0xff2a120c, 0xff120a08},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        p.setShader(null);

        // the grooves: thin rings, brighter near the outside
        Paint groove = new Paint(Paint.ANTI_ALIAS_FLAG);
        groove.setStyle(Paint.Style.STROKE);
        groove.setStrokeWidth(Math.max(0.6f, 0.7f * d));
        for (int i = 1; i <= 9; i++) {
            float rr = rad * (0.42f + i * 0.062f);
            groove.setColor(i % 2 == 0 ? 0x14ffffff : 0x0affffff);
            c.drawCircle(cx, cy, rr, groove);
        }

        // the centre: the artwork if there is one, a warm glow if there is not
        float centre = rad * 0.34f;
        if (art != null) {
            Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
            Bitmap square = squareCrop(art);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(centre * 2f / square.getWidth(), centre * 2f / square.getHeight());
            android.graphics.BitmapShader sh = new android.graphics.BitmapShader(
                    square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            img.setShader(sh);
            c.drawCircle(cx, cy, centre, img);
        } else {
            p.setShader(new RadialGradient(cx, cy, centre,
                    new int[]{0xffffe0bc, withAlpha(lighten(primary), 220), withAlpha(primary, 0)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, centre * 1.25f, p);
            p.setShader(null);
        }
        // the spindle hole, and a warm ring around the centre
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Math.max(1f, 1.1f * d));
        ring.setColor(withAlpha(lighten(primary), 150));
        c.drawCircle(cx, cy, centre + 1.5f * d, ring);
        p.setColor(0xff0b0706);
        c.drawCircle(cx, cy, Math.max(1.2f, centre * 0.09f), p);

        // the label: the artist's name, small, at the bottom of the disc
        String name = artist == null ? "" : artist.trim();
        if (!name.isEmpty() && well.width() >= 30 * d) {
            Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
            label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            label.setTextSize(Math.max(5f * d, well.width() * 0.085f));
            label.setLetterSpacing(0.06f);
            label.setColor(0xddffffff);
            String up = name.toUpperCase();
            float maxW = rad * 1.25f;
            while (up.length() > 1 && label.measureText(up) > maxW) up = up.substring(0, up.length() - 1);
            float ly = cy + rad * 0.72f;
            c.drawText(up, cx - label.measureText(up) / 2f, ly, label);
        }

        // the rim of the well
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, d));
        rim.setColor(0x24ffffff);
        c.drawRoundRect(well, r, r, rim);
    }

    private static void drawBar(Canvas c, float x, float y, float w, float frac, int accent, int ink) {
        float h = Math.max(2.5f, 3.2f * (w / 150f));
        float r = h / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x47ffffff);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), r, r, p);
        float fill = Math.max(0f, Math.min(1f, frac));
        if (fill > 0.001f) {
            p.setShader(new LinearGradient(x, y, x + w * fill, y,
                    accent, lighten(accent), Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(x, y, x + Math.max(h, w * fill), y + h), r, r, p);
            p.setShader(null);
        }
        float knob = h * 2.1f;
        float kx = x + w * fill;
        p.setColor(0xfff6e7d6);
        p.setShadowLayer(3f, 0, 0, withAlpha(accent, 180));
        c.drawCircle(kx, y + h / 2f, knob / 2f, p);
        p.clearShadowLayer();
    }

    private static void drawPill(Canvas c, float x, float cy, float d, int accent, int ink) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(6.5f * d);
        text.setLetterSpacing(0.1f);
        text.setColor(0xeeffffff);
        String label = "NOW PLAYING";
        float tw = text.measureText(label);
        float dot = 3.2f * d;
        float padX = 5 * d, gap = 3 * d;
        float w = padX * 2 + dot + gap + tw;
        float h = 12 * d;
        RectF box = new RectF(x, cy - h / 2f, x + w, cy + h / 2f);
        p.setColor(withAlpha(accent, 60));
        c.drawRoundRect(box, h / 2f, h / 2f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, 0.8f * d));
        p.setColor(withAlpha(lighten(accent), 170));
        c.drawRoundRect(box, h / 2f, h / 2f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(lighten(accent));
        c.drawCircle(x + padX + dot / 2f, cy, dot / 2f, p);
        c.drawText(label, x + padX + dot + gap, cy + text.getTextSize() * 0.36f, text);
    }

    /** The play button is the focal point: larger than the others, inside an accent
     *  ring with a soft glow. The others stay plain. */
    private static void drawPlayRing(Canvas c, float cx, float cy, float r, float d,
                                     int accent, int ink, boolean playing) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.2f, 1.4f * d));
        p.setColor(accent);
        p.setShadowLayer(4f * d, 0, 0, withAlpha(accent, 150));
        c.drawCircle(cx, cy, r, p);
        p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
        p.setColor(withAlpha(0x000000, 0));
        c.drawCircle(cx, cy, r - 1.2f * d, p);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setColor(ink);
        g.setStyle(Paint.Style.FILL);
        // The glyph is sized from the ring's inner circle, not from the card: at 56%
        // of the inner diameter it is the focal point and still sits inside the ring.
        // It used to be 1.15x the ring radius, which spilled over the ring edge at
        // every size - the triangle reached the card's top and bottom at 4x2.
        float inner = Math.max(1f, r - 1.4f * d);
        drawPlayPause(c, g, cx, cy, inner * 0.58f, playing);
    }

    // ---------- the four compositions -------------------------------------------

    private static Bitmap tallCard(Canvas c, Bitmap out, float w, float h, float d,
                                   int ink, int inkSoft, int accent, Bitmap art,
                                   String title, String artist, boolean playing, float progress,
                                   long posMs, long durMs, String idle, java.util.List<RectF> boxes) {
        float pad = PAD_DP * d;
        float cover = h - 2 * pad - 30 * d;
        RectF well = new RectF(pad, pad, pad + cover, pad + cover);
        drawDisc(c, well, d, accent, art, artist);
        boxes.add(new RectF(well));

        float colX = well.right + pad;
        float colW = w - colX - pad;
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(15 * d);
        text.setColor(ink);
        // The widest card gets two lines rather than an ellipsis: "Salam Kada..." on a
        // 4x2 is the one place there is room and no excuse.
        float lineH = 18 * d;
        // Two lines only where the card is tall enough for them: at 110dp the second
        // line pushed the clock into the ringed play button.
        int titleLines = (h >= 120 * d && text.measureText(title == null ? "" : title) > colW) ? 2 : 1;
        float ty = pad + 15 * d;
        if (titleLines == 1) {
            c.drawText(ellipsize(title, text, colW), colX, ty, text);
        } else {
            String[] two = wrapTwo(title, text, colW);
            c.drawText(two[0], colX, ty, text);
            if (two[1] != null) c.drawText(two[1], colX, ty + lineH, text);
        }

        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        text.setTextSize(11.7f * d);
        text.setColor(inkSoft);
        ty = ty + (titleLines - 1) * lineH;
        // Nothing playing: say what to do instead of leaving the line empty
        String art1 = (artist == null || artist.trim().isEmpty()) ? (idle == null ? "" : idle) : artist;
        float artW = colW;
        float pillW = 0;
        // the pill sits beside the artist line when there is room for both
        Paint pillText = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pillText.setTextSize(6.5f * d);
        pillText.setLetterSpacing(0.1f);
        pillW = pillText.measureText("NOW PLAYING") + 5 * d * 2 + 3.2f * d + 3 * d;
        // the pill claims something is playing, so it only appears when something is
        boolean withPill = playing && colW > 110 * d;
        if (withPill) artW = colW - pillW - 6 * d;
        c.drawText(ellipsize(art1, text, artW), colX, ty + 15 * d, text);
        if (withPill) drawPill(c, colX + Math.min(artW + 6 * d, colW - pillW), ty + 11.5f * d, d, accent, ink);

        float barY = ty + 25 * d;
        drawBar(c, colX, barY, colW, progress, accent, ink);
        boxes.add(new RectF(colX, pad, colX + colW, barY - 2 * d));      // the words block
        // the box covers what is actually drawn: the bar, and the clock under it when
        // there is one - a box that stops short of the times is a check that lies
        float barBottom = (posMs >= 0 && durMs > 0) ? barY + 19 * d : barY + 10 * d;
        boxes.add(new RectF(colX, barY, colX + colW, barBottom));
        if (posMs >= 0 && durMs > 0) {
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTextSize(8 * d);
            t.setColor(inkSoft);
            c.drawText(clock(posMs), colX, barY + 12 * d, t);
            String total = clock(durMs);
            c.drawText(total, colX + colW - t.measureText(total), barY + 12 * d, t);
        }

        float cy = h - 4 * d - 15 * d;
        boxes.add(new RectF(0, cy - 15 * d, w, cy + 15 * d));            // the control row
        float[] widths = {26 * d, 26 * d, 34 * d, 26 * d, 26 * d};
        float total = widths[0] + widths[1] + widths[2] + widths[3] + widths[4] + 4 * GAP_DP * d;
        float x = (w - total) / 2f;
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setColor(ink);
        g.setStyle(Paint.Style.FILL);
        drawShuffle(c, g, x + widths[0] / 2f, cy, d);
        x += widths[0] + GAP_DP * d;
        drawPrev(c, g, x + widths[1] / 2f, cy, d);
        x += widths[1] + GAP_DP * d;
        drawPlayRing(c, x + widths[2] / 2f, cy, 15 * d, d, accent, ink, playing);
        x += widths[2] + GAP_DP * d;
        drawNext(c, g, x + widths[3] / 2f, cy, d);
        x += widths[3] + GAP_DP * d;
        drawRepeat(c, g, x + widths[4] / 2f, cy, d);
        return out;
    }

    private static Bitmap shortCard(Canvas c, Bitmap out, float w, float h, float d,
                                    int ink, int inkSoft, int accent, Bitmap art,
                                    String title, String artist, boolean playing, float progress,
                                    String idle, java.util.List<RectF> boxes) {
        float pad = PAD_DP * d;
        boolean wide = shortIsWide(Math.round(w / d));   // 4x1 keeps a column with a bar; 3x1 stacks
        float cover = SHORT_COVER_DP * d;
        float coverTop = (h - cover) / 2f;
        RectF well = new RectF(pad, coverTop, pad + cover, coverTop + cover);
        drawDisc(c, well, d, accent, art, artist);
        boxes.add(new RectF(well));

        float colX = well.right + pad;
        float controlsW = wide ? SHORT_CONTROLS_DP * d : 0;
        float colW = w - colX - pad - (wide ? controlsW : 0);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(14 * d);
        text.setColor(ink);
        // The words sit higher than they did: the second line landed on the glyph row
        float titleY = wide ? 10 * d + 13 * d : 3 * d + 12 * d;
        c.drawText(ellipsize(title, text, colW), colX, titleY, text);
        // The artist line goes first at this height: 34dp of cover, a title and a bar
        // is all a 60dp card holds, and the words must not crowd the bar.
        boxes.add(new RectF(colX, titleY - 12 * d, colX + colW, titleY + 2 * d));

        // the second line: the artist, or what to do when nothing is playing
        Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        sub.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        sub.setTextSize(10.5f * d);
        sub.setColor(inkSoft);
        String second = (artist == null || artist.trim().isEmpty()) ? (idle == null ? "" : idle) : artist;
        if (!second.isEmpty()) {
            c.drawText(ellipsize(second, sub, colW), colX, titleY + 13 * d, sub);
            boxes.add(new RectF(colX, titleY + 4 * d, colX + colW, titleY + 15 * d));
        }

        if (wide) {
            // The bar sits above the bottom edge where the capsule has already started
            // to curve; at 4x1 a 2px 18%-white line inside the curve read as no bar at
            // all on his phone, so the track is heavier and the row sits 4dp higher.
            drawBar(c, colX, h - 15 * d, colW, progress, accent, ink);
            boxes.add(new RectF(colX, h - 17 * d, colX + colW, h - 9 * d));
            float[] widths = {26 * d, 26 * d, 26 * d};
            float total = widths[0] + widths[1] + widths[2] + 2 * GAP_DP * d;
            float x = w - pad - total;
            float cy = h / 2f;
            boxes.add(new RectF(w - pad - total, cy - 14 * d, w - pad, cy + 14 * d));
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setColor(ink);
            g.setStyle(Paint.Style.FILL);
            drawPrev(c, g, x + widths[0] / 2f, cy, d);
            x += widths[0] + GAP_DP * d;
            drawPlayRing(c, x + widths[1] / 2f, cy, 13 * d, d, accent, ink, playing);
            x += widths[1] + GAP_DP * d;
            drawNext(c, g, x + widths[2] / 2f, cy, d);
        } else {
            // 3x1: the glyphs go under the words in the column, never beside them
            float[] widths = {24 * d, 26 * d, 24 * d};
            float x = colX + 2 * d;
            float cy = h - 6 * d - 13 * d;
            boxes.add(new RectF(colX, cy - 13 * d, colX + 80 * d, cy + 13 * d));
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setColor(ink);
            g.setStyle(Paint.Style.FILL);
            drawPrev(c, g, x + widths[0] / 2f, cy, d);
            x += widths[0] + 6 * d;
            drawPlayRing(c, x + widths[1] / 2f, cy, 12 * d, d, accent, ink, playing);
            x += widths[1] + 6 * d;
            drawNext(c, g, x + widths[2] / 2f, cy, d);
        }
        return out;
    }

    private static Bitmap squareCard(Canvas c, Bitmap out, float w, float h, float d,
                                     int ink, int inkSoft, int accent, Bitmap art,
                                     String title, String artist, boolean playing, float progress,
                                     String idle, java.util.List<RectF> boxes) {
        float pad = PAD_DP * d;
        float cover = 36 * d;
        RectF well = new RectF(pad, pad, pad + cover, pad + cover);
        drawDisc(c, well, d, accent, art, artist);
        boxes.add(new RectF(well));

        float colW = w - 2 * pad;
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(12 * d);
        text.setColor(ink);
        float titleY = well.bottom + 4 * d + 11 * d;
        c.drawText(ellipsize(title, text, colW), pad, titleY, text);
        boxes.add(new RectF(pad, titleY - 11 * d, pad + colW, titleY + 2 * d));
        Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        sub.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        sub.setTextSize(9.5f * d);
        sub.setColor(inkSoft);
        String second = (artist == null || artist.trim().isEmpty()) ? (idle == null ? "" : idle) : artist;
        if (!second.isEmpty()) {
            c.drawText(ellipsize(second, sub, colW), pad, titleY + 11 * d, sub);
            boxes.add(new RectF(pad, titleY + 3 * d, pad + colW, titleY + 12 * d));
        }
        drawBar(c, pad, titleY + 14 * d, colW, progress, accent, ink);
        boxes.add(new RectF(pad, titleY + 12 * d, pad + colW, titleY + 18 * d));

        float[] widths = {24 * d, 26 * d, 24 * d};
        float total = widths[0] + widths[1] + widths[2] + 2 * 6 * d;
        float x = (w - total) / 2f;
        float cy = h - 6 * d - 13 * d;
        boxes.add(new RectF(0, cy - 13 * d, w, cy + 13 * d));
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setColor(ink);
        g.setStyle(Paint.Style.FILL);
        drawPrev(c, g, x + widths[0] / 2f, cy, d);
        x += widths[0] + 6 * d;
        drawPlayRing(c, x + widths[1] / 2f, cy, 12 * d, d, accent, ink, playing);
        x += widths[1] + 6 * d;
        drawNext(c, g, x + widths[2] / 2f, cy, d);
        return out;
    }

    // ---------- small helpers ---------------------------------------------------

    private static boolean tallComposition(int heightDp) { return heightDp >= 96; }

    public static boolean isSquare(int widthDp, int heightDp) { return widthDp < 150; }

    /** Whether a short card has room for a text column beside its controls.
     *
     *  This used to be a flat 220dp, which put a real 3x1 (210-240dp on most
     *  launchers) on the wide side: 90dp of the card went to the controls and the
     *  title was left with 66dp, so a normal title ellipsized to a few letters. The
     *  test is now the thing that actually matters - whether a title fits beside
     *  the controls - and the provider asks this same question, so the tap targets
     *  and the drawing cannot disagree about the shape. */
    public static boolean shortIsWide(int widthDp) {
        float textColumn = widthDp - (2 * PAD_DP + SHORT_COVER_DP) - PAD_DP - SHORT_CONTROLS_DP;
        return textColumn >= MIN_TITLE_DP;
    }

    private static String clock(long ms) {
        long total = Math.max(0, ms) / 1000;
        long m = total / 60, sec = total % 60;
        return m + ":" + (sec < 10 ? "0" : "") + sec;
    }

    private static int accentOf(int primary) { return lighten(primary); }

    private static int lighten(int color) {
        int r = Math.min(255, android.graphics.Color.red(color) + 55);
        int g = Math.min(255, android.graphics.Color.green(color) + 20);
        int b = Math.max(0, android.graphics.Color.blue(color) - 10);
        return android.graphics.Color.rgb(r, g, b);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | ((alpha & 0xff) << 24);
    }

    private static Bitmap squareCrop(Bitmap src) {
        int size = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - size) / 2;
        int y = (src.getHeight() - size) / 2;
        return Bitmap.createBitmap(src, x, y, size, size);
    }

    /** Two lines, breaking on a space where it can; the second is null if it all fits. */
    private static String[] wrapTwo(String s, Paint p, float maxWidth) {
        String text = s == null ? "" : s;
        if (p.measureText(text) <= maxWidth) return new String[]{text, null};
        String[] words = text.split(" ");
        String first = "", second = "";
        for (String w : words) {
            if (first.isEmpty()) { first = w; continue; }
            if (second.isEmpty() && p.measureText(first + " " + w) <= maxWidth) first += " " + w;
            else second = second.isEmpty() ? w : second + " " + w;
        }
        return new String[]{ellipsize(first, p, maxWidth), ellipsize(second, p, maxWidth)};
    }

    private static String ellipsize(String s, Paint p, float maxWidth) {
        if (s == null) return "";
        if (p.measureText(s) <= maxWidth) return s;
        String cut = s;
        while (cut.length() > 1 && p.measureText(cut + "\u2026") > maxWidth) cut = cut.substring(0, cut.length() - 1);
        return cut + "\u2026";
    }

    /** The play triangle and the pause bars, both given as a half-height so the caller
     *  can fit them to whatever they sit inside. */
    private static void drawPlayPause(Canvas c, Paint p, float cx, float cy, float hh, boolean playing) {
        if (playing) {
            float bw = hh * 0.44f, gap = hh * 0.26f;
            c.drawRoundRect(new RectF(cx - gap / 2f - bw, cy - hh, cx - gap / 2f, cy + hh), 1.4f, 1.4f, p);
            c.drawRoundRect(new RectF(cx + gap / 2f, cy - hh, cx + gap / 2f + bw, cy + hh), 1.4f, 1.4f, p);
        } else {
            float halfW = hh * 0.78f;
            float ox = -hh * 0.07f;          // a triangle's mass sits right of its box
            Path t = new Path();
            t.moveTo(cx + ox - halfW, cy - hh);
            t.lineTo(cx + ox + halfW, cy);
            t.lineTo(cx + ox - halfW, cy + hh);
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

    /** Two arrows chasing each other round a loop. The shape before this was a
     *  rounded rectangle with a stub on one corner, which at 26dp reads as a hollow
     *  square - he saw exactly that next to a shuffle glyph that draws correctly. */
    private static void drawRepeat(Canvas c, Paint p, float cx, float cy, float d) {
        float size = 15f * d;
        float k = size / 24f;
        float x0 = cx - size / 2f, y0 = cy - size / 2f;
        Path t = new Path();
        // the top arrow, pointing right
        t.moveTo(x0 + 7 * k, y0 + 7 * k);
        t.lineTo(x0 + 17 * k, y0 + 7 * k);
        t.lineTo(x0 + 17 * k, y0 + 10 * k);
        t.lineTo(x0 + 21 * k, y0 + 6 * k);
        t.lineTo(x0 + 17 * k, y0 + 2 * k);
        t.lineTo(x0 + 17 * k, y0 + 5 * k);
        t.lineTo(x0 + 5 * k, y0 + 5 * k);
        t.lineTo(x0 + 5 * k, y0 + 11 * k);
        t.lineTo(x0 + 7 * k, y0 + 11 * k);
        t.close();
        // the bottom arrow, pointing left
        t.moveTo(x0 + 17 * k, y0 + 17 * k);
        t.lineTo(x0 + 7 * k, y0 + 17 * k);
        t.lineTo(x0 + 7 * k, y0 + 14 * k);
        t.lineTo(x0 + 3 * k, y0 + 18 * k);
        t.lineTo(x0 + 7 * k, y0 + 22 * k);
        t.lineTo(x0 + 7 * k, y0 + 19 * k);
        t.lineTo(x0 + 19 * k, y0 + 19 * k);
        t.lineTo(x0 + 19 * k, y0 + 13 * k);
        t.lineTo(x0 + 17 * k, y0 + 13 * k);
        t.close();
        Paint f = new Paint(p);
        f.setStyle(Paint.Style.FILL);
        c.drawPath(t, f);
    }
}
