package com.venx.player.design

/**
 * The three themes v1 ships (D-04). All three resolve to a generated Palette.
 *
 * AMOLED is derived from Ink rather than hand-picked: its base is true black and
 * each surface above it keeps Ink's contrast ratio against that base, so the
 * hierarchy reads the same. The derivation and its measurements live with tokens
 * 2.1.0; this module only carries the values.
 */
enum class VenxTheme(val palette: VenxTokens.Palette) {
    INK(VenxTokens.ink),
    PORCELAIN(VenxTokens.porcelain),
    AMOLED(VenxTokens.amoled),
}
