package com.venx.player.android

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice
import com.venx.player.ui.screens.SettingsScreen
import com.venx.player.ui.settings.offeredLanguages
import com.venx.player.ui.theme.VenxTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The in-app volume slider, over the phone's own media stream.
 *
 * Two halves again: that the slider is on the screen and says where it is, and that the thing
 * behind it really moves the stream the hardware buttons move. A slider that only repaints itself
 * would pass a screenshot and change nothing about how loud the music is.
 */
class VolumeSliderTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun theSliderMovesThePhonesMediaStream() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val original = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val volume = SystemVolume(context)
        try {
            assertTrue("this device reports a media stream to move", volume.available)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val quarter = volume.setLevel(0.25f)
            // One step either way, because the stream has whole steps and 25% of fifteen steps
            // is not a whole one.
            assertTrue(
                "25% lands within a step of 25%, got $quarter",
                kotlin.math.abs(quarter - 0.25f) <= 1f / max,
            )
            val loud = volume.setLevel(0.75f)
            assertTrue(
                "75% lands within a step of 75%, got $loud",
                kotlin.math.abs(loud - 0.75f) <= 1f / max,
            )
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)
        }
    }

    @Test
    fun theVolumeIsOnTheSettingsScreenAndShowsItsLevel() {
        compose.activity.setContent {
            var level by remember { mutableStateOf(0.6f) }
            VenxTheme(darkTheme = true) {
                SettingsScreen(
                    settings = AppSettings(
                        theme = ThemeChoice.AMOLED,
                        language = LanguageChoice.ENGLISH,
                        reduceMotion = false,
                    ),
                    languages = offeredLanguages(ApplicationProvider.getApplicationContext()),
                    volume = level,
                    onVolume = { level = it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Playback").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Volume").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("60%").assertIsDisplayed()

        compose.onNodeWithContentDescription("Playback volume")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.35f) }
        compose.waitForIdle()

        // The number moves with the slider, so the level is not carried by the thumb's position
        // alone.
        compose.onNodeWithText("35%").assertIsDisplayed()
        // Scrolled to the slider itself before the frame, not to its label. The first capture of
        // this frame stopped at the label with the control below the fold, which is a picture
        // that proves the section exists and nothing about the thing the section is for.
        compose.onNodeWithContentDescription("Playback volume").performScrollTo().assertIsDisplayed()
        compose.waitForIdle()
        Frames.capture("38-settings-volume.png")
    }
}
