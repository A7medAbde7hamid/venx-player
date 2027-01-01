package com.venx.player.model

/**
 * The settings as lines of text: the one place that knows the shape of the settings file.
 *
 * It lives here rather than beside the file because two things write it - the settings store, and
 * a backup, which carries the settings inside itself so that a new phone starts where the old one
 * was. A second implementation would be a second format within a month.
 *
 * Reading never fails. A settings file is the one file a person can edit by hand, and the app has
 * to start whatever it finds: an unknown value falls back to the default, and a line it does not
 * recognise is skipped.
 */
object SettingsLines {

    fun write(settings: AppSettings): String = buildString {
        append("theme\t").append(settings.theme.name).append('\n')
        append("language\t").append(settings.language.name).append('\n')
        append("motion\t").append(if (settings.reduceMotion) "REDUCED" else "FULL").append('\n')
        append("sort\t").append(settings.librarySort.name).append('\n')
        append("seek\t").append(settings.seekStyle.name).append('\n')
        append("accent\t").append(settings.accent.name).append('\n')
    }

    fun parse(text: String): AppSettings {
        var theme = ThemeChoice.SYSTEM
        var language = LanguageChoice.SYSTEM
        var reduceMotion = false
        var librarySort = LibrarySort.TITLE
        var seekStyle = SeekStyle.Bar
        var accent = AccentChoice.ARTWORK
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            val value = parts.getOrNull(1)?.trim()
            when (parts[0]) {
                "theme" -> theme = ThemeChoice.entries.firstOrNull { it.name == value } ?: ThemeChoice.SYSTEM
                "language" -> language = LanguageChoice.entries.firstOrNull { it.name == value } ?: LanguageChoice.SYSTEM
                "motion" -> reduceMotion = value == "REDUCED"
                "sort" -> librarySort = LibrarySort.entries.firstOrNull { it.name == value } ?: LibrarySort.TITLE
                "seek" -> seekStyle = SeekStyle.of(value)
                "accent" -> accent = AccentChoice.entries.firstOrNull { it.name == value } ?: AccentChoice.ARTWORK
            }
        }
        return AppSettings(
            theme = theme,
            language = language,
            reduceMotion = reduceMotion,
            librarySort = librarySort,
            seekStyle = seekStyle,
            accent = accent,
        )
    }
}
