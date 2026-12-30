package com.venx.player.data

import com.venx.player.model.AppSettings
import com.venx.player.model.LibrarySort
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The two choices, and what the app does when the file is missing, damaged, or edited by hand.
 *
 * A settings file is the one file a person might open and change, so the rules here are about
 * starting anyway: a missing file is the defaults, an unknown value is the default for that one
 * setting, and a line that makes no sense costs that line rather than the app.
 */
class SettingsBookTest {

    private val dir: File = Files.createTempDirectory("venx-settings").toFile()
    private val file = File(dir, "settings.txt")

    private fun book() = SettingsBook(FileSettingsStore(file))

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aFreshInstallIsTheDefaults() = runBlocking {
        assertEquals(AppSettings(), book().restore())
        assertEquals(ThemeChoice.SYSTEM, book().restore().theme)
        assertEquals(LanguageChoice.SYSTEM, book().restore().language)
    }

    @Test
    fun bothChoicesSurviveARestart() = runBlocking {
        val first = book()
        first.restore()
        first.setTheme(ThemeChoice.AMOLED)
        first.setLanguage(LanguageChoice.ARABIC)

        val reopened = book().restore()
        assertEquals(ThemeChoice.AMOLED, reopened.theme)
        assertEquals(LanguageChoice.ARABIC, reopened.language)
    }

    @Test
    fun settingTheSameValueWritesNothingNew() = runBlocking {
        val book = book()
        book.restore()
        book.setTheme(ThemeChoice.INK)
        val first = file.readText()
        book.setTheme(ThemeChoice.INK)
        assertEquals(first, file.readText())
    }

    @Test
    fun aValueNobodyRecognisesFallsBackForThatSettingOnly() = runBlocking {
        file.writeText("theme\tNEON\nlanguage\tARABIC\n")
        val loaded = book().restore()
        assertEquals(ThemeChoice.SYSTEM, loaded.theme)
        assertEquals(LanguageChoice.ARABIC, loaded.language)
    }

    @Test
    fun aDamagedLineCostsThatLineAndNothingElse() = runBlocking {
        file.writeText("theme\tINK\nnonsense\nlanguage\n")
        val loaded = book().restore()
        assertEquals(ThemeChoice.INK, loaded.theme)
        assertEquals(LanguageChoice.SYSTEM, loaded.language)
    }
    @Test
    fun theLibrarySortSurvivesARestartAndAnUnknownOneFallsBack() = runBlocking {
        val store = FileSettingsStore(file)
        val book = SettingsBook(store)
        book.restore()

        book.setLibrarySort(LibrarySort.DATE_ADDED)
        assertEquals(
            "the order survives a restart",
            LibrarySort.DATE_ADDED,
            SettingsBook(FileSettingsStore(file)).also { it.restore() }.current().librarySort,
        )

        // A hand-edited file with a value this build does not know: the default, not a crash.
        file.writeText(file.readText() + "sort\tSOMETHING_NEW\n")
        assertEquals(LibrarySort.TITLE, FileSettingsStore(file).load().librarySort)
    }
}
