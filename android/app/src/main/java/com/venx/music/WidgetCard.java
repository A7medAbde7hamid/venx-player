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
        // Five only on the 4x2, where there is room for five and a readable title.
        // Everywhere else three: the title has to read as a word, and shuffle and
        // repeat are still in the app and on the 4x2.
        return (heightDp >= 96 && widthDp >= 220) ? 5 : 3;
    }

    public static Bitmap render(Context context, int widthDp, int heightDp, int[] palette,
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

        // The two short cards are their own composition, not a squeezed 4x2: the cover
        // on the left, and beside it a column with the title on its own line and the
        // three glyphs underneath. Side by side, 3x1 left the title five characters.
        if (isSquare(widthDp, heightDp)) {
            return squareCard(c, out, w, h, density, ink, art, title, playing);
        }
        if (!tallComposition(heightDp)) {
            return shortCard(c, out, w, h, density, ink, art, title, playing);
        }

        float inset = INSET_DP * density;
        float pad = PAD_DP * density;
        float controlH = CONTROL_H_DP * density;
        // The cover is the row's height, never the card's: on a tall card that is the
        // space above the control row, on a short card the whole card is the row. It
        // is a square tile with margin around it, which is the shape he approved -
        // a slab running edge to edge is what made the last one stop looking like it.
        boolean squareCard = isSquare(widthDp, heightDp);
        // 4x2: the row above the controls. 4x1 and 3x1: the card's height. 2x2: a
        // 56dp tile at the top, because a taller one leaves the words nowhere.
        float coverH = tallComposition(heightDp) ? (h - 2 * pad - controlH)
                : (squareCard ? 40 * density : (widthDp < 200 ? 40 * density : 48 * density));
        float coverW = coverH;
        float coverTop = (tallComposition(heightDp) || squareCard) ? pad : inset;
        float coverLeft = (tallComposition(heightDp) || squareCard) ? pad : inset;
        RectF cover = new RectF(coverLeft, coverTop, coverLeft + coverW, coverTop + coverH);
        float cr = COVER_RADIUS_DP * density;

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
        // 4x2 keeps its 15sp; 4x1 14sp; 3x1 13sp; 2x2 12sp on two lines
        float titleSize = (square ? 12f : (tallComposition(heightDp) ? 15f : (widthDp >= 220 ? 14f : 13f))) * density;
        float artistSize = titleSize * 0.78f;
        // a short card has no room for a second line: the artist is the first thing
        // to go, before the cover and long before the words
        boolean showArtist = !square && !shortCard && textWidth > 60 * density;
        float[] widths = controls == 5
                ? new float[]{26, 26, 32, 26, 26}
                : (shortCard ? new float[]{32, 34, 32} : new float[]{28, 30, 28});
        float total = 0;
        for (float x : widths) total += x * density;
        total += (shortCard ? 4f : GAP_DP) * density * (widths.length - 1);
        float gx = shortCard ? (w - total - pad) : (w - total) / 2f;
        if (shortCard) textWidth = Math.max(10, (gx - pad) - textLeft);
        // The words win. Ten characters at this size is the floor he set, and a title
        // that reads "A..." is worse than no cover at all: shrink the cover to its
        // 36dp floor first, and only then take it away.
        float needed = 10f * titleSize * 0.55f;
        boolean keepCover = true;
        if (textWidth < needed) {
            float floor = 36 * density;
            if (coverW > floor) {
                coverW = floor; coverH = floor;
                cover.set(coverLeft, coverTop, coverLeft + coverW, coverTop + coverH);
                textLeft = cover.right + pad;
                textWidth = (shortCard ? (gx - pad) : (w - pad)) - textLeft;
            }
            if (textWidth < needed) {
                keepCover = false;
                if (shortCard) {                      // smaller targets buy the words room
                    widths = new float[]{26, 28, 26};
                    total = 0;
                    for (float x : widths) total += x * density;
                    total += 4f * density * (widths.length - 1);
                    gx = w - total - pad;
                }
                textLeft = pad;
                textWidth = (shortCard ? gx - pad : w - pad) - pad;
            }
        }
        float cy = shortCard ? (h / 2f) : (controlsTop + controlH / 2f);

        if (keepCover) {
            if (art != null) {
                Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
                Bitmap squareArt = squareCrop(art);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setScale(coverW / squareArt.getWidth(), coverH / squareArt.getHeight());
                android.graphics.BitmapShader sh = new android.graphics.BitmapShader(
                        squareArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                sh.setLocalMatrix(m);
                img.setShader(sh);
                c.drawRoundRect(cover, cr, cr, img);
            } else {
                p.setColor(0x33ffffff);
                c.drawRoundRect(cover, cr, cr, p);
            }
        }

        float coverCentre = coverTop + coverH / 2f;

        // ---- the words, with the rule enforced rather than hoped for -------------
        // The block sits against the cover on the tall and short cards; at 2x2 it is
        // beside the cover on two lines. Whatever the size, the block's bottom never
        // crosses the control row - that is the bug that put the title through the
        // glyphs at 2x2, and it is asserted here rather than left to arithmetic that
        // happens to work at one size.
        int lines = square ? 2 : 1;
        float lineHeight = titleSize * 1.2f;
        float blockH = lines * lineHeight + (showArtist ? artistSize * 1.45f : 0);
        float blockTop = square ? coverTop
                : (keepCover ? coverCentre - blockH / 2f
                             : (shortCard ? (h - blockH) / 2f : (h - controlH) / 2f - blockH / 2f));
        // on a short card the controls sit in the middle of the row, not along its bottom,
        // so the words are bounded by the row itself and not by that band
        float limit = shortCard ? (h - pad) : (controlsTop - 2 * density);
        if (blockTop + blockH > limit) {
            if (showArtist) { showArtist = false; blockH = lines * lineHeight; }   // artist first
            if (blockTop + blockH > limit && lines > 1) { lines = 1; blockH = lineHeight; }
            if (blockTop + blockH > limit) blockTop = Math.max(coverTop, limit - blockH);
        }
        if (blockTop + blockH > limit) {          // still nothing fits: the cover goes
            textLeft = pad;
            textWidth = w - 2 * pad;
            blockTop = Math.max(pad, limit - blockH);
        }

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(titleSize);
        text.setColor(ink);
        if (lines > 1) {
            String[] two = wrapTwo(title, text, textWidth);
            c.drawText(two[0], textLeft, blockTop + titleSize, text);
            if (two[1] != null) c.drawText(two[1], textLeft, blockTop + titleSize + lineHeight, text);
        } else {
            c.drawText(ellipsize(title, text, textWidth), textLeft, blockTop + titleSize, text);
        }
        if (showArtist) {
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            text.setTextSize(artistSize);
            text.setColor(inkSoft);
            c.drawText(ellipsize(artist == null ? "" : artist, text, textWidth), textLeft,
                    blockTop + lines * lineHeight + artistSize, text);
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



    /** 2x2: the cover top-left, the title across the full width underneath it on up to
     *  two lines, and the three glyphs along the bottom. Beside the cover the title had
     *  about 56dp and the cover was being dropped to buy characters; underneath it has
     *  the whole card and the cover stays. */
    private static Bitmap squareCard(Canvas c, Bitmap out, float w, float h, float density,
                                     int ink, Bitmap art, String title, boolean playing) {
        float pad = PAD_DP * density;
        float cover = 36 * density;
        float coverLeft = 8 * density, coverTop = 8 * density;
        float titleSize = 12 * density;
        float lineHeight = titleSize * 1.2f;
        float glyphH = 24 * density;
        float rowTop = h - 7 * density - glyphH;
        float titleTop = coverTop + cover + 6 * density;
        int lines = 2;
        boolean keepCover = true;
        if (titleTop + lines * lineHeight > rowTop - 4 * density) lines = 1;
        if (titleTop + lines * lineHeight > rowTop - 4 * density) {
            // the cover goes before the words do
            keepCover = false;
            titleTop = pad;
            lines = Math.max(1, Math.min(2, (int) ((rowTop - 4 * density - titleTop) / lineHeight)));
        }

        if (keepCover) {
            float cr = 12 * density;
            RectF box = new RectF(coverLeft, coverTop, coverLeft + cover, coverTop + cover);
            if (art != null) {
                Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
                Bitmap squareArt = squareCrop(art);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setScale(cover / squareArt.getWidth(), cover / squareArt.getHeight());
                android.graphics.BitmapShader sh = new android.graphics.BitmapShader(
                        squareArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                sh.setLocalMatrix(m);
                img.setShader(sh);
                c.drawRoundRect(box, cr, cr, img);
            } else {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(0x33ffffff);
                c.drawRoundRect(box, cr, cr, p);
            }
        }

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(titleSize);
        text.setColor(ink);
        float textLeft = pad, textWidth = w - 2 * pad;
        String[] two = lines > 1
                ? wrapTwo(title, text, textWidth)
                : new String[]{ellipsize(title == null ? "" : title, text, textWidth), null};
        c.drawText(two[0], textLeft, titleTop + titleSize, text);
        if (lines > 1 && two[1] != null) c.drawText(two[1], textLeft, titleTop + titleSize + lineHeight, text);

        Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyph.setColor(ink);
        glyph.setStyle(Paint.Style.FILL);
        float[] widths = {24 * density, 26 * density, 24 * density};
        float total = widths[0] + widths[1] + widths[2] + 8 * density;
        float x = (w - total) / 2f;
        float cy = rowTop + glyphH / 2f;
        drawPrev(c, glyph, x + widths[0] / 2f, cy, density);
        x += widths[0] + 4 * density;
        drawPlayPause(c, glyph, x + widths[1] / 2f, cy, density, playing);
        x += widths[1] + 4 * density;
        drawNext(c, glyph, x + widths[2] / 2f, cy, density);
        return out;
    }

    /** 4x1 and 3x1: cover on the left, title and glyphs stacked in the column beside it.
     *  The column starts at the cover's right edge and runs to the card's padding, so
     *  the title gets the whole width of the card minus the cover - at 3x1 that is 128dp
     *  rather than the 38dp a side-by-side arrangement could spare. */
    private static Bitmap shortCard(Canvas c, Bitmap out, float w, float h, float density,
                                    int ink, Bitmap art, String title, boolean playing) {
        float pad = PAD_DP * density;
        float cover = 34 * density;
        float coverLeft = 8 * density, coverTop = 8 * density;
        float cr = 12 * density;
        RectF box = new RectF(coverLeft, coverTop, coverLeft + cover, coverTop + cover);
        if (art != null) {
            Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
            Bitmap squareArt = squareCrop(art);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(cover / squareArt.getWidth(), cover / squareArt.getHeight());
            android.graphics.BitmapShader sh = new android.graphics.BitmapShader(
                    squareArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            img.setShader(sh);
            c.drawRoundRect(box, cr, cr, img);
        } else {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0x33ffffff);
            c.drawRoundRect(box, cr, cr, p);
        }

        float textLeft = coverLeft + cover + pad;
        float textWidth = w - pad - textLeft;
        float glyphH = 24 * density;
        float rowTop = h - 7 * density - glyphH;
        float titleTop = 7 * density;
        float titleSize = 14 * density;
        if (titleTop + titleSize * 1.15f > rowTop - 4 * density) titleSize = 12 * density;

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(titleSize);
        text.setColor(ink);
        c.drawText(ellipsize(title == null ? "" : title, text, textWidth), textLeft,
                titleTop + titleSize, text);

        Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyph.setColor(ink);
        glyph.setStyle(Paint.Style.FILL);
        float cy = rowTop + glyphH / 2f;
        float[] widths = {24 * density, 26 * density, 24 * density};
        float x = textLeft;
        drawPrev(c, glyph, x + widths[0] / 2f, cy, density);
        x += widths[0] + 4 * density;
        drawPlayPause(c, glyph, x + widths[1] / 2f, cy, density, playing);
        x += widths[1] + 4 * density;
        drawNext(c, glyph, x + widths[2] / 2f, cy, density);
        return out;
    }

    private static boolean tallComposition(int heightDp) { return heightDp >= 96; }

    /** The 2x2 composition. One rule, shared with the provider so the layout and the
     *  drawing can never pick different shapes for the same instance. */
    public static boolean isSquare(int widthDp, int heightDp) { return widthDp < 150; }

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
