package com.venx.player.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Design tokens from UI_UX_SPEC.md §2. Raw colour, size and radius live in this file only
 * (INV-5): screens and components read them through [Venx].
 */

/**
 * The wash a cover gives a screen.
 *
 * The old app's now-playing screen is a gradient, not a panel: the top of the screen takes a
 * darkened, desaturated version of the cover's colour and it falls away to the theme's own deep
 * background, so the screen belongs to the sleeve without the words having to fight it. The same
 * wash, weaker, is what tints the mini bar and the top of the library - one rule, one function,
 * rather than a special case per surface.
 *
 * Desaturated before it is darkened on purpose: a sleeve's raw colour at the top of a screen is
 * loud enough to compete with the artwork it came from, and the artwork has to stay the loudest
 * thing on the screen.
 */
fun artworkWash(accent: Color, deep: Color, strength: Float = 1f): List<Color> {
    val luminance = accent.luminance()
    val grey = Color(luminance, luminance, luminance, 1f)
    val muted = lerp(accent, grey, 0.45f)
    val top = lerp(deep, muted, (0.70f * strength).coerceIn(0f, 1f))
    val middle = lerp(deep, muted, (0.26f * strength).coerceIn(0f, 1f))
    return listOf(top, middle, deep)
}

@Immutable
data class VenxPalette(
    val isDark: Boolean,
    val bg: Color,
    val bgDeep: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val line: Color,
    val lineStrong: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    /**
     * The second colour of the accent pair, for the places where one accent would have to do two
     * jobs: the pair is what keeps the screen from reading as a single-colour tint. It is a
     * partner, not a second primary - nothing that carries meaning may be mint only.
     */
    val accent2: Color,
    val onAccent: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    val info: Color,
)

/**
 * The palette with its accent taken from a cover.
 *
 * Only the accent moves. The background, the surfaces and the ink stay the theme's own, because a
 * cover's colour is a good thing to point at and a bad thing to read a page on: a sleeve is picked
 * by a person for the music, not for its contrast ratio. [onAccent] is then chosen from the
 * accent's own brightness, so a glyph on a fill taken from a pale cover is still legible.
 */
fun VenxPalette.withAccent(argb: Int): VenxPalette {
    val color = Color(argb)
    val brightness = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return copy(
        accent = color,
        onAccent = if (brightness > 0.6f) Color(0xFF101014) else Color(0xFFFFFFFF),
    )
}

/**
 * Ink: the dark theme, and the one the app ships as. Duotone - a near-black base with the accent
 * as a pair, pink carrying the state (the chosen tab, the chosen chip, the track that is playing,
 * the seek fill) and mint as its partner. Nothing about the layout, the measurements or the motion
 * comes from here; this is colour only.
 */
val InkPalette = VenxPalette(
    isDark = true,
    bg = Color(0xFF101014),
    bgDeep = Color(0xFF0B0B0F),
    surface = Color(0xFF17171E),
    surface2 = Color(0xFF1E1E27),
    surface3 = Color(0xFF262631),
    line = Color(0x17FFFFFF),
    lineStrong = Color(0x30FFFFFF),
    text = Color(0xFFFFFFFF),
    textMuted = Color(0xFFD6D6E0),
    textFaint = Color(0xFF9A9AA6),
    accent = Color(0xFFFF3D81),
    accent2 = Color(0xFF2BE2A8),
    // Dark ink on the pink: 5.64:1. White on it is 3.37:1 and would fail as text.
    onAccent = Color(0xFF101014),
    ok = Color(0xFF6FBF73),
    warn = Color(0xFFE0A33A),
    danger = Color(0xFFD8624B),
    info = Color(0xFF6E9BD1),
)

/** Porcelain: the light theme. */
val PorcelainPalette = VenxPalette(
    isDark = false,
    bg = Color(0xFFF2EEE5),
    bgDeep = Color(0xFFE8E2D4),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF8F5EE),
    surface3 = Color(0xFFEFEAE0),
    line = Color(0x1A14120E),
    lineStrong = Color(0x2E14120E),
    text = Color(0xFF14120E),
    textMuted = Color(0xFF5E574A),
    textFaint = Color(0xFF7A7264),
    accent = Color(0xFF7E6311),
    // The light theme keeps its own accent for now: the pair was chosen on a near-black base,
    // and the same pink does not carry on cream (2.8:1 against #F2EEE5). Repainting the light
    // theme from the same pair is a separate decision, not an oversight.
    accent2 = Color(0xFF0F8F68),
    onAccent = Color(0xFF0E0E12),
    ok = Color(0xFF2F7A36),
    warn = Color(0xFF8A5A0B),
    danger = Color(0xFFD8624B),
    info = Color(0xFF2F6396),
)

/**
 * AMOLED: tokens.json v2.1.0 §color.amoled. Derived from Ink rather than hand-picked - pure
 * black base, each surface lifted to keep Ink's contrast step, accent and the four state colours
 * shared with Ink. Transcribed from the token file, not generated from it.
 */
val AmoledPalette = VenxPalette(
    isDark = true,
    bg = Color(0xFF000000),
    bgDeep = Color(0xFF000000),
    surface = Color(0xFF0C0C10),
    surface2 = Color(0xFF15151A),
    surface3 = Color(0xFF1E1E24),
    line = Color(0x1CFFFFFF),
    lineStrong = Color(0x30FFFFFF),
    text = Color(0xFFFFFFFF),
    textMuted = Color(0xFFD6D6E0),
    textFaint = Color(0xFF9A9AA6),
    accent = Color(0xFFFF3D81),
    accent2 = Color(0xFF2BE2A8),
    onAccent = Color(0xFF101014),
    ok = Color(0xFF6FBF73),
    warn = Color(0xFFE0A33A),
    danger = Color(0xFFD8624B),
    info = Color(0xFF6E9BD1),
)

@Immutable
data class VenxTypography(
    val displayXl: TextStyle,
    val displayL: TextStyle,
    val displayM: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val caption: TextStyle,
    val micro: TextStyle,
)

fun venxTypography(display: FontFamily, body: FontFamily): VenxTypography {
    fun d(size: Float, lineHeight: Float, tracking: Float) = TextStyle(
        fontFamily = display,
        fontSize = size.sp,
        lineHeight = (size * lineHeight).sp,
        letterSpacing = tracking.em,
        fontWeight = FontWeight.Normal,
    )

    fun s(size: Float, lineHeight: Float, tracking: Float, weight: FontWeight) = TextStyle(
        fontFamily = body,
        fontSize = size.sp,
        lineHeight = (size * lineHeight).sp,
        letterSpacing = tracking.em,
        fontWeight = weight,
    )

    return VenxTypography(
        displayXl = d(44f, 1.04f, -0.02f),
        displayL = d(34f, 1.08f, -0.02f),
        displayM = d(26f, 1.15f, -0.01f),
        title = s(18f, 1.3f, 0f, FontWeight.SemiBold),
        body = s(15f, 1.45f, 0f, FontWeight.Normal),
        bodyStrong = s(15f, 1.45f, 0f, FontWeight.SemiBold),
        caption = s(13f, 1.35f, 0f, FontWeight.Normal),
        micro = s(11f, 1.2f, 0.06f, FontWeight.SemiBold),
    )
}

/** Placeholder cover art gradients. Real artwork replaces these when the repository lands. */
object VenxArtwork {
    /**
     * The tints a row without a cover is drawn in.
     *
     * Taken from the accent pair rather than picked by hand, because a placeholder in a colour
     * the app no longer uses is a second palette nobody chose: the old set was muted violet,
     * teal, brown and olive, and beside pink and mint it read as artwork from another app. Each
     * pair is a deep base with the accent mixed in, kept dark enough that a cover, when there is
     * one, is still the loudest thing in the list - the rule the accents themselves keep.
     */
    val gradients: List<Pair<Color, Color>> = listOf(
        Color(0xFF2A1020) to Color(0xFF7A1E45),
        Color(0xFF0F2A22) to Color(0xFF1E6B52),
        Color(0xFF241028) to Color(0xFF5A1E52),
        Color(0xFF10202A) to Color(0xFF1E4E6B),
        Color(0xFF2A1024) to Color(0xFF6B1E4E),
        Color(0xFF12261F) to Color(0xFF2A5E48),
    )
}

object VenxSpace {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x10 = 40.dp
    val x12 = 48.dp
}

/** tokens.json v2.1.0 §size. */
object VenxSize {
    val touchMin = 44.dp
    val controlSm = 32.dp
    val controlMd = 40.dp
    val controlLg = 52.dp
    val play = 64.dp
    val cover = 280.dp
    /** 0.2.281's now-playing cover: min(74vw, 320px), with a 10 corner. */
    val npCoverMax = 320.dp
    val npCoverFraction = 0.74f
    val npCoverCorner = 10.dp
    /** .np-controls .playbtn: 62x62, with 26 between the transport buttons. */
    val playLarge = 62.dp
    /** Shuffle and repeat, the transport's two mode controls. */
    val transportMode = 48.dp
    /** Previous and next. */
    val transportSkip = 56.dp
    /**
     * The transport row's five controls at their own sizes - the width the row keeps in both
     * playback states. It is a number the row owns rather than something read off the artwork,
     * because the artwork shrinks on pause and a row measured against it lost its last control.
     */
    val transportRow = transportMode + transportMode + transportSkip + transportSkip + playLarge
    // 0.2.281's own row: a 52px cover and 7px above and below it, so 66. The list is the
    // screen a person spends their time in, and the reference gives each row a cover big
    // enough to recognise at a glance rather than a line of text with a thumbnail beside it.
    // 76, from the old app's own rows: the list is where a person spends their time, and 66
    // read cramped beside it. The cover stays the size it is - the space went to air.
    val rowHeight = 76.dp
    /** The cover inside a library row, and its corner. 0.2.281: .track-art 52px, radius 6. */
    val rowArt = 52.dp
    val rowArtCorner = 6.dp
}

/** tokens.json v2.1.0 §motion. All of it collapses to [reduced] when reduce-motion is on. */
object VenxMotion {
    const val instant = 90
    const val fast = 160
    const val standard = 220
    const val screen = 320
    const val spring = 420
    const val reduced = 0
}

object VenxRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 18.dp
    val xl = 26.dp
    val art = 10.dp
    val pill = 999.dp
}

val LocalVenxPalette = staticCompositionLocalOf { InkPalette }
val LocalVenxTypography = staticCompositionLocalOf { venxTypography(FontFamily.SansSerif, FontFamily.SansSerif) }

object Venx {
    val colors: VenxPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalVenxPalette.current

    val type: VenxTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalVenxTypography.current

    val minTarget = VenxSize.touchMin
}

/**
 * The theme takes a whole palette, not a dark/light flag, so a third palette can be added
 * without touching a single screen or component: pass its [VenxPalette] here.
 *
 * AMOLED is that third palette and is deliberately absent: its approved token values have not
 * arrived. It is a variant of Ink (same typography, foreground colours and accent, pure black
 * background, no tinted surfaces), so it will be one more `VenxPalette` value plus a case in
 * [venxPaletteFor]. No values are guessed here.
 */
/**
 * The panels Material draws for itself, in this app's colours.
 *
 * A menu, a sheet and a chip are drawn by Material, not by this app's own components, and they
 * take their fill from roles the palette above does not name: `surfaceContainer` and its
 * neighbours. Left alone they fall back to Material's baseline purple, which is why the row menus
 * came out lilac against a warm screen. One place, every panel, rather than a colour argument at
 * every call site - a call site that forgets is a call site that looks like a different app.
 */
private fun ColorScheme.withVenxPanels(palette: VenxPalette): ColorScheme = copy(
    surfaceVariant = palette.surface2,
    onSurfaceVariant = palette.textMuted,
    surfaceContainerLowest = palette.bg,
    surfaceContainerLow = palette.surface,
    surfaceContainer = palette.surface2,
    surfaceContainerHigh = palette.surface2,
    surfaceContainerHighest = palette.surface2,
    outline = palette.textFaint,
    outlineVariant = palette.textFaint,
)

/**
 * The "on" convention, settled 30 December, so the next chip has an answer before anyone asks.
 *
 * A control that has a shape of its own fills when it is on: the heart fills, a shuffle icon
 * would fill. A control with no shape carries a leading dot and a semibold label. Two shapes of
 * answer and one rule behind them: a state is never carried by colour alone, because colour alone
 * is a state half the people looking at it cannot read - in sunlight, on a warm palette, or with
 * an eye that does not separate the two hues.
 */
@Composable
fun VenxTheme(
    palette: VenxPalette,
    displayFont: FontFamily = FontFamily.SansSerif,
    bodyFont: FontFamily = FontFamily.SansSerif,
    content: @Composable () -> Unit,
) {
    val typography = remember(displayFont, bodyFont) { venxTypography(displayFont, bodyFont) }
    CompositionLocalProvider(
        LocalVenxPalette provides palette,
        LocalVenxTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = if (palette.isDark) {
                darkColorScheme(
                    primary = palette.accent,
                    onPrimary = palette.onAccent,
                    background = palette.bg,
                    onBackground = palette.text,
                    surface = palette.surface,
                    onSurface = palette.text,
                    error = palette.danger,
                    onError = palette.onAccent,
                ).withVenxPanels(palette)
            } else {
                lightColorScheme(
                    primary = palette.accent,
                    onPrimary = palette.onAccent,
                    background = palette.bg,
                    onBackground = palette.text,
                    surface = palette.surface,
                    onSurface = palette.text,
                    error = palette.danger,
                    onError = palette.onAccent,
                ).withVenxPanels(palette)
            },
            content = content,
        )
    }
}

/**
 * The palette a theme mode resolves to. Adding AMOLED is one case here, once its values are
 * approved; until then the enum stays as it is and nothing can select a palette that does not
 * exist.
 */
enum class VenxThemeMode { Ink, Porcelain, Amoled }

fun venxPaletteFor(mode: VenxThemeMode): VenxPalette = when (mode) {
    VenxThemeMode.Ink -> InkPalette
    VenxThemeMode.Porcelain -> PorcelainPalette
    VenxThemeMode.Amoled -> AmoledPalette
}

/** Convenience for the two shipped palettes; screens never see this. */
@Composable
fun VenxTheme(
    darkTheme: Boolean,
    displayFont: FontFamily = FontFamily.SansSerif,
    bodyFont: FontFamily = FontFamily.SansSerif,
    content: @Composable () -> Unit,
) = VenxTheme(
    // The neutral accent, not the palette's pink: this is the palette the app draws in when no
    // cover is giving it a colour, and a frame of it has to show what a person actually sees.
    palette = venxPaletteFor(if (darkTheme) VenxThemeMode.Ink else VenxThemeMode.Porcelain)
        .withAccent(NEUTRAL_ACCENT),
    displayFont = displayFont,
    bodyFont = bodyFont,
    content = content,
)

/**
 * The accent the app draws in when there is no cover to take one from: a slate blue.
 *
 * Pink is the duotone's state colour and it belongs to a screen that has a sleeve behind it. A
 * track with no cover was painting every state in the app in that pink, which is the one colour
 * Ahmed opened the night by rejecting.
 */
const val NEUTRAL_ACCENT: Int = 0xFF6E86C8.toInt()
