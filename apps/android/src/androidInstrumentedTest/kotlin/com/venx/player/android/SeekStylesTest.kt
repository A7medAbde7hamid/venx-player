package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.venx.player.model.SeekStyle
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.PlayerScreen
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * The seek family, one shape per test.
 *
 * One test per shape rather than a loop: the first version of this changed the style five times in
 * one test and photographed each, and the frames came out one shape behind their names - the
 * picture of the wave was the arc, and blocks was never photographed at all. A test that passes
 * while producing mislabelled evidence is worse than one that fails, because the evidence is the
 * thing a person looks at.
 *
 * The rule the family is built on is that a style changes what you see and never where you touch.
 * Every test does the same thing to its shape - taps the middle of the band - and asserts the
 * position that comes back, so a shape that drew beautifully and swallowed the drag fails here.
 */
class SeekStylesTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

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
    fun arcDrawsAndAnswersTheDrag() = drawAndTap(SeekStyle.Arc, "39-seek-arc.png")

    @Test
    fun waveDrawsAndAnswersTheDrag() = drawAndTap(SeekStyle.Wave, "40-seek-wave.png")

    @Test
    fun blocksDrawsAndAnswersTheDrag() = drawAndTap(SeekStyle.Blocks, "41-seek-blocks.png")

    @Test
    fun tapeDrawsAndAnswersTheDrag() = drawAndTap(SeekStyle.Tape, "42-seek-tape.png")

    @Test
    fun ringDrawsAndAnswersTheDrag() = drawAndTap(SeekStyle.Ring, "44-seek-ring.png")

    /**
     * The shape on screen, then the drag, then the frame.
     *
     * The sleeps are deliberate and are not padding: the assertions read the semantics tree, which
     * is up to date the instant the composition is, but a screenshot is of what the device has
     * drawn. Without the pause the frame is of the previous shape, which is how the first version
     * of this test produced a picture of the arc under the name of the wave.
     */
    private fun drawAndTap(style: SeekStyle, frame: String) {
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
                    seekStyle = style,
                    onSeek = { positionMs -> sought.add(positionMs) },
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)

        compose.onNodeWithTag("seek-line").assertIsDisplayed()
        compose.onNodeWithTag("seek-line").performTouchInput {
            click(Offset(width * 0.5f, center.y))
        }
        compose.waitForIdle()
        Thread.sleep(400)

        assertTrue("the band reported a position for $style", sought.isNotEmpty())
        val middle = 215_000L / 2
        assertTrue(
            "a tap at the middle of the band seeks to the middle, got ${sought.last()} ms",
            abs(sought.last() - middle) < 215_000L / 20,
        )
        Frames.capture(frame)
    }
}
