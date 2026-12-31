package com.venx.player.data

import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import com.venx.player.model.LibrarySort
import com.venx.player.model.SeekStyle
import com.venx.player.model.ThemeChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Where the two choices are kept. */
interface SettingsStore {
    suspend fun load(): AppSettings
    suspend fun save(settings: AppSettings)
}

/**
 * The settings as two lines in one small file, through the same atomic write the other stores use.
 *
 * Unknown or damaged values fall back to the default rather than to a crash: a settings file is
 * the one thing a person can edit by hand, and the app has to start whatever it finds. A missing
 * file is the defaults, which is what a fresh install is.
 */
class FileSettingsStore(private val file: File) : SettingsStore {

    override suspend fun save(settings: AppSettings) = withContext(Dispatchers.IO) {
        AtomicFile.write(
            file,
            buildString {
                append("theme\t").append(settings.theme.name).append('\n')
                append("language\t").append(settings.language.name).append('\n')
                append("motion\t").append(if (settings.reduceMotion) "REDUCED" else "FULL").append('\n')
                append("sort\t").append(settings.librarySort.name).append('\n')
                append("seek\t").append(settings.seekStyle.name).append('\n')
            },
        )
        Unit
    }

    override suspend fun load(): AppSettings = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext AppSettings()
        var theme = ThemeChoice.SYSTEM
        var language = LanguageChoice.SYSTEM
        var reduceMotion = false
        var librarySort = LibrarySort.TITLE
        var seekStyle = SeekStyle.Bar
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            val value = parts.getOrNull(1)?.trim()
            when (parts[0]) {
                "theme" -> theme = ThemeChoice.entries.firstOrNull { it.name == value } ?: ThemeChoice.SYSTEM
                "language" -> language = LanguageChoice.entries.firstOrNull { it.name == value } ?: LanguageChoice.SYSTEM
                "motion" -> reduceMotion = value == "REDUCED"
                "sort" -> librarySort = LibrarySort.entries.firstOrNull { it.name == value } ?: LibrarySort.TITLE
                "seek" -> seekStyle = SeekStyle.of(value)
            }
        }
        AppSettings(
            theme = theme,
            language = language,
            reduceMotion = reduceMotion,
            librarySort = librarySort,
            seekStyle = seekStyle,
        )
    }
}

/**
 * The settings in memory, saved on every change.
 *
 * The whole file is rewritten per change because it is two lines, and a save that returns means
 * the choice survives a kill rather than surviving until the next save.
 */
class SettingsBook(private val store: SettingsStore) {

    private var settings: AppSettings = AppSettings()

    suspend fun restore(): AppSettings {
        settings = store.load()
        return settings
    }

    fun current(): AppSettings = settings

    suspend fun setTheme(theme: ThemeChoice) {
        if (theme == settings.theme) return
        commit(settings.copy(theme = theme))
    }

    suspend fun setLanguage(language: LanguageChoice) {
        if (language == settings.language) return
        commit(settings.copy(language = language))
    }

    suspend fun setReduceMotion(reduced: Boolean) {
        if (reduced == settings.reduceMotion) return
        commit(settings.copy(reduceMotion = reduced))
    }

    suspend fun setLibrarySort(sort: LibrarySort) {
        if (sort == settings.librarySort) return
        commit(settings.copy(librarySort = sort))
    }

    suspend fun setSeekStyle(style: SeekStyle) {
        if (style == settings.seekStyle) return
        commit(settings.copy(seekStyle = style))
    }

    private suspend fun commit(next: AppSettings) {
        settings = next
        store.save(next)
    }
}
