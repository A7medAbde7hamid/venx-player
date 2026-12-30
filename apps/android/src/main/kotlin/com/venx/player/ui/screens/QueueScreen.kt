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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venx.player.ui.components.Artwork
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.state.QueueRow
import com.venx.player.ui.state.countOf
import com.venx.player.ui.state.QueueUiState
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize
import androidx.compose.ui.res.stringResource
import com.venx.player.android.R
import com.venx.player.model.RepeatMode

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
    onMove: (Int, Int) -> Unit = { _, _ -> },
    onShuffle: (Boolean) -> Unit = {},
    onRepeat: () -> Unit = {},
    onUndo: () -> Unit = {},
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
                    subtitle = countOf(state.rows.size, "track"),
                    trailing = {
                        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close the queue", tint = c.textMuted)
                        }
                    },
                )
                QueueModeBar(
                    shuffle = state.shuffle,
                    repeat = state.repeat,
                    onShuffle = { onShuffle(!state.shuffle) },
                    onRepeat = onRepeat,
                )
                // Opening the queue puts the row that is playing in front of you: a queue that
                // starts at the top of a long list would hide the one row the screen is about.
                val playingAt = state.rows.indexOfFirst { it.isCurrent }
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = if (playingAt > 0) playingAt else 0,
                )
                if (state.undoTitle != null) {
                    // The undo sits under the list and names what it would put back. It has no
                    // timer: the queue's state owns it, so it is there when the screen is
                    // reopened, and a countdown would make the row's fate depend on how fast a
                    // thumb moved.
                    UndoBar(title = state.undoTitle, onUndo = onUndo)
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(state.rows, key = { it.index }) { row ->
                        QueueRowItem(
                            row = row,
                            playing = state.playing,
                            rowCount = state.rows.size,
                            onPlay = { onPlay(row.index) },
                            onRemove = { onRemove(row.index) },
                            onMove = onMove,
                        )
                    }
                }
            }
        }
    }
}

/** What was removed, and the one word that puts it back. */
@Composable
private fun UndoBar(title: String, onUndo: () -> Unit) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surface2)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.queue_removed, title),
            style = Venx.type.caption,
            color = c.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.queue_undo),
            style = Venx.type.caption,
            color = c.accent,
            modifier = Modifier.clickable(onClick = onUndo).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * The two modes that decide what happens at the end of a row, above the rows they govern.
 *
 * Shuffle is a switch and says so by being lit; repeat has three states, so it is one control
 * that walks them rather than three rows of a menu, and its label always names the state in force
 * - a control that cycles silently is a control nobody can tell the state of.
 */
@Composable
private fun QueueModeBar(
    shuffle: Boolean,
    repeat: RepeatMode,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeChip(
            label = stringResource(R.string.queue_shuffle),
            lit = shuffle,
            onClick = onShuffle,
        )
        Spacer(Modifier.width(10.dp))
        ModeChip(
            label = when (repeat) {
                RepeatMode.OFF -> stringResource(R.string.queue_repeat_off)
                RepeatMode.ALL -> stringResource(R.string.queue_repeat_all)
                RepeatMode.ONE -> stringResource(R.string.queue_repeat_one)
            },
            lit = repeat != RepeatMode.OFF,
            onClick = onRepeat,
        )
    }
}

/**
 * A mode, on or off.
 *
 * The state is carried by a leading dot and a semibold label, which is the theme's "on"
 * convention for a control with no shape of its own (see VenxTheme): a heart fills, a chip gets
 * a dot. Never colour alone, because colour alone is a state half the people looking at it
 * cannot read.
 */
@Composable
private fun ModeChip(label: String, lit: Boolean, onClick: () -> Unit) {
    val c = Venx.colors
    Row(
        Modifier
            .clickable(onClick = onClick)
            .background(if (lit) c.surface2 else c.surface, androidx.compose.foundation.shape.RoundedCornerShape(VenxRadius.art))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lit) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(c.accent, androidx.compose.foundation.shape.CircleShape),
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = label,
            style = Venx.type.caption,
            color = if (lit) c.accent else c.textMuted,
            fontWeight = if (lit) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
        )
    }
}


@Composable
private fun QueueRowItem(
    row: QueueRow,
    playing: Boolean,
    rowCount: Int,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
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
        // The move is an explicit command in the row's own menu rather than a drag, the same way
        // the playlist screen reorders: reachable with a screen reader, and provable in a test
        // without teaching a test to drag.
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.queue_move_row),
                    tint = c.textFaint,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (row.index > 0) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_move_up)) },
                        onClick = { menu = false; onMove(row.index, row.index - 1) },
                    )
                }
                if (row.index < rowCount - 1) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_move_down)) },
                        onClick = { menu = false; onMove(row.index, row.index + 1) },
                    )
                }
            }
        }
        // The close stays a tap of its own: it is the row's most used edit, and a menu in front
        // of it would put one more gesture between a person and the thing they do most. The move
        // is behind the menu because it is the rarer command, and a row that showed both as
        // icons would be a row with two unlabelled symbols on it.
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
