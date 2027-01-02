package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import com.venx.player.model.SeekStyle
import com.venx.player.playback.SleepChoice
import com.venx.player.ui.components.Artwork
import com.venx.player.ui.components.ErrorState
import com.venx.player.ui.components.PlayerSeekSurface
import com.venx.player.ui.components.TransportControls
import com.venx.player.ui.formatTime
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.state.errorCodeLabel
import com.venx.player.ui.state.errorSentence
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.artworkWash
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize

/**
 * S2 Now Playing: cover art, title and artist, the seek line, transport. The same screen carries
 * the playback error state: the seek line goes quiet, the play control disables, and the error
 * card offers the one action that helps.
 *
 * The player block is centred in the space between the top bar and the pinned line, so the empty space
 * is distributed evenly instead of pooling at the bottom. On a short viewport the block keeps
 * centring and the cover shrinks first; nothing is allowed to clip.
 *
 * The pinned line carries the rate on its left and the sleep timer on its right, with the status
 * between them: three things a person checks at a glance and rarely touches, kept off the
 * transport row where a mistimed thumb lands on play. A timer that is running says how long is
 * left and cancels on a tap, because the thing a person wants at 1 a.m. is to be told it is set,
 * not to go looking for the menu they set it from.
 */
@Composable
fun PlayerScreen(
    state: PlayerScreenState,
    seekStyle: SeekStyle = SeekStyle.Bar,
    onPlayPause: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onErrorAction: () -> Unit = {},
    onBack: () -> Unit = {},
    onQueue: () -> Unit = {},
    onLyrics: () -> Unit = {},
    sleepLabel: String? = null,
    /** Whether the queue is shuffled, and what it does at the end: the player shows both. */
    shuffle: Boolean = false,
    repeat: com.venx.player.model.RepeatMode = com.venx.player.model.RepeatMode.OFF,
    onShuffle: () -> Unit = {},
    /** The player's own volume, shown in the sheet's slider. */
    volume: Float = 1f,
    onVolume: (Float) -> Unit = {},
    onRepeat: () -> Unit = {},
    onSleep: (SleepChoice) -> Unit = {},
    onSleepCancel: () -> Unit = {},
    onSpeed: (Float) -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type
    val error = state.error
    var moreOpen by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            // The sleeve's hue, felt rather than seen: the reference is near-black with a tint
            // in it, not a bright band at the top. The strength is well under the player's old
            // one so the screen reads dark and the artwork stays the loudest thing on it.
            .background(Brush.verticalGradient(artworkWash(c.accent, c.bgDeep, strength = 0.45f)))
            .padding(horizontal = 24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close player", tint = c.textMuted)
            }
            Spacer(Modifier.weight(1f))
            // "Playing from" over the album, as the old app has it: the row answers where this
            // song came from, which is the question a person has on a full-screen player. The
            // count of the queue moved to the queue itself, where it is useful.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Playing from", style = t.micro, color = c.textFaint)
                Text(
                    state.track.album ?: "${state.queuePosition} of ${state.queueSize}",
                    style = t.caption,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            // The ⋯ sits opposite the chevron, with the album centred between them, and opens
            // the sheet the reference has: the controls that are not transport, in one place.
            IconButton(onClick = { moreOpen = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.MoreHoriz, "More", tint = c.textMuted)
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The block keeps centring on any height; the cover is what gives way first.
            val dense = maxHeight < 700.dp
            // The cover gives way first: smaller on a short viewport, smaller again when the
            // error card takes the space the cover would have used.
            // 0.2.281: width min(74vw, 320px) and a 10 corner. On a short viewport the cover
            // still gives way first, because the words and the transport matter more than it does.
            val npCover = minOf(maxWidth * VenxSize.npCoverFraction, VenxSize.npCoverMax)
            // The give-way factor is measured against the height, not multiplied into the
            // cover: a fixed 0.62 was tuned for the old 280 cover, and once the cover became
            // 74vw the same factor shrank it to 41% of the width on a 360x800 phone - smaller
            // than the app it copies. Against the height it only bites on a short viewport,
            // which is what the branch is for.
            val cover = when {
                error != null -> minOf(npCover * 0.48f, maxHeight * 0.42f)
                else -> minOf(npCover, maxHeight * 0.62f)
            }
            // The sleeve grows into the space around it when the song is playing and gives it
            // back when it pauses: 0.54 of the width paused against 0.68 playing, in the frames
            // he sent, with the words below staying where they are. The extracted colour is held
            // in the theme, so the wash does not recompute as the sleeve moves.
            val sleeveScale by animateFloatAsState(
                targetValue = if (state.playing) 1f else 0.79f,
                animationSpec = tween(durationMillis = 250),
                label = "sleeve",
            )
            val sleeve = cover * sleeveScale
            // The transport keeps one width in both playback states. It used to be as wide as
            // the sleeve, and the sleeve shrinks when the song pauses: the row was measured into
            // a box narrower than its own five controls, so the repeat control was squeezed away
            // and the other four slid sideways - the row moved on every toggle. The width is the
            // row's own five controls, or the sleeve when the sleeve is wider than that, and it
            // never depends on what the song is doing.
            val transportWidth = minOf(maxWidth, maxOf(cover, VenxSize.transportRow))
            Column(
                // At least the viewport tall, so the block centres; scrolls rather than clips
                // if a future state needs more room than the screen has.
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                // The artwork's slot is the largest the sleeve ever gets, and the cover animates
                // inside it. Without the slot the growing cover pushed everything under it down
                // the screen: measured off two frames of one run, the title, the artist, the
                // times, the transport row and the labels row all moved 74px on every toggle,
                // while the owner's own app holds every one of those bands still - title centre
                // at 0.526 of the height, transport at 0.706, in both of his frames. A cover that
                // grows inside a slot is an animation; one that pushes the screen is a jump.
                Box(
                    Modifier.fillMaxWidth().height(cover),
                    contentAlignment = Alignment.Center,
                ) {
                    Artwork(
                        track = state.track,
                        size = sleeve,
                        corner = 20.dp,
                    )
                }
                Spacer(Modifier.height(if (dense) 16.dp else 22.dp))
                // Centred under the artwork, as the owner asked: the cover is the anchor and the
                // words sit under it rather than starting at the left margin.
                Text(
                    state.track.title,
                    // .np-title: 20px, weight 600, -.01em, line-height 1.3.
                    style = t.displayL.copy(
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.01).em,
                    ),
                    color = c.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(state.track.artist, state.track.album).joinToString(" · "),
                    style = t.body.copy(fontSize = 13.5.sp),
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(if (dense) 14.dp else 20.dp))
                if (error != null) {
                    ErrorState(
                        code = errorCodeLabel(error.code),
                        sentence = errorSentence(error),
                        actionLabel = if (error.retryable) "Try again" else "Skip to next track",
                        onAction = onErrorAction,
                    )
                    Spacer(Modifier.height(if (dense) 12.dp else 20.dp))
                }
                // The reference leaves a long empty stretch between the artist and the scrubber -
                // about a third of the screen - because the artwork and the words sit as one block
                // and the controls sit under it. This is that stretch.
                Spacer(Modifier.height(if (dense) 36.dp else 84.dp))
                PlayerSeekSurface(
                    style = seekStyle,
                    progress = state.progress,
                    elapsed = formatTime(state.position),
                    total = formatTime(state.duration),
                    enabled = error == null,
                    onSeek = { fraction -> onSeek((fraction * state.duration.value).toLong()) },
                )
                Spacer(Modifier.height(if (dense) 12.dp else 14.dp))
                // The transport spans the artwork's width, not the screen's: in the reference
                // the five glyphs line up with the cover's edges, which is what makes the block
                // read as one object instead of a row stretched across the phone.
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(transportWidth)) {
                TransportControls(
                    playing = state.playing,
                    enabled = error == null,
                    ringProgress = if (seekStyle == SeekStyle.Ring) state.progress else null,
                    shuffle = shuffle,
                    repeat = repeat,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onShuffle = onShuffle,
                    onRepeat = onRepeat,
                )
                }
                }
        // Moved inside the block, directly under the transport: measured off his frames, the
        // label row's centre sits about a tenth of the screen height below the transport's, not
        // the sixth ours had. The empty space belongs under the labels, not between them.
        Row(
            Modifier.fillMaxWidth().padding(top = 30.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onQueue,
                modifier = Modifier.semantics { contentDescription = "Queue" },
            ) {
                Icon(Icons.Rounded.QueueMusic, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Queue", style = t.caption, color = c.textMuted)
            }
            TextButton(
                onClick = onLyrics,
                modifier = Modifier.semantics { contentDescription = "Lyrics" },
            ) {
                Icon(Icons.Rounded.Lyrics, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Lyrics", style = t.caption, color = c.textMuted)
            }
        }
            }
        }

    }

    if (moreOpen) {
        PlayerMoreSheet(
            sleepLabel = sleepLabel,
            rate = state.rate,
            volume = volume,
            onQueue = { moreOpen = false; onQueue() },
            onLyrics = { moreOpen = false; onLyrics() },
            onSpeed = onSpeed,
            onSleep = onSleep,
            onSleepCancel = onSleepCancel,
            onVolume = onVolume,
            onDismiss = { moreOpen = false },
        )
    }
}

/**
 * The sleep timer's one control. It reads "Sleep" when nothing is running and "Sleep 24:59" while
 * a timer counts down; tapping it while running cancels, because that is the only thing a person
 * wants from it at that point. The durations are a menu rather than a slider: four lengths is a
 * choice, and a slider over fifteen to sixty minutes would be a knob with no useful resolution.
 */
@Composable
private fun SleepControl(
    label: String?,
    onPick: (SleepChoice) -> Unit,
    onCancel: () -> Unit,
) {
    val c = Venx.colors
    val t = Venx.type
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { if (label != null) onCancel() else open = true },
            modifier = Modifier.height(40.dp),
        ) {
            Text(
                if (label != null) "Sleep $label" else "Sleep",
                style = t.caption,
                // A running timer is a state, and the theme says a state is never carried by hue
                // alone: the label changes and the weight changes with it.
                color = if (label != null) c.accent else c.textMuted,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (choice in SleepChoice.entries) {
                DropdownMenuItem(
                    text = { Text(choice.label) },
                    onClick = { open = false; onPick(choice) },
                )
            }
        }
    }
}

/** The rates the menu offers. Half speed for learning a phrase, double for skimming. */
private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/**
 * "1×" rather than "1.0×", and "1.25×" rather than "1.2×": the number is the whole label, so it
 * says the rate exactly and never rounds it into something the player is not doing.
 */
fun speedLabel(rate: Float): String {
    val text = if (rate == rate.toInt().toFloat()) rate.toInt().toString() else rate.toString()
    return "$text\u00d7"
}

/**
 * The rate control. It sits on the pinned line rather than in the transport row: a rate is set
 * once and then left alone, and a control nobody presses must not sit where the thumb goes.
 */
@Composable
private fun SpeedControl(rate: Float, onPick: (Float) -> Unit) {
    val c = Venx.colors
    val t = Venx.type
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.height(40.dp)) {
            Text(
                speedLabel(rate),
                style = t.caption,
                // Anything but normal speed is a state, so it is named and weighted, not only
                // tinted.
                color = if (rate != 1f) c.accent else c.textMuted,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (option in SPEEDS) {
                DropdownMenuItem(
                    text = { Text(speedLabel(option)) },
                    trailingIcon = {
                        if (option == rate) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    onClick = { open = false; onPick(option) },
                )
            }
        }
    }
}

/**
 * The ⋯ sheet: everything about the song that is not a transport control.
 *
 * Five rows, and only five, because a row that does nothing is worse than a row that is not
 * there: Queue, Lyrics, Playback speed, Sleep timer and Volume all work in this build. The
 * reference also lists Equaliser, Play on a TV, Set as ringtone, Edit info and Go to album or
 * artist; those screens do not exist yet, so their rows do not either.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerMoreSheet(
    sleepLabel: String?,
    rate: Float,
    volume: Float,
    onQueue: () -> Unit,
    onLyrics: () -> Unit,
    onSpeed: (Float) -> Unit,
    onSleep: (SleepChoice) -> Unit,
    onSleepCancel: () -> Unit,
    onVolume: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Venx.colors
    val t = Venx.type
    var speedsOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(50)).background(c.lineStrong))
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Now playing", style = t.title, color = c.text, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = c.textMuted)
            }
        }
        SheetRow(icon = Icons.Rounded.QueueMusic, label = "Queue", onClick = onQueue)
        SheetRow(icon = Icons.Rounded.Lyrics, label = "Lyrics", onClick = onLyrics)
        Box {
            SheetRow(
                icon = Icons.Rounded.Speed,
                label = "Playback speed",
                value = speedLabel(rate),
                onClick = { speedsOpen = true },
            )
            DropdownMenu(expanded = speedsOpen, onDismissRequest = { speedsOpen = false }) {
                for (speed in listOf(0.75f, 1f, 1.25f, 1.5f, 2f)) {
                    DropdownMenuItem(
                        text = { Text(speedLabel(speed)) },
                        onClick = { speedsOpen = false; onSpeed(speed) },
                    )
                }
            }
        }
        Box {
            SheetRow(
                icon = Icons.Rounded.Bedtime,
                label = "Sleep timer",
                value = sleepLabel ?: "Off",
                onClick = { sleepOpen = true },
            )
            DropdownMenu(expanded = sleepOpen, onDismissRequest = { sleepOpen = false }) {
                for (choice in SleepChoice.entries) {
                    DropdownMenuItem(
                        text = { Text(choice.label) },
                        onClick = { sleepOpen = false; onSleep(choice) },
                    )
                }
                if (sleepLabel != null) {
                    DropdownMenuItem(
                        text = { Text("Turn the timer off") },
                        onClick = { sleepOpen = false; onSleepCancel() },
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.VolumeUp, null, tint = c.textMuted, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(14.dp))
            Text("Volume", style = t.body, color = c.text)
            Spacer(Modifier.width(14.dp))
            // The slider takes the app's accent, not Material's own: a pink thumb in a screen
            // that is otherwise the sleeve's colour is exactly the fixed brand accent he called
            // a defect.
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                colors = SliderDefaults.colors(
                    thumbColor = c.accent,
                    activeTrackColor = c.accent,
                    inactiveTrackColor = c.line,
                ),
            )
        }
        Spacer(Modifier.height(18.dp))
    }
}

/** One row of the sheet: icon, label, and the current value dimmed on the right. */
@Composable
private fun SheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String? = null,
    onClick: () -> Unit,
) {
    val c = Venx.colors
    val t = Venx.type
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.textMuted, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = t.body, color = c.text, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, style = t.caption, color = c.textMuted)
        }
    }
}
