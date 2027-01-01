package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.venx.player.ui.settings.offeredLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.util.Locale
import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice
import com.venx.player.ui.screens.SettingsScreen
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * Settings as a frame: both sections, and exactly the two choices that are in force ticked.
 *
 * What a frame proves here that a store test cannot: every option is on screen, the one chosen is
 * marked, and the two sections are the ones the app actually reads. The store's rules - defaults,
 * unknown values, a damaged line - are proven in `SettingsBookTest`.
 */
class SettingsFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun bothSectionsAreOnScreenAndOnlyTheChosenRowsAreTicked() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                SettingsScreen(
                    settings = AppSettings(
                        theme = ThemeChoice.AMOLED,
                        language = LanguageChoice.ENGLISH,
                        reduceMotion = true,
                    ),
                    // What this build can actually show. Arabic is absent because there is no
                    // values-ar yet, and the screen must not offer a language it cannot speak.
                    languages = listOf(LanguageChoice.SYSTEM, LanguageChoice.ENGLISH),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        // Scrolled to rather than assumed displayed: this class shares a process with the whole
        // suite in the adapter-mutation job, where a player bar from an earlier test shortens the
        // settings list. Asserting a row is on screen without scrolling to it is an assertion
        // about the height of the device, and it failed there twice with two different rows.
        compose.onNodeWithText("Appearance").performScrollTo().assertIsDisplayed()
        // Scrolled to, not assumed: with a player bar on screen the settings list is shorter
        // than the emulator and this row moves below the fold. Asserting it without scrolling
        // was an assertion about the screen height, and it is what made this test red in the
        // adapter-mutation job while passing on its own.
        compose.onNodeWithText("Language").performScrollTo().assertIsDisplayed()
        // Every palette is offered, including the two the app could not reach before.
        for (label in listOf("Ink", "Porcelain", "AMOLED")) {
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        // A language with no strings is not offered: the row would be a tick that changes
        // nothing, and the screen would stay English while claiming otherwise.
        compose.onNodeWithText("العربية").assertDoesNotExist()
        compose.onNodeWithText("Reduced").performScrollTo().assertIsDisplayed()
        // Which rows are ticked, named one by one rather than counted. A count breaks the day a
        // new list of choices arrives - it did, when the seek styles landed - and a count also
        // passes when the wrong row is ticked and the right one is not. The set does neither.
        assertTicked(
            ticked = listOf("AMOLED", "Reduced", "English", "Bar"),
            unticked = listOf(
                "Ink", "Porcelain", "Animated", "Follow the phone",
                "Arc", "Wave", "Blocks", "Tape", "Ring",
            ),
        )
        Frames.capture("26-settings.png")

        // The diagnostics row does something rather than choosing something, so it has no tick:
        // a tick beside it would claim it was one of the choices in force. It is reached the way
        // a person reaches it, by scrolling - asserting it is on screen without scrolling would
        // be an assertion about this emulator's height, which is how this test went red in the
        // mutation job while passing here.
        compose.onNodeWithText("Diagnostics").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Share diagnostics").performScrollTo().assertIsDisplayed()
        // The sentence that says what the row hands over, and where it goes, is on the screen
        // rather than in a permission dialog.
        compose.onNodeWithText("Device, library and the last crash. You choose where it goes.")
            .performScrollTo()
            .assertIsDisplayed()
        assertTicked(
            ticked = listOf("AMOLED", "Reduced", "English", "Bar"),
            unticked = listOf("Ink", "Porcelain", "Animated", "Follow the phone"),
        )
        Frames.capture("27-settings-diagnostics.png")
    }

    /**
     * The rule that stops a language being offered without its strings.
     *
     * The list is derived from the resource locales this build actually packages, so this test is
     * the other half of that: it says the derivation is the thing being offered. The day
     * `values-ar` lands, this flips from asserting Arabic is absent to asserting it is there, and
     * nothing else has to change.
     */
    @Test
    fun theOfferedLanguagesAreTheOnesThisBuildCarries() {
        val context: android.content.Context = ApplicationProvider.getApplicationContext()
        val packaged = context.assets.locales.map { Locale.forLanguageTag(it).language }.toSet()
        val offered = offeredLanguages(context)

        assertTrue("English is the default copy and is always offered", LanguageChoice.ENGLISH in offered)
        assertEquals(
            "Arabic is offered exactly when this build carries Arabic strings",
            "ar" in packaged,
            LanguageChoice.ARABIC in offered,
        )
    }

    /**
     * The rows that carry a tick, named rather than counted, and every other row named as one that
     * must not.
     *
     * A ticked row is a clickable row whose semantics merge its label and the tick's description,
     * so one matcher asks both questions at once: this label, with a tick in it.
     */
    private fun assertTicked(ticked: List<String>, unticked: List<String>) {
        for (label in ticked) {
            compose.onNode(hasText(label) and hasContentDescription("Selected"))
                .assertExists("\"$label\" should carry the tick")
        }
        for (label in unticked) {
            // No message argument: assertDoesNotExist takes none, and a label in the failure
            // output would come from the matcher anyway.
            compose.onNode(hasText(label) and hasContentDescription("Selected"))
                .assertDoesNotExist()
        }
    }
}
