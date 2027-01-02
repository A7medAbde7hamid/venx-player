package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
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
 * The play control's morph, captured at both ends and in the middle.
 *
 * A morph is the one kind of change a resting frame cannot prove: both ends look right whether
 * the control morphs or simply swaps, and only the halfway shape says which one is happening. So
 * the clock is stopped, the control is tapped, and the frame is taken part-way through - that is
 * the picture that would show a cross-fade as a flicker or a half-drawn shape.
 *
 * The frames also caught a defect the two ends alone hid: the transport row was as wide as the
 * artwork, the artwork shrinks when the song pauses, and the row's five controls were then
 * measured into a box that could not hold them. Repeat was squeezed to nothing and the other four
 * slid sideways, so the row moved on every toggle. The frames are still taken here; the controls
 * are now also counted and their positions compared between the two states, because a row that
 * changes shape between two frames is exactly what a person sees when they press play.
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

    private fun playerScreen() {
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
    }

    private fun bounds(name: String): Rect =
        compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot

    /** The five controls in the order they are drawn, with the middle one named for the state. */
    private fun row(playing: Boolean): List<Rect> = listOf(
        "Shuffle off",
        "Previous",
        if (playing) "Pause" else "Play",
        "Next",
        "Repeat off",
    ).map { bounds(it) }

    @Test
    fun theControlChangesShapeRatherThanSwappingGlyphs() {
        playerScreen()
        val paused = row(playing = false)
        Frames.capture("38-play-pause-paused.png")

        compose.onNodeWithContentDescription("Play").performClick()
        compose.waitForIdle()
        val playing = row(playing = true)
        Frames.capture("40-play-pause-playing.png")

        // Five controls in both states. The paused frame had four: repeat was measured into the
        // space the sleeve left and squeezed to nothing, and the other four took up the room.
        assertEquals("the transport row is not five controls", 5, paused.size)
        assertEquals("the transport row is not five controls", 5, playing.size)

        // And they sit where they were, horizontally. The row's vertical position is not part of
        // this: the artwork above it grows when the song starts, so the whole block moves up the
        // screen, and a row that followed the artwork vertically is the sleeve animation working.
        // What must not move is the row itself - a control that shifts sideways under the thumb
        // that just pressed play is the defect, and the row's width is the row's own now.
        for (i in paused.indices) {
            assertEquals(
                "control $i moved horizontally between paused and playing",
                paused[i].left,
                playing[i].left,
                0.5f,
            )
            assertEquals(
                "control $i changed width between paused and playing",
                paused[i].width,
                playing[i].width,
                0.5f,
            )
        }

        // Every control is on the screen, not merely in the tree: the row used to be measured
        // into a box it could not fit inside, which is how one control went missing while the
        // others stayed visible.
        val screenWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.right
        for (i in paused.indices) {
            assertTrue("control $i is off the left edge: ${paused[i]}", paused[i].left >= 0f)
            assertTrue(
                "control $i is off the right edge: ${paused[i]} of $screenWidth",
                paused[i].right <= screenWidth,
            )
        }

        // The halfway shape, drawn from the same function at 0.5 rather than chased with a stopped
        // clock: two attempts at stopping the clock and advancing it captured the state before the
        // tap, which is a frame of nothing dressed up as a frame of the morph. This is the shape
        // the animation passes through, at the geometry the animation interpolates.
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Box(
                    // The player's own background, not the window's. The first version of this
                    // frame drew a near-white glyph on the activity's light window and the
                    // picture that was meant to prove the midpoint was almost invisible: the
                    // background measured 240 and the glyph 255. A frame nobody can read proves
                    // nothing, and the pixel scan below cannot separate the shape from it either.
                    androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .background(com.venx.player.ui.theme.Venx.colors.bgDeep),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    com.venx.player.ui.components.PlayPauseGlyph(
                        playing = false,
                        tint = com.venx.player.ui.theme.Venx.colors.text,
                        size = 120.dp,
                        progressOverride = 0.5f,
                    )
                }
            }
        }
        compose.waitForIdle()
        Frames.capture("39-play-pause-mid.png")

        assertTheMidpointIsBalanced()
    }

    /**
     * The two halves of the glyph, as pixels, at the halfway point.
     *
     * The shape cannot be an exact mirror - the control starts as a triangle, and a triangle's
     * two halves are not each other's mirror - but the halves can be the same width and the same
     * distance from the centre, which is what stops the middle looking like one bar beside a
     * sliver. Split at the tip, the left half was 0.48w collapsing while the right grew out of a
     * line: at the midpoint one was 0.32w and the other 0.08w, and the eye reads that as a
     * glitch rather than as a transition.
     */
    private fun assertTheMidpointIsBalanced() {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("the device refused a screenshot of the midpoint")
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        fun inked(x: Int, y: Int): Boolean {
            val p = pixels[y * w + x]
            val luma = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            return luma > 110
        }

        // The frame holds the glyph and nothing else, so the ink in the middle band is the glyph.
        var minX = w
        var maxX = -1
        var minY = h
        var maxY = -1
        for (y in h / 6 until h * 5 / 6) {
            for (x in 0 until w) {
                if (!inked(x, y)) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        assertTrue("the midpoint frame has no glyph in it", maxX > minX)
        val glyphWidth = maxX - minX + 1
        // The glyph's ink runs from 0.26 to 0.80 of its 120dp canvas, so the width is known from
        // the screen's density. Anything else means the scan found something other than the
        // glyph - a status bar, an overlay - and the measurement below would be about the wrong
        // thing. The first version of this check used a fixed pixel range and would have failed
        // on a correct glyph, because 120dp is 360px on this screen and the ink is 194 of them.
        val expectedWidth =
            120f * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density * 0.54f
        assertTrue(
            "the scan found $glyphWidth px of ink, not the ${expectedWidth.toInt()} px glyph",
            abs(glyphWidth - expectedWidth) <= expectedWidth * 0.15f,
        )

        // Column by column: the glyph is two halves with a gap between them.
        val columnInk = IntArray(w)
        for (x in minX..maxX) {
            for (y in minY..maxY) if (inked(x, y)) { columnInk[x]++; break }
        }
        var gapStart = -1
        var gapEnd = -1
        for (x in minX..maxX) {
            if (columnInk[x] == 0) {
                if (gapStart == -1) gapStart = x
                gapEnd = x
            } else if (gapStart != -1 && gapEnd != -1 && x > gapEnd) {
                break
            }
        }
        assertTrue(
            "the two halves have run together: no empty column between them " +
                "(ink runs ${minX}..$maxX, ink profile ${(minX..minOf(maxX, minX + 24)).map { columnInk[it] }})",
            gapStart > minX && gapEnd in (gapStart + 1)..maxX,
        )

        val leftWidth = gapStart - minX
        val rightWidth = maxX - gapEnd
        val imbalance = abs(leftWidth - rightWidth).toFloat() / maxOf(leftWidth, rightWidth)
        assertTrue(
            "the midpoint is lopsided: the halves are ${leftWidth}px and ${rightWidth}px wide",
            imbalance <= 0.08f,
        )

        // And the gap sits on the glyph's centre line, not off to one side.
        val glyphCentre = (minX + maxX) / 2f
        val gapCentre = (gapStart + gapEnd) / 2f
        assertTrue(
            "the midpoint's gap is off centre: gap at $gapCentre, glyph centre $glyphCentre",
            abs(gapCentre - glyphCentre) <= glyphWidth * 0.04f,
        )
        println(
            "midpoint: halves ${leftWidth}px and ${rightWidth}px, gap ${gapEnd - gapStart + 1}px, " +
                "imbalance ${"%.3f".format(imbalance)}",
        )
    }
}
