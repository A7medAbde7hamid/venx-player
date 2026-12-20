package com.venx.music;

/**
 * The colour a cover is made of, for the home-screen widget.
 *
 * This is a port of the app's own colorsFromUrl (js/ui.js): same 24 hue buckets
 * counted by area, same chroma and lightness floors, same saturation lift and
 * lightness clamp, same fallback for a cover that reads as black or white. It is
 * duplicated rather than shared because the widget has to work with the app's
 * process dead, when there is no WebView to ask. It was checked against the app
 * on the same cover and returned the identical six numbers (204,45,30 /
 * 117,65,24); docs/audit/REMEDIATION_LOG.md records the check.
 *
 * Pure Java on purpose: no Android types, so it can be compiled and checked on
 * its own.
 */
public final class ArtPalette {

    /** The app's own fallback (js/ui.js FALLBACK): brass, for a cover with no usable colour. */
    public static final int[] FALLBACK = {206, 158, 96, 138, 106, 66};

    private ArtPalette() {}

    /**
     * @param argb   pixels, row-major, 36x36 like the app's canvas
     * @return {primaryR, primaryG, primaryB, secondR, secondG, secondB}, or FALLBACK
     */
    public static int[] palette(int[] argb) {
        double[] buckets = new double[24 * 4]; // n, r, g, b sums
        double[] sSum = new double[24];
        int total = 0;
        for (int p : argb) {
            int a = (p >>> 24) & 0xff;
            if (a < 200) continue;
            int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            double[] hsl = rgbToHsl(r, g, b);
            double h = hsl[0], s = hsl[1], l = hsl[2];
            if (l < 0.10 || l > 0.94) continue;
            if (s < 0.10) continue;
            int idx = ((int) Math.floor(h * 24)) % 24;
            if (idx < 0) idx += 24;
            buckets[idx * 4] += 1;
            buckets[idx * 4 + 1] += r;
            buckets[idx * 4 + 2] += g;
            buckets[idx * 4 + 3] += b;
            sSum[idx] += s;
            total += 1;
        }
        if (total == 0) return FALLBACK.clone();

        int best = -1;
        double bestN = 0;
        for (int i = 0; i < 24; i++) {
            double n = buckets[i * 4];
            if (n > total * 0.04 && n > bestN) { bestN = n; best = i; }
        }
        if (best < 0) return FALLBACK.clone();

        double r = buckets[best * 4 + 1] / bestN;
        double g = buckets[best * 4 + 2] / bestN;
        double b = buckets[best * 4 + 3] / bestN;
        double[] hsl = rgbToHsl((int) Math.round(r), (int) Math.round(g), (int) Math.round(b));
        double h = hsl[0], s = hsl[1], l = hsl[2];
        // the same floor and ceiling: a near-black or near-white cover still gives
        // a colour you can see, and a neon cover does not give a garish one
        s = clamp(s * 1.15 + 0.12, 0.36, 0.74);
        l = clamp(l, 0.46, 0.62);
        int[] primary = hslToRgb(h, s, l);
        double lum = (0.2126 * primary[0] + 0.7152 * primary[1] + 0.0722 * primary[2]) / 255;
        if (lum > 0.70 || lum < 0.20) return FALLBACK.clone();
        int[] second = hslToRgb(h + 0.06, clamp(s * 0.9, 0.22, 0.66), clamp(l * 0.6, 0.22, 0.42));
        return new int[]{primary[0], primary[1], primary[2], second[0], second[1], second[2]};
    }

    /** White or near-black, whichever the field can carry. */
    public static int onColor(int rgb) {
        int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
        double lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
        return lum > 0.55 ? 0xff0b0b0f : 0xffffffff;
    }

    static double clamp(double v, double a, double b) { return Math.min(b, Math.max(a, v)); }

    static double[] rgbToHsl(int r, int g, int b) {
        double rd = r / 255.0, gd = g / 255.0, bd = b / 255.0;
        double max = Math.max(rd, Math.max(gd, bd)), min = Math.min(rd, Math.min(gd, bd));
        double l = (max + min) / 2, h = 0, s = 0;
        if (max != min) {
            double d = max - min;
            s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
            if (max == rd) h = ((gd - bd) / d + (gd < bd ? 6 : 0)) / 6;
            else if (max == gd) h = ((bd - rd) / d + 2) / 6;
            else h = ((rd - gd) / d + 4) / 6;
        }
        return new double[]{h, s, l};
    }

    static int[] hslToRgb(double h, double s, double l) {
        h = ((h % 1) + 1) % 1;
        if (s == 0) { int v = (int) Math.round(l * 255); return new int[]{v, v, v}; }
        double q = l < 0.5 ? l * (1 + s) : l + s - l * s;
        double p = 2 * l - q;
        return new int[]{channel(p, q, h + 1.0 / 3), channel(p, q, h), channel(p, q, h - 1.0 / 3)};
    }

    private static int channel(double p, double q, double t) {
        if (t < 0) t += 1;
        if (t > 1) t -= 1;
        double v;
        if (t < 1.0 / 6) v = p + (q - p) * 6 * t;
        else if (t < 1.0 / 2) v = q;
        else if (t < 2.0 / 3) v = p + (q - p) * (2.0 / 3 - t) * 6;
        else v = p;
        return (int) Math.round(v * 255);
    }
}
