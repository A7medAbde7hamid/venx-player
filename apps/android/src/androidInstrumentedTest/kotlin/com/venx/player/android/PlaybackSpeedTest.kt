package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.PlaybackRate
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.PlayerScreen
import com.venx.player.ui.screens.speedLabel
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.theme.VenxTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Playback speed, both halves of the promise.
 *
 * The first test is about the engine: Media3 takes speed and pitch together, and the pitch is the
 * half that matters. A speed control that transposes is not a speed control, and "Media3 preserves
 * pitch" is a claim about a parameter this code passes, so the parameter is what the test reads.
 *
 * The second is about the control a person meets, and the frame is the point of it.
 */
class PlaybackSpeedTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun theEngineChangesSpeedAndLeavesThePitchAlone() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val engine = Media3AudioEngine(context, scope)
        try {
            assertEquals("an engine starts at normal speed", 1f, engine.rate.value, 0f)
            engine.setRate(PlaybackRate(1.5f))
            val parameters = engine.playbackParameters
            assertEquals("the player runs at the rate it was given", 1.5f, parameters.speed, 0f)
            assertEquals(
                "and the pitch is untouched: a speed change is not a transposition",
                1f,
                parameters.pitch,
                0f,
            )
            engine.setRate(PlaybackRate(0.75f))
            assertEquals(0.75f, engine.playbackParameters.speed, 0f)
        } finally {
            engine.release()
            scope.cancel()
        }
    }

    @Test
    fun theRateIsOnThePlayerAndSaysWhatItIsSetTo() {
        val track = Track(
            id = TrackId("speed-1"),
            title = "Dernière danse",
            relativePath = "Music/Indila/Dernière danse.mp3",
            duration = DurationMs(215_000L),
            addedAt = 0L,
            artist = "Indila",
            album = "Mini World",
        )
        compose.activity.setContent {
            var rate by remember { mutableStateOf(1f) }
            VenxTheme(darkTheme = true) {
                PlayerScreen(
                    state = PlayerScreenState(
                        track = track,
                        playing = true,
                        position = PositionMs(74_000L),
                        duration = DurationMs(215_000L),
                        queuePosition = 1,
                        queueSize = 2,
                        rate = rate,
                    ),
                    onSpeed = { chosen: Float -> rate = chosen },
                )
            }
        }
        compose.waitForIdle()

        // Normal speed is a plain label on the sheet's row, not a state on the player.
        compose.onNodeWithContentDescription("More").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1×").assertIsDisplayed()
        compose.onNodeWithText("Playback speed").performClick()
        compose.onNodeWithText("1.5×").assertIsDisplayed()
        compose.onNodeWithText("1.5×").performClick()
        compose.waitForIdle()

        compose.onNodeWithText(speedLabel(1.5f)).assertIsDisplayed()
        Frames.capture("37-player-speed.png")
    }
}
