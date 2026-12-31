package com.venx.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.venx.player.model.SeekStyle
import com.venx.player.ui.theme.Venx
import kotlin.math.sin

/**
 * The seek family: one band, five shapes.
 *
 * The rule the family keeps is that a style changes what you see and never where you touch. The
 * band is the same 24dp strip under the title for every style, the drag surface is the whole band,
 * and a thumb learns the control once. Everything here draws inside that band and nothing reaches
 * onto the artwork.
 *
 * Every shape takes the same two colours: the accent for what has been played, and the line colour
 * for what is left. A style that carried its state by shape alone would be a style nobody could
 * read at a glance, and a style that carried it by hue alone would fail the theme's own rule.
 */
@Composable
fun SeekBand(
    style: SeekStyle,
    fraction: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = Venx.colors
    val played = if (enabled) c.accent else c.textFaint
    val rest = c.lineStrong
    val f = fraction.coerceIn(0f, 1f)
    Canvas(modifier.fillMaxWidth().height(24.dp)) {
        when (style) {
            SeekStyle.Bar -> drawBar(f, played, rest)
            SeekStyle.Arc -> drawArcBand(f, played, rest)
            SeekStyle.Wave -> drawWave(f, played, rest)
            SeekStyle.Blocks -> drawBlocks(f, played, rest)
            SeekStyle.Tape -> drawTape(f, played, rest)
            // The ring is drawn around the play button, not in this band. The band still draws
            // the plain line, because the drag surface and the times are the same for every
            // style and a band that vanished would take the control with it.
            SeekStyle.Ring -> drawBar(f, played, rest)
        }
    }
}

/** Bar: the plain line. A track, a fill and a round thumb on it. */
private fun DrawScope.drawBar(fraction: Float, played: Color, rest: Color) {
    val cy = size.height / 2f
    val thickness = 3.dp.toPx()
    drawLine(rest, Offset(0f, cy), Offset(size.width, cy), thickness, StrokeCap.Round)
    drawLine(played, Offset(0f, cy), Offset(size.width * fraction, cy), thickness, StrokeCap.Round)
    drawCircle(played, radius = 6.5f.dp.toPx(), center = Offset(size.width * fraction, cy))
}

/**
 * Arc: the line bows upward and the thumb rides the curve.
 *
 * The thumb is placed by evaluating the same quadratic the path is built from, at the same
 * parameter. Placing it with a second formula is how the old build ended up with a thumb that
 * floated off the line at the middle of the track.
 */
private fun DrawScope.drawArcBand(fraction: Float, played: Color, rest: Color) {
    val w = size.width
    val bottom = size.height - 4.dp.toPx()
    val top = -size.height * 0.55f
    val start = Offset(4.dp.toPx(), bottom)
    val control = Offset(w / 2f, top)
    val end = Offset(w - 4.dp.toPx(), bottom)

    fun point(t: Float): Offset {
        val u = 1f - t
        return Offset(
            u * u * start.x + 2f * u * t * control.x + t * t * end.x,
            u * u * start.y + 2f * u * t * control.y + t * t * end.y,
        )
    }

    val full = Path().apply {
        moveTo(start.x, start.y)
        quadraticBezierTo(control.x, control.y, end.x, end.y)
    }
    drawPath(full, rest, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    // The played half is the same path, cut at the thumb's own x so the two meet exactly.
    val at = point(fraction)
    val playedPath = Path().apply {
        moveTo(start.x, start.y)
        quadraticBezierTo(control.x, control.y, at.x, at.y)
    }
    drawPath(playedPath, played, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(played, radius = 6.5f.dp.toPx(), center = at)
}

/**
 * Wave: a slow sine across the band, filled in accent up to the playhead.
 *
 * Two full periods, not one: a single period reads as a curve with a kink rather than as a wave,
 * and the shape is the only thing telling a person this is not the bar.
 */
private fun DrawScope.drawWave(fraction: Float, played: Color, rest: Color) {
    val w = size.width
    val cy = size.height / 2f
    val amplitude = size.height * 0.28f
    val steps = 96
    val path = Path()
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val x = w * t
        val y = cy - amplitude * sin(t * 4f * Math.PI.toFloat())
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, rest, style = Stroke(width = 2.5f.dp.toPx(), cap = StrokeCap.Round))
    clipRect(right = w * fraction) {
        drawPath(path, played, style = Stroke(width = 2.5f.dp.toPx(), cap = StrokeCap.Round))
    }
    val headX = w * fraction
    val headY = cy - amplitude * sin(fraction * 4f * Math.PI.toFloat())
    drawCircle(played, radius = 5.5f.dp.toPx(), center = Offset(headX, headY))
}

/** Blocks: the track as segments, so a glance gives an approximate position without a thumb. */
private fun DrawScope.drawBlocks(fraction: Float, played: Color, rest: Color) {
    val count = 28
    val gap = 3.dp.toPx()
    val blockWidth = (size.width - gap * (count - 1)) / count
    val top = size.height / 2f - 4.dp.toPx()
    val blockHeight = 8.dp.toPx()
    val playedBlocks = fraction * count
    for (i in 0 until count) {
        val left = i * (blockWidth + gap)
        // A block is played when the playhead is past its middle, so the row fills evenly rather
        // than by a fraction of a block.
        val color = if (i + 0.5f <= playedBlocks) played else rest
        drawRoundRect(
            color = color,
            topLeft = Offset(left, top),
            size = Size(blockWidth, blockHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
        )
    }
}

/** Tape: a rail with ticks, and a head that sits on it. The ticks are the "tape" of the name. */
private fun DrawScope.drawTape(fraction: Float, played: Color, rest: Color) {
    val cy = size.height / 2f
    val w = size.width
    val rail = 2.dp.toPx()
    drawLine(rest, Offset(0f, cy), Offset(w, cy), rail)
    val ticks = 24
    for (i in 0..ticks) {
        val x = w * i / ticks.toFloat()
        val tall = i % 4 == 0
        val half = if (tall) 6.dp.toPx() else 3.dp.toPx()
        val color = if (x <= w * fraction) played else rest
        drawLine(color, Offset(x, cy - half), Offset(x, cy + half), 1.5.dp.toPx())
    }
    val headX = w * fraction
    drawRoundRect(
        color = played,
        topLeft = Offset(headX - 2.dp.toPx(), cy - 8.dp.toPx()),
        size = Size(4.dp.toPx(), 16.dp.toPx()),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
    )
}

/**
 * The ring: a progress circle around the play button, and the one shape in the family that lives
 * on another surface.
 *
 * It keeps the family's two rules anyway. The drag is still the band below, and the dot sits on
 * the circle at the same angle the arc was swept to, so the thumb and the filled arc cannot
 * disagree about where the playhead is.
 */
@Composable
fun SeekRing(
    progress: Float,
    diameter: androidx.compose.ui.unit.Dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val c = Venx.colors
    val played = if (enabled) c.accent else c.textFaint
    val rest = c.lineStrong
    val f = progress.coerceIn(0f, 1f)
    androidx.compose.foundation.layout.Box(
        Modifier.size(diameter),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter)) {
            val stroke = 3.dp.toPx()
            val radius = (size.minDimension - stroke) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(rest, radius = radius, center = center, style = Stroke(width = stroke))
            drawArc(
                color = played,
                startAngle = -90f,
                sweepAngle = 360f * f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // The same angle the arc ends at, so the dot is on the ring rather than near it.
            val angle = Math.toRadians((-90f + 360f * f).toDouble())
            drawCircle(
                played,
                radius = 4.dp.toPx(),
                center = Offset(
                    center.x + (radius * kotlin.math.cos(angle)).toFloat(),
                    center.y + (radius * kotlin.math.sin(angle)).toFloat(),
                ),
            )
        }
        content()
    }
}
