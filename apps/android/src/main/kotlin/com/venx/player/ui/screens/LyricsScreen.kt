package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.lyrics.currentLineIndex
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
@Composable
fun LyricsScreen(
    state: LyricsUiState,
    positionMs: Long = 0L,
    folderLost: Boolean = false,
    onSeek: (Long) -> Unit = {},
    onChooseFolder: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type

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

            LyricsUiState.None -> {
                ScreenHeader(title = "Lyrics")
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.Lyrics,
                    headline = if (folderLost) "Your lyrics folder is no longer reachable" else "No lyrics for this track",
                    sentence = if (folderLost) {
                        // A grant can be revoked, a folder deleted, a card removed. Saying which
                        // one it is matters: this is not "the song has no lyrics".
                        "Vex had a folder for your lyrics and cannot read it any more. Choose it " +
                            "again, or choose the folder your music is in."
                    } else {
                        "Vex shows lyrics that live beside the song: a .lrc or .txt file with the " +
                            "same name as the audio file, in the same folder. Android does not let " +
                            "an app read your music folder on its own, so choose it once and Vex " +
                            "will look there."
                    },
                    actionLabel = "Choose my music folder",
                    onAction = onChooseFolder,
                )
                Text(
                    text = "Not now",
                    style = Venx.type.caption,
                    color = c.textMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onBack)
                        .padding(20.dp),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.weight(1f))
            }

            is LyricsUiState.Lines -> {
                ScreenHeader(
                    title = "Lyrics",
                    subtitle = state.title,
                    trailing = {
                        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close lyrics", tint = c.textMuted)
                        }
                    },
                )
                val current = remember(state.lines, state.starts, positionMs) {
                    currentLineIndex(state.starts, positionMs)
                }
                val listState = rememberLazyListState()
                // Keep the line being sung in view, without stealing the scroll from someone who
                // is reading ahead: only when it actually changes.
                LaunchedEffect(current) {
                    if (current > 2) listState.animateScrollToItem(current - 2)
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
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (state.synced && start != null) {
                                        Modifier.clickable { onSeek(start) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                        )
                    }
                    item { Spacer(Modifier.height(48.dp)) }
                }
            }
        }
    }
}
