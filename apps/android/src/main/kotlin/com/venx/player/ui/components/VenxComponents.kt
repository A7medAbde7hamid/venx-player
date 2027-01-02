package com.venx.player.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.venx.player.android.ArtworkLoader
import com.venx.player.ui.model.Track
import com.venx.player.ui.formatTime
import com.venx.player.android.R
import com.venx.player.model.SeekStyle
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxArtwork
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize
import kotlin.math.abs

/** One hairline. Dividers are a token, not a component style. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Venx.colors.line))
}

/**
 * Cover art: the picture inside the file, and the gradient plus a note only when the file has none.
 *
 * The gradient stays underneath while the picture loads, so a row never flashes empty, and a
 * non-square picture is cropped to the square rather than stretched into it.
 */
@Composable
fun Artwork(track: Track?, size: Dp, corner: Dp = VenxRadius.art) {
    val context = LocalContext.current
    val targetPx = with(LocalDensity.current) { size.roundToPx() }
    val source = track?.relativePath
    val art = produceState<Bitmap?>(initialValue = null, source, targetPx) {
        value = if (source == null) null else ArtworkLoader.load(context, source, targetPx)
    }.value
    val seed = track?.title?.hashCode() ?: 0
    val pair = VenxArtwork.gradients[abs(seed) % VenxArtwork.gradients.size]
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(pair.first, pair.second))),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(
                bitmap = art.asImageBitmap(),
                contentDescription = COVER_ART,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.32f),
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

/** What a loaded cover says it is, so a test can tell art from the placeholder. */
const val COVER_ART = "Cover art"

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    // No background of its own: the header sits on whatever the screen behind it painted. It used
    // to paint the theme's flat background, which on the library put a cold strip across the top of
    // a warm screen and left a visible seam at the tab line - the wash stops where a header starts
    // painting, and a person reads that edge instantly.
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                // 0.2.281's .topbar-title: 22px, weight 600, tracking -.02em, and nothing above
                // it - the eyebrow is hidden in the reference, so the screen is named once.
                Text(
                    title,
                    style = Venx.type.displayM.copy(
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.02).em,
                    ),
                    color = Venx.colors.text,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = Venx.type.caption,
                        color = Venx.colors.textMuted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            trailing?.invoke(this)
        }
        // .topbar's own border: 1px of the line colour, the full width. It is what stops the
        // first row of a list scrolling under the title from reading as part of it.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Venx.colors.line))
    }
}

@Composable
fun VenxPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(VenxSize.controlLg),
        shape = RoundedCornerShape(VenxRadius.pill),
        colors = ButtonDefaults.buttonColors(
            containerColor = Venx.colors.accent,
            contentColor = Venx.colors.onAccent,
            disabledContainerColor = Venx.colors.surface3,
            disabledContentColor = Venx.colors.textFaint,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
        elevation = null,
    ) {
        Text(text, style = Venx.type.bodyStrong.copy(fontSize = 16.sp))
    }
}

@Composable
fun VenxSecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(VenxSize.controlLg),
        shape = RoundedCornerShape(VenxRadius.pill),
    ) {
        Text(text, style = Venx.type.bodyStrong, color = Venx.colors.textMuted)
    }
}

/**
 * What was removed, and the one word that puts it back.
 *
 * One component for every screen that can lose something: the queue and the playlist both offer
 * the same undo in the same place, so a person learns it once. It has no timer - the state that
 * owns the undo outlives the screen, and a countdown would make whether something is kept depend
 * on how fast a thumb moved.
 */
@Composable
fun VenxUndoBar(label: String, onUndo: () -> Unit) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surface2)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.undo_removed, label),
            style = Venx.type.caption,
            color = c.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.undo_action),
            style = Venx.type.caption,
            color = c.accent,
            modifier = Modifier.clickable(onClick = onUndo).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** TrackRow: default, current, playing. Title, artist, duration; the current row carries the accent. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onClick: () -> Unit = {},
    favourite: Boolean = false,
    onToggleFavourite: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onSetRingtone: (() -> Unit)? = null,
    /** Takes the row out of the library. The file is not touched, and the removal is undoable. */
    onRemoveFromLibrary: (() -> Unit)? = null,
    /** True or false while a selection is being made; null when the screen is not selecting. */
    selected: Boolean? = null,
    onSelect: (() -> Unit)? = null,
) {
    val c = Venx.colors
    val t = Venx.type
    var menu by remember { mutableStateOf(false) }
    val hasMenu = onPlayNext != null || onAddToQueue != null || onSetRingtone != null ||
        onSelect != null || onRemoveFromLibrary != null
    val selecting = selected != null
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(VenxSize.rowHeight)
                .background(if (isCurrent) c.surface2 else Color.Transparent)
                // A tap plays the row; a long press asks what to do with it. The long press is
                // where the two queue commands live because a row that showed a third icon would
                // be a row of controls with the song squeezed between them.
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (hasMenu) ({ menu = true }) else null,
                )
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // In a selection the row leads with a tick, where the cover was: the covers of a
            // dozen rows are not what a person is looking at while choosing between them.
            if (selecting) {
                Icon(
                    imageVector = if (selected == true) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = stringResource(
                        if (selected == true) R.string.library_selected else R.string.library_not_selected,
                    ),
                    tint = if (selected == true) c.accent else c.textMuted,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(14.dp))
            } else {
                Artwork(track = track, size = VenxSize.rowArt, corner = VenxSize.rowArtCorner)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    // 0.2.281: .track-name 14.5px, weight 450, and .track-sub 12px.
                    style = t.title.copy(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isCurrent) c.accent else c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                // Artist and album on one line, truncated together: the old app's rows carry
                // both, and the album is often the only thing that tells two versions of the same
                // song apart at a glance.
                Text(
                    listOfNotNull(
                        track.artist ?: "Unknown artist",
                        track.album?.takeIf { it.isNotBlank() },
                    ).joinToString(" \u00b7 "),
                    style = t.caption.copy(fontSize = 12.sp),
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // The heart sits before the duration, on the rows that carry one. A row with no
            // callback has no heart rather than a disabled one: a control that cannot act is
            // noise in a list of hundreds.
            if (onToggleFavourite != null && !selecting) {
                IconButton(onClick = onToggleFavourite, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(
                            if (favourite) R.string.favourites_remove else R.string.favourites_add,
                        ),
                        tint = if (favourite) c.accent else c.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            // A gap before the duration, so a long title ellipsises clear of it. Without it the
            // title column runs right up to the duration and a long title's ellipsis lands against
            // the numbers, which reads as a broken column even though the layout is doing what it
            // was told. Short titles never showed it; the long fixture exists to.
            Spacer(Modifier.width(16.dp))
            Text(formatTime(track.duration), style = t.caption.copy(fontSize = 12.sp), color = c.textFaint)
            if (hasMenu) {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "More",
                        tint = c.textMuted,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            if (hasMenu) {
                Box {
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (onPlayNext != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.row_play_next)) },
                                onClick = { menu = false; onPlayNext() },
                            )
                        }
                        if (onAddToQueue != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.row_add_to_queue)) },
                                onClick = { menu = false; onAddToQueue() },
                            )
                        }
                        // Out of the list, not off the phone: the file stays where it is, and the bar
                        // under the header offers it back straight away.
                        if (onRemoveFromLibrary != null) {
                            DropdownMenuItem(
                                text = { Text("Remove from library") },
                                onClick = { menu = false; onRemoveFromLibrary() },
                            )
                        }

                        if (onSelect != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_select)) },
                                onClick = { menu = false; onSelect() },
                            )
                        }
                        if (onSetRingtone != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.row_set_ringtone)) },
                                onClick = { menu = false; onSetRingtone() },
                            )
                        }
                    }
                }
            }
        }
        Hairline()
    }
}

/**
 * The reference's view transition: the content fades in from nine pixels below, over 280ms.
 *
 * 0.2.281 has exactly this on every view change - `@keyframes viewIn{from{opacity:0;transform:
 * translateY(9px)}to{opacity:1;transform:none}}`, at .42s, cut to .28s by familiar.css - and the
 * owner asked for the transitions in the same sentence as the layout. It is what makes a tab
 * change read as arriving somewhere rather than as the list being replaced.
 *
 * [key] is what the change is: a new value re-runs the animation. Reduce motion turns it off
 * entirely, which the settings screen already offers.
 */
@Composable
fun EnterOnChange(
    key: Any,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val progress = remember(key) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(key) {
        if (!reduceMotion) {
            progress.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
        }
    }
    Box(
        modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 9.dp.toPx()
        },
    ) {
        content()
    }
}

/**
 * PlayerBar: the bar that floats above the tab strip on every screen that carries it.
 *
 * 0.2.281's own bar, from app.css and familiar.css: .playerbar is 12px in from each side, 58 tall,
 * radius 14, a glass surface with a 1px line, and its progress is a 2px rule inside the bar that
 * starts where the cover ends rather than running under the whole width. The cover is 42 with a
 * 9 corner and a 1px inset ring; the title is 13.5 and the artist 11.5.
 *
 * It floats rather than sitting flush because that is what the reference does: a bar that spans
 * the screen edge to edge reads as part of the phone's chrome, and the old app's does not.
 */

/**
 * The transport glyphs, drawn rather than borrowed.
 *
 * The Material set is angular: pointed arrowheads, square bar ends, straight diagonals on the
 * shuffle. His reference is round throughout - flowing curved arrows with round caps, a looped
 * repeat with rounded corners, triangles with rounded points beside a rounded bar, and pause bars
 * with fully rounded ends. Drawn here so the caps, joins and points are ours to round, at the
 * reference's lighter weight.
 */
enum class TransportGlyph { Shuffle, Previous, Play, Pause, Next, Repeat, RepeatOne }

@Composable
fun TransportIcon(glyph: TransportGlyph, tint: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        val cap = StrokeCap.Round
        val join = StrokeJoin.Round
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color = tint,
            start = Offset(x1 * w, y1 * h),
            end = Offset(x2 * w, y2 * h),
            strokeWidth = stroke,
            cap = cap,
        )
        when (glyph) {
            TransportGlyph.Shuffle -> {
                // Two flowing arrows crossing: a curve up and a curve down, each with a round
                // arrowhead, rather than the two straight diagonals Material draws.
                val up = Path().apply {
                    moveTo(0.16f * w, 0.72f * h)
                    cubicTo(0.34f * w, 0.72f * h, 0.40f * w, 0.30f * h, 0.60f * w, 0.30f * h)
                    lineTo(0.80f * w, 0.30f * h)
                }
                val down = Path().apply {
                    moveTo(0.16f * w, 0.30f * h)
                    cubicTo(0.34f * w, 0.30f * h, 0.40f * w, 0.72f * h, 0.60f * w, 0.72f * h)
                    lineTo(0.80f * w, 0.72f * h)
                }
                for (path in listOf(up, down)) {
                    drawPath(path, tint, style = Stroke(width = stroke, cap = cap, join = join))
                }
                for (y in listOf(0.30f, 0.72f)) {
                    val head = Path().apply {
                        moveTo(0.70f * w, (y - 0.13f) * h)
                        lineTo(0.84f * w, y * h)
                        lineTo(0.70f * w, (y + 0.13f) * h)
                    }
                    drawPath(head, tint, style = Stroke(width = stroke, cap = cap, join = join))
                }
            }
            TransportGlyph.Previous, TransportGlyph.Next -> {
                val mirror = glyph == TransportGlyph.Next
                val barX = if (mirror) 0.80f else 0.20f
                val tipX = if (mirror) 0.74f else 0.26f
                val backX = if (mirror) 0.30f else 0.70f
                line(barX, 0.24f, barX, 0.76f)
                val triangle = Path().apply {
                    moveTo(backX * w, 0.22f * h)
                    lineTo(tipX * w, 0.50f * h)
                    lineTo(backX * w, 0.78f * h)
                    close()
                }
                // Filled, then stroked with a round join: the fill gives the reference's solid
                // triangle and the stroke rounds its points instead of leaving them sharp.
                drawPath(triangle, tint, style = Fill)
                drawPath(triangle, tint, style = Stroke(width = stroke * 1.6f, cap = cap, join = join))
            }
            TransportGlyph.Play -> {
                val triangle = Path().apply {
                    moveTo(0.32f * w, 0.22f * h)
                    lineTo(0.78f * w, 0.50f * h)
                    lineTo(0.32f * w, 0.78f * h)
                    close()
                }
                drawPath(triangle, tint, style = Fill)
                drawPath(triangle, tint, style = Stroke(width = stroke * 1.6f, cap = cap, join = join))
            }
            TransportGlyph.Pause -> {
                val barW = w * 0.155f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(0.28f * w, 0.22f * h),
                    size = Size(barW, 0.56f * h),
                    cornerRadius = CornerRadius(barW / 2f),
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(0.565f * w, 0.22f * h),
                    size = Size(barW, 0.56f * h),
                    cornerRadius = CornerRadius(barW / 2f),
                )
            }
            TransportGlyph.Repeat, TransportGlyph.RepeatOne -> {
                val loop = Path().apply {
                    moveTo(0.30f * w, 0.30f * h)
                    lineTo(0.70f * w, 0.30f * h)
                    cubicTo(0.84f * w, 0.30f * h, 0.84f * w, 0.50f * h, 0.70f * w, 0.50f * h)
                    lineTo(0.30f * w, 0.50f * h)
                    cubicTo(0.16f * w, 0.50f * h, 0.16f * w, 0.70f * h, 0.30f * w, 0.70f * h)
                    lineTo(0.70f * w, 0.70f * h)
                }
                drawPath(loop, tint, style = Stroke(width = stroke, cap = cap, join = join))
                val head = Path().apply {
                    moveTo(0.62f * w, 0.20f * h)
                    lineTo(0.78f * w, 0.30f * h)
                    lineTo(0.62f * w, 0.40f * h)
                }
                drawPath(head, tint, style = Stroke(width = stroke, cap = cap, join = join))
                if (glyph == TransportGlyph.RepeatOne) {
                    // A small rounded 1 in the middle of the loop.
                    line(0.48f * w, 0.36f * h, 0.52f * w, 0.32f * h)
                    line(0.52f * w, 0.32f * h, 0.52f * w, 0.44f * h)
                }
            }
        }
    }
}


/**
 * Play and pause as one shape that changes rather than two glyphs that swap.
 *
 * The triangle is split into two halves that are each a four-point polygon; playing turns those
 * two halves into the two bars of the pause, and pausing runs it back. Shared geometry, so the
 * change reads as the shape moving rather than as one icon flickering into another - which is
 * what a cross-fade of two glyphs looks like at this size. 220ms on the standard curve, no
 * bounce, as his reference does.
 */
@Composable
fun PlayPauseGlyph(
    playing: Boolean,
    tint: Color,
    size: Dp = 30.dp,
    /**
     * The shape at a fixed point between the two states, for a frame test that has to prove the
     * middle. Null in the app: the animation drives the same value.
     */
    progressOverride: Float? = null,
) {
    val animated by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "playPause",
    )
    val progress = progressOverride ?: animated
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = progress
        fun mix(a: Float, b: Float) = a + (b - a) * t

        val left = 0.26f * w
        val top = 0.18f * h
        val bottom = 0.82f * h
        val tip = 0.80f * w
        val mid = 0.50f * h

        val barW = 0.155f * w
        val gap = barW
        val totalW = barW * 2f + gap
        val startX = (w - totalW) / 2f
        val barTop = 0.20f * h
        val barBottom = 0.80f * h

        // The glyph is drawn as two halves that each become one of the pause bars, and the split
        // between them sits at the triangle's own mid-point, not at its tip. Split at the tip,
        // the halves were 0.48w and nothing at all: the left one shrank for the whole 220ms while
        // the right one grew out of a line, so the frame at the halfway point was a fat half
        // beside a sliver - lopsided enough to read as a glitch rather than as a transition.
        // Split at the middle, both halves start 0.24w wide, both end barW wide, and both travel
        // the same distance in the same direction, so halfway is two equal tapered quads meeting
        // at the centre. The ends are unchanged: the two halves still meet on the triangle's own
        // edges at t=0 and on the two bars at t=1.
        val splitX = (left + tip) / 2f
        val splitTop = (top + mid) / 2f
        val splitBottom = (bottom + mid) / 2f

        val leftHalf = Path().apply {
            moveTo(mix(left, startX), mix(top, barTop))
            lineTo(mix(splitX, startX + barW), mix(splitTop, barTop))
            lineTo(mix(splitX, startX + barW), mix(splitBottom, barBottom))
            lineTo(mix(left, startX), mix(bottom, barBottom))
            close()
        }
        val rightHalf = Path().apply {
            moveTo(mix(splitX, startX + barW + gap), mix(splitTop, barTop))
            lineTo(mix(tip, startX + totalW), mix(mid, barTop))
            lineTo(mix(tip, startX + totalW), mix(mid, barBottom))
            lineTo(mix(splitX, startX + barW + gap), mix(splitBottom, barBottom))
            close()
        }
        for (shape in listOf(leftHalf, rightHalf)) {
            drawPath(shape, tint, style = Fill)
            drawPath(
                shape,
                tint,
                style = Stroke(width = w * 0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** The four places the app has, as the old app's bottom bar has them. */
enum class NavDestination { LIBRARY, SEARCH, FAVOURITES, SETTINGS }

/** What each destination is called. */
val NavDestination.label: String
    get() = when (this) {
        NavDestination.LIBRARY -> "Library"
        NavDestination.SEARCH -> "Search"
        NavDestination.FAVOURITES -> "Favourites"
        NavDestination.SETTINGS -> "Settings"
    }

/**
 * The bottom bar: four destinations, icon over label, the active one in the accent.
 *
 * Glass, with its top corners rounded, because it is a surface over the list rather than a piece
 * of the phone's chrome - and the mini bar floats directly above it, so the two read as one stack
 * at the bottom of every screen. It was the single biggest thing the old app had and this one did
 * not: without it every screen reads as a page with nowhere to go.
 */
@Composable
fun VenxBottomNav(selected: NavDestination, onSelect: (NavDestination) -> Unit) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp), strength = 0.20f, opacity = 0.84f)
            .padding(top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (destination in NavDestination.entries) {
            val active = destination == selected
            val tint = if (active) c.accent else c.textMuted
            Column(
                Modifier
                    .weight(1f)
                    .clickable { onSelect(destination) }
                    .padding(vertical = 4.dp)
                    // "Settings tab", not "Settings": the library's header has its own Settings
                    // button, and two nodes with one name is a screen reader with a choice and a
                    // test with an ambiguity. The bar's items are destinations, so they say so.
                    .semantics { contentDescription = destination.label + " tab" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = destination.icon(),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(23.dp),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = destination.label,
                    style = Venx.type.micro.copy(fontSize = 10.sp, letterSpacing = 0.sp),
                    color = tint,
                )
            }
        }
    }
}

private fun NavDestination.icon(): ImageVector = when (this) {
    NavDestination.LIBRARY -> Icons.Rounded.LibraryMusic
    NavDestination.SEARCH -> Icons.Rounded.Search
    NavDestination.FAVOURITES -> Icons.Rounded.Favorite
    NavDestination.SETTINGS -> Icons.Rounded.Settings
}

/**
 * The app's glass.
 *
 * A pane, not a panel. The difference a person sees is that what is behind it keeps showing
 * through - the list keeps moving under the bar instead of being cut off by a slab - with the
 * song's own colour in the glass and a hairline of white along the top edge where the light
 * catches it. The colour is the accent, so the glass changes with the cover the way the rest of
 * the app now does, and the duotone base is still underneath it.
 *
 * The alpha is high enough that the words on it stay readable over a bright sleeve: glass that
 * cannot be read through is a worse trade than glass that is a little less clear.
 */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(VenxRadius.md),
    strength: Float = 0.34f,
    opacity: Float = 0.62f,
): Modifier {
    val c = Venx.colors
    val tint = c.accent
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    c.surface.copy(alpha = (opacity + 0.10f).coerceAtMost(1f))
                        .compositeOver(tint.copy(alpha = strength)),
                    c.surface.copy(alpha = opacity).compositeOver(tint.copy(alpha = strength * 0.55f)),
                ),
            ),
        )
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.03f)),
            ),
            shape = shape,
        )
}

@Composable
fun PlayerBar(
    track: Track,
    playing: Boolean,
    progress: Float,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(shape),
        ) {
            Box(Modifier.fillMaxWidth().height(58.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        // The bar opens the player, and says so: a control whose whole surface is
                        // a tap needs a name for a screen reader, and a name is also what lets a
                        // test reach the bar itself instead of guessing which of the screen's
                        // copies of a title it wants.
                        .semantics { contentDescription = "Open the player" }
                        .clickable(onClick = onOpen)
                        .padding(start = 7.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(track = track, size = 42.dp, corner = 9.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            track.title,
                            style = t.bodyStrong.copy(fontSize = 13.5.sp, lineHeight = 17.sp),
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            track.artist ?: "Unknown artist",
                            style = t.caption.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                            color = c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onPlayPause, modifier = Modifier.size(44.dp)) {
                        // The same drawn glyph as the player's, so the one state change reads the
                        // same wherever it is toggled.
                        Box(Modifier.semantics { contentDescription = if (playing) "Pause" else "Play" }) {
                            PlayPauseGlyph(playing = playing, tint = c.text, size = 22.dp)
                        }
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = c.text, modifier = Modifier.size(24.dp))
                    }
                }
                // .pb-progress: from the cover's right edge to the bar's right edge, 2px, and the
                // accent fills it. Not across the whole width, because the cover is not part of
                // the song's length.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 59.dp)
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(2.dp)
                            .background(c.accent),
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerSeekSurface(
    style: SeekStyle = SeekStyle.Bar,
    progress: Float,
    elapsed: String,
    total: String,
    enabled: Boolean = true,
    onSeek: (Float) -> Unit = {},
) {
    SeekLine(style, progress, elapsed, total, enabled, onSeek)
}

/** SeekLine: tap to seek, drag to scrub. The elapsed and total times sit under it. */
@Composable
fun SeekLine(
    style: SeekStyle = SeekStyle.Bar,
    progress: Float,
    elapsed: String,
    total: String,
    enabled: Boolean = true,
    onSeek: (Float) -> Unit = {},
) {
    val c = Venx.colors
    val fraction = progress.coerceIn(0f, 1f)
    val fill = if (enabled) c.accent else c.textFaint
    var widthPx by remember { mutableStateOf(1f) }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                // A handle for the instrumentation test that captures the seek frame. Inert in
                // the app; the surface below is a raw pointerInput with no semantics of its own,
                // so without this a test can only find it by guessing at pixel coordinates.
                .testTag("seek-line")
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, widthPx) {
                    if (enabled) {
                        detectTapGestures { offset ->
                            onSeek((offset.x / widthPx).coerceIn(0f, 1f))
                        }
                    }
                }
                .pointerInput(enabled, widthPx) {
                    if (enabled) {
                        detectHorizontalDragGestures { change, _ ->
                            onSeek((change.position.x / widthPx).coerceIn(0f, 1f))
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // One band, five shapes: the style decides what is drawn here and nothing else, so
            // the drag above and the times below are shared by every one of them.
            SeekBand(
                style = style,
                fraction = fraction,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(elapsed, style = Venx.type.caption, color = c.textMuted)
            Spacer(Modifier.weight(1f))
            Text(total, style = Venx.type.caption, color = c.textMuted)
        }
    }
}

@Composable
fun TransportControls(
    playing: Boolean,
    enabled: Boolean = true,
    /** Non-null draws the ring style's progress circle around the play button. */
    ringProgress: Float? = null,
    /** Whether the queue is playing in a shuffled order, shown on the shuffle control. */
    shuffle: Boolean = false,
    /** What happens at the end of the queue, shown on the repeat control. */
    repeat: com.venx.player.model.RepeatMode = com.venx.player.model.RepeatMode.OFF,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffle: () -> Unit = {},
    onRepeat: () -> Unit = {},
) {
    val c = Venx.colors
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Five controls at fixed positions, as the old app has them: shuffle and repeat are the
        // two modes a person reaches for while a song plays, and a player that hid them one
        // screen away was the wrong shape. The play button stays the largest thing in the row.
        //
        // The two mode controls hold the ends and take whatever the skips and the play button
        // leave, so the row is exactly five controls wide inside whatever width it is given.
        // They used to be fixed 48dp boxes spread with SpaceEvenly inside a parent the width of
        // the artwork - and the artwork shrinks when the song pauses. The row was then measured
        // into a box narrower than its own five controls: the last one was squeezed to nothing
        // and the other four slid sideways, so repeat disappeared on pause and the whole row
        // jumped on every toggle. The row's width belongs to the row, and every control is
        // present in both states.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            IconButton(onClick = onShuffle, modifier = Modifier.size(VenxSize.transportMode)) {
                Box(Modifier.semantics {
                    contentDescription = if (shuffle) "Shuffle on" else "Shuffle off"
                }) {
                    TransportIcon(
                        glyph = TransportGlyph.Shuffle,
                        tint = if (shuffle) c.accent else c.textMuted,
                        size = 23.dp,
                    )
                }
            }
        }
        IconButton(onClick = onPrevious, modifier = Modifier.size(VenxSize.transportSkip)) {
            Box(Modifier.semantics { contentDescription = "Previous" }) {
                TransportIcon(glyph = TransportGlyph.Previous, tint = c.text, size = 26.dp)
            }
        }
        // A plain icon, the same weight as the four beside it: the reference's transport is
        // five white glyphs on the sleeve's wash, with no filled disc under the middle one. The
        // disc was the loudest thing on the screen and it was competing with the artwork.
        val button: @Composable () -> Unit = {
            Box(
                Modifier
                    .size(VenxSize.playLarge)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.semantics { contentDescription = if (playing) "Pause" else "Play" }) {
                    PlayPauseGlyph(
                        playing = playing,
                        tint = if (enabled) c.text else c.textFaint,
                        size = 30.dp,
                    )
                }
            }
        }
        if (ringProgress != null) {
            // The ring is the sixth style and the only one off the band: it wraps the play
            // button, with room left around it so the circle never touches the button's edge.
            SeekRing(progress = ringProgress, diameter = VenxSize.playLarge + 20.dp, enabled = enabled) {
                button()
            }
        } else {
            button()
        }
        IconButton(onClick = onNext, modifier = Modifier.size(VenxSize.transportSkip)) {
            Box(Modifier.semantics { contentDescription = "Next" }) {
                TransportIcon(glyph = TransportGlyph.Next, tint = c.text, size = 26.dp)
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            IconButton(onClick = onRepeat, modifier = Modifier.size(VenxSize.transportMode)) {
                Box(Modifier.semantics {
                    // Named like the shuffle control beside it: a screen reader gets the mode
                    // rather than "button", and a frame test can find this control in both
                    // playback states instead of counting glyphs in a picture.
                    contentDescription = when (repeat) {
                        com.venx.player.model.RepeatMode.ONE -> "Repeat one"
                        com.venx.player.model.RepeatMode.ALL -> "Repeat all"
                        else -> "Repeat off"
                    }
                }) {
                    TransportIcon(
                        glyph = when (repeat) {
                            com.venx.player.model.RepeatMode.ONE -> TransportGlyph.RepeatOne
                            else -> TransportGlyph.Repeat
                        },
                        tint = if (repeat == com.venx.player.model.RepeatMode.OFF) c.textMuted else c.accent,
                        size = 23.dp,
                    )
                }
            }
        }
    }
}

/** EmptyState: icon, one sentence, one action. Never a blank screen. */
@Composable
fun EmptyState(
    icon: ImageVector,
    headline: String,
    sentence: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val c = Venx.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(VenxRadius.lg))
                .background(c.surface2)
                .border(1.dp, c.line, RoundedCornerShape(VenxRadius.lg)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(headline, style = Venx.type.title, color = c.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            sentence,
            style = Venx.type.body,
            color = c.textMuted,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null) {
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(VenxRadius.pill))
                    .border(1.dp, c.lineStrong, RoundedCornerShape(VenxRadius.pill))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            ) {
                Text(actionLabel, style = Venx.type.bodyStrong, color = c.text)
            }
        }
    }
}

/** ErrorState: code in micro, sentence in body, one action. Retry only when retryable. */
@Composable
fun ErrorState(
    code: String,
    sentence: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val c = Venx.colors
    val shape = RoundedCornerShape(VenxRadius.md)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = c.danger, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(code, style = Venx.type.micro, color = c.danger)
        }
        Spacer(Modifier.height(8.dp))
        Text(sentence, style = Venx.type.body, color = c.text)
        if (actionLabel != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp),
            ) {
                Text(actionLabel, style = Venx.type.bodyStrong, color = c.accent)
            }
        }
    }
}

/** ScanProgress: counts, not a spinner. */
@Composable
fun ScanProgress(found: Int) {
    val c = Venx.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scanning your device", style = Venx.type.bodyStrong, color = c.text)
            Spacer(Modifier.weight(1f))
            Text("$found found", style = Venx.type.caption, color = c.textMuted)
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(VenxRadius.pill))
                .background(c.surface3),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.42f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(VenxRadius.pill))
                    .background(c.accent),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("This can take a moment on a large library.", style = Venx.type.caption, color = c.textFaint)
    }
}

@Composable
fun SkeletonRow(widthFraction: Float) {
    val c = Venx.colors
    Row(
        Modifier.fillMaxWidth().height(VenxSize.rowHeight).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(VenxRadius.art)).background(c.surface2))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Box(
                Modifier
                    .fillMaxWidth(widthFraction)
                    .height(12.dp)
                    .clip(RoundedCornerShape(VenxRadius.pill))
                    .background(c.surface2),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth(widthFraction * 0.55f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(VenxRadius.pill))
                    .background(c.surface3),
            )
        }
    }
}

/**
 * SearchField: idle, focused, with a query, and with a way back to no query.
 *
 * It holds no state of its own - the query lives in the session, which is where the search runs -
 * so the field cannot disagree with the list underneath it. There is no debounce: the index is
 * built when the library is scanned, and a search over ten thousand rows is a millisecond.
 */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester? = null,
    placeholder: String = "Search your library",
) {
    val c = Venx.colors
    val shape = RoundedCornerShape(VenxRadius.pill)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(44.dp)
            .glass(shape, strength = 0.10f, opacity = 0.52f)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = c.textFaint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = Venx.type.body.copy(color = c.text),
            cursorBrush = SolidColor(c.text),
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, style = Venx.type.body, color = c.textFaint)
                }
                inner()
            },
        )
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Clear the search",
                tint = c.textFaint,
                modifier = Modifier.size(18.dp).clickable { onValueChange("") },
            )
        }
    }
}

/** A labelled fact row, used on the permission screens to say what access is and is not used for. */
@Composable
fun FactRow(icon: ImageVector, label: String, value: String) {
    val c = Venx.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = Venx.type.micro, color = c.textFaint)
            Spacer(Modifier.height(3.dp))
            Text(value, style = Venx.type.body, color = c.text)
        }
    }
}
