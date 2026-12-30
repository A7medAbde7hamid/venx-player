package com.venx.player.model

/**
 * What the person chose about how the app looks and speaks.
 *
 * Two decisions, both read by the rest of the app: the palette every screen draws from, and the
 * language every word is in. They live here rather than in the UI because the app has to know them
 * before a screen exists - the theme is chosen once, above the first composition, and a language
 * change re-creates every screen.
 */
data class AppSettings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val language: LanguageChoice = LanguageChoice.SYSTEM,
    /**
     * Motion off means the screens jump rather than glide. It is one flag the screens read, and
     * today it governs exactly one animation - the lyrics list following the sung line - because
     * that is the only motion the app has.
     */
    val reduceMotion: Boolean = false,
    /**
     * The order the library list is in. Remembered because a sort that resets on every launch is
     * a sort a person re-picks every day - and the library is the screen they open first.
     */
    val librarySort: LibrarySort = LibrarySort.TITLE,
)

/** Follow the phone, or pick one of the three palettes the app ships. */
enum class ThemeChoice { SYSTEM, INK, PORCELAIN, AMOLED }

/** Follow the phone, or pick English or Arabic. */
enum class LanguageChoice { SYSTEM, ENGLISH, ARABIC }
