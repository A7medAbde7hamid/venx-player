package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.venx.player.ui.model.Track
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.PlayerBar
import com.venx.player.ui.components.ScanProgress
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.components.SearchField
import com.venx.player.ui.components.SkeletonRow
import com.venx.player.ui.components.TrackRow
import com.venx.player.ui.formatTotal
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.state.PlayerBarState
import com.venx.player.ui.theme.Venx

/**
 * S1 Library: populated, scanning and empty. The list is the interface; the player bar is
 * collapsed at the bottom whenever something is loaded.
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    playerBar: PlayerBarState? = null,
    onPlay: (Track) -> Unit = {},
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onScanAgain: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onOpenPlayer: () -> Unit = {},
) {
    val c = Venx.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        when (state) {
            is LibraryUiState.Scanning -> {
                ScreenHeader(title = "Library")
                ScanProgress(found = state.found)
                Spacer(Modifier.height(20.dp))
                SkeletonRow(0.62f)
                SkeletonRow(0.48f)
                SkeletonRow(0.71f)
                SkeletonRow(0.55f)
                SkeletonRow(0.66f)
                SkeletonRow(0.44f)
                SkeletonRow(0.58f)
                SkeletonRow(0.52f)
                SkeletonRow(0.64f)
            }

            is LibraryUiState.NoResults -> {
                ScreenHeader(title = "Library")
                SearchField(value = state.query, onValueChange = onQueryChange)
                Spacer(Modifier.height(12.dp))
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.Search,
                    headline = "Nothing matches",
                    sentence = "No track in the library matches this search. A different word, or a shorter one, usually finds it.",
                    actionLabel = "Clear the search",
                    onAction = { onQueryChange("") },
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(40.dp))
            }

            LibraryUiState.Empty -> {
                ScreenHeader(title = "Library")
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.LibraryMusic,
                    headline = "No music yet",
                    sentence = "Venx Player found no audio files on this device. Files you add to the phone show up here after a scan.",
                    actionLabel = "Scan again",
                    onAction = onScanAgain,
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(40.dp))
            }

            is LibraryUiState.Populated -> {
                val totalMs = state.tracks.sumOf { it.duration.value }
                // While a query is active the subtitle says "2 of 9", not "2 tracks": the second
                // reads as the size of his library, which is the opposite of what a search is
                // telling him. With no query it stays the plain count.
                val subtitle = if (state.query.isBlank()) {
                    "${state.tracks.size} tracks · ${formatTotal(totalMs)}"
                } else {
                    "${state.tracks.size} of ${state.librarySize} tracks"
                }
                ScreenHeader(title = "Library", subtitle = subtitle)
                SearchField(value = state.query, onValueChange = onQueryChange)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(state.tracks, key = { it.id.value }) { track ->
                        TrackRow(
                            track = track,
                            isCurrent = track.id == state.currentTrackId,
                            isPlaying = state.playing,
                            onClick = { onPlay(track) },
                        )
                    }
                }
                if (playerBar != null) {
                    PlayerBar(
                        track = playerBar.track,
                        playing = playerBar.playing,
                        progress = playerBar.progress,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onOpen = onOpenPlayer,
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Text(
                        "Nothing playing",
                        style = Venx.type.caption,
                        color = c.textFaint,
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                    )
                }
            }
        }
    }
}
