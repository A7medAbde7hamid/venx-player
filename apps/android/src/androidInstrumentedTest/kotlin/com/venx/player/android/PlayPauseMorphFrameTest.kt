package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
 * The play control's morph, captured at both ends and in the middle.
 *
 * A morph is the one kind of change a resting frame cannot prove: both ends look right whether
 * the control morphs or simply swaps, and only the halfway shape says which one is happening. So
 * the clock is stopped, the control is tapped, and the frame is taken part-way through - that is
 * the picture that would show a cross-fade as a flicker or a half-drawn shape.
 */
class PlayPauseMorphFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val track = Track(
        id = TrackId("morph-1"),
        title = "Dernière danse",
        relativePath = "Music/Indila/Dernière danse.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = "Indila",
        album = "Mini World",
    )

    private fun state(playing: Boolean) = PlayerScreenState(
        track = track,
        playing = playing,
        position = PositionMs(74_000L),
        duration = DurationMs(215_000L),
        queuePosition = 1,
        queueSize = 2,
    )

    @Test
    fun theControlChangesShapeRatherThanSwappingGlyphs() {
        compose.activity.setContent {
            var playing by remember { mutableStateOf(false) }
            VenxTheme(darkTheme = true) {
                PlayerScreen(
                    state = state(playing),
                    onPlayPause = { playing = !playing },
                    // The whole transport in the frame, so the morph is seen in its row.
                    onShuffle = {},
                    onRepeat = {},
                )
            }
        }
        compose.waitForIdle()
        Frames.capture("38-play-pause-paused.png")

        // The clock is ours for the length of the change, so the halfway shape can be caught
        // rather than inferred.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Play").performClick()
        // Two steps, not one: the first frame is what lets the tap's state change reach the
        // composition and start the animation. Advancing straight to the midpoint caught the
        // screen before anything had changed, which is a frame of the state before the tap
        // dressed up as a frame of the morph.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(110L)
        Frames.capture("39-play-pause-mid.png")

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        Frames.capture("40-play-pause-playing.png")
    }
}
