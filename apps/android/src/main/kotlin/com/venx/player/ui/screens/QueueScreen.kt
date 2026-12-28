package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venx.player.ui.components.Artwork
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.state.QueueRow
import com.venx.player.ui.state.QueueUiState
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize

/**
 * S4 Queue: the rows that will play, in the order they will play, with the current row marked.
 *
 * The design also carries reorder, and reorder is not in the scope for this date, so the screen
 * does the two things it does promise: take a row out, and jump to one. A row's index is the
 * queue's own, which is why [QueueRow] carries it - the screen must not invent a second numbering
 * that disagrees with what removal takes.
 *
 * Removing the current row does not stop playback: the row that takes its place becomes current.
 * That is the machine's rule (R12), not the screen's, and the screen simply renders the queue it
 * is handed afterwards.
 */
@Composable
fun QueueScreen(
    state: QueueUiState,
    onRemove: (Int) -> Unit = {},
    onPlay: (Int) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val c = Venx.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        when (state) {
            QueueUiState.Empty -> {
                ScreenHeader(title = "Queue")
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.QueueMusic,
                    headline = "Nothing queued",
                    sentence = "Play something from the library and the queue fills with the tracks around it.",
                    actionLabel = "Back",
                    onAction = onBack,
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(40.dp))
            }

            is QueueUiState.Rows -> {
                ScreenHeader(
                    title = "Queue",
                    subtitle = if (state.rows.size == 1) "1 track" else state.rows.size.toString() + " tracks",
                    trailing = {
                        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close the queue", tint = c.textMuted)
                        }
                    },
                )
                // Opening the queue puts the row that is playing in front of you: a queue that
                // starts at the top of a long list would hide the one row the screen is about.
                val playingAt = state.rows.indexOfFirst { it.isCurrent }
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = if (playingAt > 0) playingAt else 0,
                )
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(state.rows, key = { it.index }) { row ->
                        QueueRowItem(
                            row = row,
                            playing = state.playing,
                            onPlay = { onPlay(row.index) },
                            onRemove = { onRemove(row.index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRowItem(
    row: QueueRow,
    playing: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = Venx.colors
    val t = Venx.type
    Row(
        Modifier
            .fillMaxWidth()
            .height(VenxSize.rowHeight)
            .background(if (row.isCurrent) c.surface else c.bg)
            // The whole row jumps to that track. The one control drawn is the one that changes the
            // list; a second icon for "play" would be a second way to do what a tap already does.
            .clickable(onClick = onPlay)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).padding(end = 0.dp)) {
            Artwork(
                track = row.track,
                size = 44.dp,
                corner = VenxRadius.art,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.track.title,
                style = t.body,
                color = if (row.isCurrent) c.accent else c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.track.artist?.let { artist ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist,
                    style = t.caption,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (row.isCurrent) {
            Text(
                text = if (playing) "Playing" else "Paused",
                style = t.micro,
                color = c.accent,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Remove ${row.track.title} from the queue",
                tint = c.textFaint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
