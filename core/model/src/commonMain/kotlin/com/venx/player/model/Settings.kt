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
    /**
     * The shape of the seek band. Remembered for the same reason the sort is: a person who picks a
     * shape and loses it on the next launch has been asked the same question twice.
     */
    val seekStyle: SeekStyle = SeekStyle.Bar,
    /**
     * Where the accent colour comes from: the palette's own, or the cover of what is playing.
     * The second is the thing the app was first described with - a theme that changes with the
     * song - and it is a choice rather than the only behaviour, because a cover's colour is not
     * always a good one to put text on.
     */
    val accent: AccentChoice = AccentChoice.ARTWORK,
)

/**
 * The shapes the seek band can take, in the order the old app offered them.
 *
 * Every style draws in the same band and answers the same drag, so this is a choice about what a
 * person looks at, never about how the control works.
 */
enum class SeekStyle(val label: String) {
    Bar("Bar"),
    Arc("Arc"),
    Wave("Wave"),
    Blocks("Blocks"),
    Tape("Tape"),
    Ring("Ring"),
    ;

    companion object {
        fun of(value: String?): SeekStyle = entries.firstOrNull { it.name == value } ?: Bar
    }
}

/**
 * Where the accent comes from.
 *
 * [ARTWORK] is the interesting one and the reason this is a setting rather than a constant: a
 * cover gives a colour the palette could never ship, and it also gives colours that are too pale
 * or too dark to sit under white text. The extraction holds the result to a usable range, and the
 * choice stays the person's so a cover that reads badly can be switched off.
 */
enum class AccentChoice { THEME, ARTWORK }

/** Follow the phone, or pick one of the three palettes the app ships. */
enum class ThemeChoice { SYSTEM, INK, PORCELAIN, AMOLED }

/** Follow the phone, or pick English or Arabic. */
enum class LanguageChoice { SYSTEM, ENGLISH, ARABIC }
