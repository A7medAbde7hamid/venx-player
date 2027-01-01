package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.components.glass
import com.venx.player.lyrics.fetch.MAX_LYRICS_OFFSET_MS
import com.venx.player.lyrics.fetch.LYRICS_OFFSET_STEP_MS
import com.venx.player.lyrics.currentLineIndex
import com.venx.player.lyrics.LyricsLookup
import com.venx.player.ui.state.LyricsUiState
import com.venx.player.ui.theme.Venx

/**
 * S5 Lyrics: the words for the track that is playing, read from the file beside it.
 *
 * Local files only. There is no provider, no download and no network in this screen's path, so
 * what it can show is exactly what is on the device - and when there is nothing there it says so
 * in words rather than showing an empty box, because a person who opens lyrics and sees a blank
 * screen cannot tell "this song has none" from "the app is broken".
 *
 * A timed file follows playback: the current line is the accent colour, the rest are muted, and
 * the list keeps the current line in view. An untimed file shows every line at the same weight
 * and does not pretend to know where the singer is.
 */
/**
 * How far this song's lyrics are out, and the two taps that fix it.
 *
 * It sits with the words rather than in settings, because a person who notices the problem is
 * looking at the words at the time. Quiet when nobody has touched it: the value is there to be
 * read, and the reset only appears once there is something to reset - so a nudge that went the
 * wrong way is one tap from gone, and a person can see that the value is not zero without
 * listening for it. The reset keeps its place in the row even when there is nothing to reset, so
 * the first nudge of a session does not slide the two step controls sideways under the finger
 * that is about to tap again.
 */
@Composable
private fun LyricsTimingBar(
    offsetMs: Long,
    onNudge: (Long) -> Unit,
    onReset: () -> Unit,
) {
    val c = Venx.colors
    Row(
        // A pill at the bottom of the words, the way the old app has it: the timing control is
        // something a person reaches for while reading, so it floats over the end of the list
        // rather than sitting in a row at the top of the screen where the reading starts.
        Modifier
            .padding(horizontal = 24.dp)
            .glass(RoundedCornerShape(50), strength = 0.22f, opacity = 0.72f)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Timing",
            style = Venx.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(end = 12.dp),
        )
        TimingStep(label = "\u2212", description = "Show the lyrics earlier", enabled = offsetMs > -MAX_LYRICS_OFFSET_MS) {
            onNudge(-LYRICS_OFFSET_STEP_MS)
        }
        Text(
            text = formatOffset(offsetMs),
            style = Venx.type.caption,
            color = if (offsetMs == 0L) c.textMuted else c.accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 56.dp),
        )
        TimingStep(label = "+", description = "Show the lyrics later", enabled = offsetMs < MAX_LYRICS_OFFSET_MS) {
            onNudge(LYRICS_OFFSET_STEP_MS)
        }
        val hasOffset = offsetMs != 0L
        Text(
            text = "Reset",
            style = Venx.type.caption,
            color = c.textMuted,
            modifier = Modifier
                .alpha(if (hasOffset) 1f else 0f)
                .then(
                    if (hasOffset) {
                        Modifier.clickable(onClick = onReset)
                    } else {
                        Modifier.clearAndSetSemantics { }
                    }
                )
                .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun TimingStep(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = Venx.colors
    IconButton(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = Modifier.size(40.dp).semantics { contentDescription = description },
    ) {
        Text(
            text = label,
            style = Venx.type.title,
            color = if (enabled) c.text else c.textMuted,
        )
    }
}

/** "+0.3s", "-1.2s", "0.0s": the value in the unit a person thinks in, always signed. */
private fun formatOffset(offsetMs: Long): String {
    if (offsetMs == 0L) return "0.0s"
    val sign = if (offsetMs > 0) "+" else "\u2212"
    val tenths = kotlin.math.abs(offsetMs) / 100
    return "$sign${tenths / 10}.${tenths % 10}s"
}

private fun dayAndMonth(epochMs: Long): String =
    java.text.SimpleDateFormat("d MMMM", java.util.Locale.getDefault()).format(java.util.Date(epochMs))

@Composable
fun LyricsScreen(
    state: LyricsUiState,
    positionMs: Long = 0L,
    folderLost: Boolean = false,
    offsetMs: Long = 0L,
    reduceMotion: Boolean = false,
    lookUpInFlight: Boolean = false,
    onSeek: (Long) -> Unit = {},
    onLookUp: () -> Unit = {},
    onChooseFolder: () -> Unit = {},
    onNudgeTiming: (Long) -> Unit = {},
    onResetTiming: () -> Unit = {},
    onPasteLyrics: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type
    // The paste sheet: a fallback beside the folder, for a song the service does not have.
    var pasting by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        when (state) {
            LyricsUiState.NoTrack -> {
                ScreenHeader(title = "Lyrics")
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.Lyrics,
                    headline = "Nothing playing",
                    sentence = "Play a track and its lyrics appear here, if a file sits beside it.",
                    actionLabel = "Back",
                    onAction = onBack,
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(40.dp))
            }

            is LyricsUiState.None -> {
                ScreenHeader(title = "Lyrics")
                Spacer(Modifier.weight(1f))
                // The words say which of the states this is, because the old copy said the app
                // had looked beside the song and online for every case - including the ones
                // where it had never asked at all. The automatic fetch is the promise; a file
                // in a folder is the fallback, and it is a line of text rather than a button so
                // that nobody is told to go and find lyric files themselves.
                val standing = state.standing
                val lookedAt = standing.atEpochMs?.let { when (standing.lookup) {
                    LyricsLookup.NOTHING -> "Checked on ${dayAndMonth(it)}, and the lyrics service has nothing for it."
                    LyricsLookup.FAILED -> "The request failed on ${dayAndMonth(it)}. It is tried again on its own within the hour."
                    else -> null
                } }
                var headline = "No lyrics for this track"
                var sentence = "This file does not name its artist, so there is nothing to search for."
                var action = "Look up now"
                var onAction: () -> Unit = onLookUp
                if (folderLost) {
                    // A grant can be revoked, a folder deleted, a card removed. Saying which one
                    // it is matters: this is not "the song has no lyrics".
                    headline = "Your lyrics folder is no longer reachable"
                    sentence = "Choose it again, or choose the folder your music is in."
                    action = "Choose the folder"
                    onAction = onChooseFolder
                } else {
                    when (standing.lookup) {
                        LyricsLookup.NOT_ASKED -> {
                            sentence = "VENX fetches lyrics for your songs automatically. " +
                                "This one has not been looked up yet."
                        }
                        LyricsLookup.NOTHING -> {
                            sentence = lookedAt ?: "The lyrics service has nothing for this song."
                            // It has been asked once already. Saying "Look up now" after the
                            // screen has just told the person it checked reads as if nothing
                            // happened; the button says what pressing it does.
                            action = "Look again"
                        }
                        LyricsLookup.FAILED -> {
                            headline = "The lyrics service did not answer"
                            sentence = lookedAt ?: "The request did not get through."
                            action = "Try again"
                        }
                        LyricsLookup.CANNOT_ASK -> {
                            action = "Choose the folder"
                            onAction = onChooseFolder
                        }
                    }
                }
                if (lookUpInFlight) {
                    headline = "Looking for lyrics"
                    sentence = "Asking the lyrics service for this song."
                    action = "Looking…"
                    onAction = {}
                }
                EmptyState(
                    icon = Icons.Rounded.Lyrics,
                    headline = headline,
                    sentence = sentence,
                    actionLabel = action,
                    onAction = onAction,
                )
                Text(
                    text = if (folderLost) "Not now" else "I keep .lrc files beside my music",
                    style = Venx.type.caption,
                    color = c.textMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = if (folderLost) onBack else onChooseFolder)
                        .padding(top = 20.dp, bottom = 6.dp),
                    textAlign = TextAlign.Center,
                )
                // The last fallback, and the quietest: a line of text under the folder line, for
                // a song the service does not have. Not a button on the empty state, because the
                // promise is that lyrics arrive on their own; this is for the song they did not.
                if (!folderLost) {
                    Text(
                        text = "Paste the words",
                        style = Venx.type.caption,
                        color = c.textMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { draft = ""; pasting = true }
                            .padding(bottom = 20.dp),
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.weight(1f))
            }

            is LyricsUiState.Lines -> {
                // The row says which song these are the words of. It said "Lyrics" - a label
                // for the screen the person had already opened - above the one fact worth
                // having there, so the song's name was the smaller line and the row had no
                // purpose a person could name.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.title,
                            style = t.title,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Text("Lyrics", style = t.micro, color = c.textFaint)
                    }
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close lyrics", tint = c.textMuted)
                    }
                }
                // The person's own adjustment, applied to when a line becomes current: a
                // positive offset shows the words later, which is what someone reaches for when
                // the lyrics run ahead of the singing. The file's own [offset:] tag is already
                // inside the timings; this sits on top of it.

                val current = remember(state.lines, state.starts, positionMs, offsetMs) {
                    currentLineIndex(state.starts, positionMs - offsetMs)
                }
                val listState = rememberLazyListState()
                // Keep the line being sung in view, without stealing the scroll from someone who
                // is reading ahead: only when it actually changes.
                LaunchedEffect(current) {
                    // The app's only animation, and the one the motion setting governs: with
                    // motion reduced the list jumps to the line instead of gliding to it.
                    if (current > 2) {
                        if (reduceMotion) listState.scrollToItem(current - 2)
                        else listState.animateScrollToItem(current - 2)
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    itemsIndexed(state.lines) { index, line ->
                        val isCurrent = state.synced && index == current
                        val start = state.starts.getOrNull(index)
                        Text(
                            text = line,
                            style = t.title.copy(fontSize = if (isCurrent) 24.sp else 20.sp),
                            color = when {
                                !state.synced -> c.text
                                isCurrent -> c.accent
                                else -> c.textMuted
                            },
                            // Centred: a lyric is a line of a song, not a paragraph of text,
                            // and a ragged right edge down the middle of the screen is what he
                            // called wrong about this page.
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (state.synced && start != null) {
                                        Modifier.clickable { onSeek(start + offsetMs) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                        )
                    }
                    item { Spacer(Modifier.height(48.dp)) }
                }
                if (state.synced) {
                    // Centred under the words and above the bottom edge: the pill belongs to the
                    // reading, so it sits at the end of it.
                    Box(Modifier.fillMaxWidth().padding(bottom = 18.dp), contentAlignment = Alignment.Center) {
                        LyricsTimingBar(
                            offsetMs = offsetMs,
                            onNudge = onNudgeTiming,
                            onReset = onResetTiming,
                        )
                    }
                }
            }
        }
    }

    if (pasting) {
        AlertDialog(
            containerColor = Venx.colors.surface.copy(alpha = 0.96f),
            onDismissRequest = { pasting = false },
            title = { Text("Paste the words") },
            text = {
                Column {
                    Text(
                        "One line per line of the song. A line that starts with [00:12] keeps its " +
                            "time, so the words can follow the singing.",
                        style = t.caption,
                        color = c.textMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        minLines = 6,
                        maxLines = 12,
                        placeholder = { Text("The words") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onPasteLyrics(draft); pasting = false }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pasting = false }) { Text("Cancel") }
            },
        )
    }
}
