package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import com.venx.player.model.SeekStyle
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.PlayerScreen
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * The seek family, one shape at a time.
 *
 * The rule the family is built on is that a style changes what you see and never where you touch.
 * So the test does the same thing to every style - taps the middle of the band - and asserts every
 * one of them reports the same position back. A style that drew beautifully and swallowed the drag
 * would fail here rather than on a phone.
 *
 * Each shape is also photographed, because a shape is the one thing a test cannot read: whether the
 * arc looks like an arc is a question for an eye.
 */
class SeekStylesTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val style = mutableStateOf(SeekStyle.Arc)
    private val sought = mutableListOf<Long>()

    private val track = Track(
        id = TrackId("seek-1"),
        title = "Dernière danse",
        relativePath = "Music/Indila/Dernière danse.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = "Indila",
        album = "Mini World",
    )

    @Test
    fun everyShapeAnswersTheSameTapInTheSameBand() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlayerScreen(
                    state = PlayerScreenState(
                        track = track,
                        playing = true,
                        position = PositionMs(74_000L),
                        duration = DurationMs(215_000L),
                        queuePosition = 1,
                        queueSize = 2,
                    ),
                    seekStyle = style.value,
                    onSeek = { fraction -> sought.add(fraction) },
                )
            }
        }
        compose.waitForIdle()

        val frames = mapOf(
            SeekStyle.Arc to "39-seek-arc.png",
            SeekStyle.Wave to "40-seek-wave.png",
            SeekStyle.Blocks to "41-seek-blocks.png",
            SeekStyle.Tape to "42-seek-tape.png",
            SeekStyle.Ring to "44-seek-ring.png",
        )
        for ((shape, frame) in frames) {
            style.value = shape
            compose.waitForIdle()
            compose.onNodeWithTag("seek-line").assertIsDisplayed()
            compose.onNodeWithTag("seek-line").performTouchInput {
                click(Offset(width * 0.5f, center.y))
            }
            compose.waitForIdle()
            Frames.capture(frame)
        }

        assertEquals("every shape reports one position", frames.size, sought.size)
        val middle = 215_000L / 2
        for (positionMs in sought) {
            assertTrue(
                "a tap at the middle of the band seeks to the middle, got $positionMs ms",
                abs(positionMs - middle) < 215_000L / 20,
            )
        }
    }
}
