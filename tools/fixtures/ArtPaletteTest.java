package com.venx.music;

/**
 * Plain-JDK fixture tests for the widget's palette. No Android, no device.
 *
 * These pin the rules the app's colorsFromUrl applies, so the widget cannot drift
 * away from the now-playing screen without a test going red: the same buckets
 * counted by area, the same floors, the same brass fallback, and the ink flip that
 * the widget relies on for contrast.
 */
public final class ArtPaletteTest {
    private static int checks = 0;
    private static int failures = 0;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    /** A flat 36x36 cover of one colour, the way the app's canvas samples it. */
    private static int[] flat(int r, int g, int b) {
        int[] px = new int[36 * 36];
        int argb = 0xff000000 | (r << 16) | (g << 8) | b;
        java.util.Arrays.fill(px, argb);
        return px;
    }

    private static boolean isFallback(int[] p) {
        return p[0] == ArtPalette.FALLBACK[0] && p[1] == ArtPalette.FALLBACK[1]
                && p[2] == ArtPalette.FALLBACK[2] && p[3] == ArtPalette.FALLBACK[3];
    }

    public static void main(String[] args) {
        // a saturated red cover: the palette is that red, taken to the app's band
        int[] red = ArtPalette.palette(flat(204, 45, 30));
        check("saturated cover gives a colour", !isFallback(red));
        check("saturated cover keeps its hue (red is dominant)", red[0] > red[1] && red[0] > red[2]);
        check("second colour is darker than the first", lum(red, 3) < lum(red, 0));

        // a near-white cover: the app refuses a palette that reads as white
        check("near-white cover falls back to brass", isFallback(ArtPalette.palette(flat(242, 239, 230))));
        // a near-black cover: same refusal at the other end
        check("near-black cover falls back to brass", isFallback(ArtPalette.palette(flat(10, 10, 12))));
        // a grey cover has no chroma to give
        check("grey cover falls back to brass", isFallback(ArtPalette.palette(flat(128, 128, 128))));

        // the ink flip: measured from the palette, never picked by eye
        check("dark field takes white ink", ArtPalette.onColor(0xcc2d1e) == 0xffffffff);
        check("brass field takes near-black ink", ArtPalette.onColor(0xce9e60) == 0xff0b0b0f);
        check("mid field above the line takes near-black ink", ArtPalette.onColor(0xd8c860) == 0xff0b0b0f);

        // the clamp keeps a neon cover from a garish accent
        int[] neon = ArtPalette.palette(flat(0, 255, 0));
        check("neon cover stays inside the app's lightness band", !isFallback(neon) && lum(neon, 0) < 0.75);

        // an empty image is not a colour
        check("no usable pixels falls back", isFallback(ArtPalette.palette(new int[36 * 36])));

        System.out.println(checks + " checks, " + failures + " failed");
        if (failures > 0) System.exit(1);
    }

    private static double lum(int[] p, int at) {
        return (0.2126 * p[at] + 0.7152 * p[at + 1] + 0.0722 * p[at + 2]) / 255.0;
    }
}
