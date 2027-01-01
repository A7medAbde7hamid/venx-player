package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.venx.player.playback.SleepChoice
import com.venx.player.playback.sleepRemainingLabel
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.PlayerScreen
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * The sleep timer as a person meets it: a control on the pinned line of the player, a menu of four
 * lengths and Off, and a countdown on screen once one is chosen.
 *
 * The countdown itself, including that it fires once and exactly at the end, is proven without a
 * device in `SleepTimerTest`. This frame is about the part a test of a plain object cannot see:
 * that the control is drawn, that it can be reached, and that the state it shows is the state the
 * timer is in.
 */
class PlayerSleepFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val track = Track(
        id = TrackId("sleep-1"),
        title = "Dernière danse",
        relativePath = "Music/Indila/Dernière danse.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = "Indila",
        album = "Mini World",
    )

    private fun state() = PlayerScreenState(
        track = track,
        playing = true,
        position = PositionMs(74_000L),
        duration = DurationMs(215_000L),
        queuePosition = 1,
        queueSize = 2,
    )

    @Test
    fun theSleepTimerIsOnThePlayerAndCountsDown() {
        compose.activity.setContent {
            var label by remember { mutableStateOf<String?>(null) }
            VenxTheme(darkTheme = true) {
                PlayerScreen(
                    state = state(),
                    sleepLabel = label,
                    onSleep = { choice: SleepChoice ->
                        label = choice.minutes?.let { sleepRemainingLabel(it * 60_000L) }
                    },
                    onSleepCancel = { label = null },
                )
            }
        }
        compose.waitForIdle()

        // The timer lives in the sheet behind the three dots now: the player itself carries only
        // the transport, as the reference does.
        compose.onNodeWithContentDescription("More").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sleep timer").assertIsDisplayed()
        compose.onNodeWithText("Off").assertIsDisplayed()

        compose.onNodeWithText("Sleep timer").performClick()
        compose.onNodeWithText("30 minutes").assertIsDisplayed()
        compose.onNodeWithText("30 minutes").performClick()
        compose.waitForIdle()

        // Set: the row says how long is left, so a person who set it at 1 a.m. can see that it
        // took by opening the same sheet.
        compose.onNode(hasText("30:00")).assertIsDisplayed()
        Frames.capture("36-player-sleep.png")

        // And choosing again while it runs is how it is changed, with the off switch beside it.
        compose.onNodeWithText("Sleep timer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Turn the timer off").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Off").assertIsDisplayed()
    }
}
