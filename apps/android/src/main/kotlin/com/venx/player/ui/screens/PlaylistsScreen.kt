package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.android.R
import com.venx.player.ui.components.Artwork
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.components.VenxUndoBar
import com.venx.player.ui.components.VenxPrimaryButton
import com.venx.player.ui.state.PlaylistEntryUi
import com.venx.player.ui.state.PlaylistRow
import com.venx.player.ui.state.PlaylistUiState
import com.venx.player.ui.model.Track
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize

/**
 * Playlists: the list, and one playlist opened.
 *
 * Two things decide how this screen behaves, and both come from the behaviour spec rather than
 * from taste. A playlist may hold the same song twice, so a row is identified by its position and
 * never by its track: removing "the second copy" removes the second row and leaves the first
 * alone. And a playlist outlives the library it was built from, so an entry whose file has gone is
 * counted and said out loud instead of being hidden - a playlist that quietly loses songs is the
 * kind of thing a person only notices at the wrong moment.
 *
 * Reorder is by an explicit move in the row's own menu rather than by dragging. That is a
 * mechanism decision, not a finished one: it is reachable with a screen reader and provable in a
 * test, and dragging is the next thing this screen gets.
 */
@Composable
fun PlaylistsScreen(
    state: PlaylistUiState,
    onOpen: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onCreate: (String) -> Unit = {},
    onRename: (String, String) -> Unit = { _, _ -> },
    onDelete: (String) -> Unit = {},
    undoLabel: String? = null,
    onUndo: () -> Unit = {},
    onPlayPlaylist: (String) -> Unit = {},
    onPlayTrack: (Track) -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
    onRemove: (Int) -> Unit = {},
    onAddSongs: () -> Unit = {},
    onImport: () -> Unit = {},
) {
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<PlaylistRow?>(null) }

    Column(Modifier.fillMaxSize().background(Venx.colors.bg)) {
        if (undoLabel != null) VenxUndoBar(label = undoLabel, onUndo = onUndo)
        when (state) {
            is PlaylistUiState.Empty -> {
                ScreenHeader(title = stringResource(R.string.playlists_title))
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Rounded.PlaylistPlay,
                        headline = stringResource(R.string.playlists_empty_headline),
                        sentence = stringResource(R.string.playlists_empty_sentence),
                        actionLabel = stringResource(R.string.playlists_new),
                        onAction = { creating = true },
                    )
                }
            }

            is PlaylistUiState.Rows -> {
                ScreenHeader(title = stringResource(R.string.playlists_title))
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(state.playlists, key = { _, row -> row.id }) { _, row ->
                        PlaylistListRow(
                            row = row,
                            onOpen = { onOpen(row.id) },
                            onRename = { renaming = row.id },
                            onDelete = { deleting = row },
                        )
                    }
                    item {
                        Column(Modifier.padding(20.dp)) {
                            VenxPrimaryButton(
                                text = stringResource(R.string.playlists_new),
                                onClick = { creating = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            // A quiet second line, because importing is the rarer of the two and
                            // a second filled button would read as a second primary action.
                            Text(
                                text = "Import a .m3u playlist",
                                style = Venx.type.caption,
                                color = Venx.colors.textMuted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onImport)
                                    .padding(top = 14.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            is PlaylistUiState.Open -> {
                ScreenHeader(
                    title = state.name,
                    // The playlist's own size, entries that have gone included: a header that
                    // says "3 songs" above a line saying one of them is missing would be two
                    // different counts on one screen, and the person would have to work out
                    // which one to believe.
                    subtitle = pluralStringResource(
                        R.plurals.playlists_song_count,
                        state.size,
                        state.size,
                    ),
                    trailing = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.playlists_back),
                                tint = Venx.colors.textMuted,
                            )
                        }
                    },
                )
                if (state.entries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Rounded.PlaylistPlay,
                            headline = stringResource(R.string.playlists_open_headline),
                            sentence = stringResource(R.string.playlists_open_sentence),
                            actionLabel = stringResource(R.string.playlists_add_songs),
                            onAction = onAddSongs,
                        )
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (state.missing > 0) {
                            item {
                                Text(
                                    text = if (state.missing == 1) {
                                        stringResource(R.string.playlists_missing_one)
                                    } else {
                                        stringResource(R.string.playlists_missing_many, state.missing)
                                    },
                                    style = Venx.type.caption,
                                    color = Venx.colors.textMuted,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                        }
                        itemsIndexed(state.entries, key = { index, _ -> index }) { _, entry ->
                            PlaylistEntryRow(
                                position = entry.index + 1,
                                entry = entry,
                                canMoveUp = entry.index > 0,
                                canMoveDown = entry.index < state.entries.lastIndex,
                                onPlay = { entry.track?.let(onPlayTrack) },
                                onMoveUp = { onMove(entry.index, entry.index - 1) },
                                onMoveDown = { onMove(entry.index, entry.index + 1) },
                                onRemove = { onRemove(entry.index) },
                            )
                        }
                        item {
                            Box(Modifier.padding(20.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    VenxPrimaryButton(
                                        text = stringResource(R.string.playlists_play),
                                        onClick = { onPlayPlaylist(state.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    TextButton(onClick = onAddSongs) {
                                        Text(stringResource(R.string.playlists_add_songs), color = Venx.colors.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.playlists_new),
            initial = "",
            confirmLabel = stringResource(R.string.playlists_create),
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                onCreate(name)
            },
        )
    }

    renaming?.let { id ->
        val current = (state as? PlaylistUiState.Rows)?.playlists?.firstOrNull { it.id == id }
        NameDialog(
            title = stringResource(R.string.playlists_rename),
            initial = current?.name.orEmpty(),
            confirmLabel = stringResource(R.string.playlists_create),
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                onRename(id, name)
            },
        )
    }

    deleting?.let { row ->
        AlertDialog(
            containerColor = Venx.colors.surface.copy(alpha = 0.96f),
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.playlists_delete)) },
            text = { Text(stringResource(R.string.playlists_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    onDelete(row.id)
                }) { Text(stringResource(R.string.playlists_delete_action)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.playlists_cancel))
                }
            },
        )
    }
}

/** One playlist in the list: its name, how many songs, and the two things you can do to it. */
@Composable
private fun PlaylistListRow(
    row: PlaylistRow,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(VenxSize.rowHeight)
                .clickable(onClick = onOpen)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.name,
                    style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                    color = Venx.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    pluralStringResource(R.plurals.playlists_song_count, row.trackCount, row.trackCount),
                    style = Venx.type.caption,
                    color = Venx.colors.textMuted,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.playlists_open),
                        tint = Venx.colors.textMuted,
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_rename)) },
                        onClick = { menu = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_delete)) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
        Hairline()
    }
}

/**
 * One entry, identified by where it is in the list rather than by what it is.
 *
 * The position is on screen because a playlist is an order: with the same song twice, "the third
 * one" is the only way to talk about which of them is meant.
 */
@Composable
private fun PlaylistEntryRow(
    position: Int,
    entry: PlaylistEntryUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val track = entry.track
    val c = Venx.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(VenxSize.rowHeight)
                .then(if (track != null) Modifier.clickable(onClick = onPlay) else Modifier)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                position.toString(),
                style = Venx.type.caption,
                color = c.textFaint,
                modifier = Modifier.width(24.dp),
            )
            if (track != null) {
                Artwork(track = track, size = 44.dp)
            } else {
                // No artwork and no colour: a dead entry is not a song, and dressing it up as one
                // would make the row look playable.
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(VenxRadius.art))
                        .background(c.surface2),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: entry.label.ifBlank { stringResource(R.string.playlists_missing_title) },
                    style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                    color = if (track != null) c.text else c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track?.artist ?: stringResource(R.string.playlists_not_found),
                    style = Venx.type.caption,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.playlists_move_up),
                        tint = Venx.colors.textMuted,
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlists_move_up)) },
                            onClick = { menu = false; onMoveUp() },
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlists_move_down)) },
                            onClick = { menu = false; onMoveDown() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playlists_remove)) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
        Hairline()
    }
}

/** One dialog for both create and rename: the same two fields and the same rule about blanks. */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.playlists_name_label)) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlists_cancel)) }
        },
    )
}
