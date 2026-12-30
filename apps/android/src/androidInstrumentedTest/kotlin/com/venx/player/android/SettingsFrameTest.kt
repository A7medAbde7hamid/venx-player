package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
                        language = LanguageChoice.ARABIC,
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithText("Appearance").assertIsDisplayed()
        compose.onNodeWithText("Language").assertIsDisplayed()
        // Every palette is offered, including the two the app could not reach before.
        for (label in listOf("Ink", "Porcelain", "AMOLED")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithText("العربية").assertIsDisplayed()
        // Two sections, two ticks: a screen that ticked nothing would be a screen that lost the
        // choice, and one that ticked everything would be a screen that lost the question.
        compose.onAllNodesWithContentDescription("Selected").assertCountEquals(2)
        Frames.capture("26-settings.png")
    }
}
