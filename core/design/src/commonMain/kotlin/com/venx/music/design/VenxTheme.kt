package com.venx.music.design

/**
 * Themes resolve to a generated Palette. AMOLED is absent until its values
 * arrive from the design pack (D-09): a theme whose colours are guessed is a
 * theme nobody can audit for contrast.
 */
enum class VenxTheme(val palette: VenxTokens.Palette?) {
    INK(VenxTokens.ink),
    PORCELAIN(VenxTokens.porcelain),
    AMOLED(null),
}
