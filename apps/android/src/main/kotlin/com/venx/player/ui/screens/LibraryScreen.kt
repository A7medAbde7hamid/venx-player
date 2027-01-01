package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.venx.player.ui.model.Track
import com.venx.player.android.R
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.PlayerBar
import com.venx.player.ui.components.ScanProgress
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.components.SearchField
import com.venx.player.ui.components.glass
import com.venx.player.ui.components.SkeletonRow
import com.venx.player.ui.components.TrackRow
import com.venx.player.ui.components.EnterOnChange
import com.venx.player.ui.components.VenxUndoBar
import com.venx.player.ui.formatTotal
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import com.venx.player.ui.state.GroupRow
import com.venx.player.ui.state.LibraryTab
import com.venx.player.ui.state.countOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import com.venx.player.model.LibrarySection
import com.venx.player.model.sectionsBy
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.venx.player.model.LibrarySort
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.state.PlayerBarState
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.artworkWash

/**
 * S1 Library: populated, scanning and empty. The list is the interface; the player bar is
 * collapsed at the bottom whenever something is loaded.
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    groupings: Map<LibraryTab, List<GroupRow>> = emptyMap(),
    tab: LibraryTab = LibraryTab.SONGS,
    playerBar: PlayerBarState? = null,
    onPlay: (Track) -> Unit = {},
    onPlayNext: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    sort: LibrarySort = LibrarySort.TITLE,
    onSort: (LibrarySort) -> Unit = {},
    reduceMotion: Boolean = false,
    /** True when the person arrived from the Search destination and wants the field, not the list. */
    focusSearch: Boolean = false,
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onScanAgain: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    onTabChange: (LibraryTab) -> Unit = {},
    onOpenPlaylists: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    favourites: Set<String> = emptySet(),
    favouritesOnly: Boolean = false,
    favouriteCount: Int = 0,
    onToggleFavourites: () -> Unit = {},
    onToggleFavourite: (Track) -> Unit = {},
    onSetGroupFavourite: (List<String>, Boolean) -> Unit = { _, _ -> },
    onSetRingtone: (Track) -> Unit = {},
    onRemoveFromLibrary: (Track) -> Unit = {},
    /** The row just taken out of the library, by title, while the undo is still on offer. */
    removedTitle: String? = null,
    onUndoRemove: () -> Unit = {},
    selection: Set<String> = emptySet(),
    onStartSelection: (Track) -> Unit = {},
    onToggleSelection: (Track) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onBulkPlayNext: () -> Unit = {},
    onBulkAddToQueue: () -> Unit = {},
    onBulkFavourite: () -> Unit = {},
    onBulkAddToPlaylist: (String) -> Unit = {},
    /** The playlists a bulk action can file into, as id and name. */
    playlistChoices: List<Pair<String, String>> = emptyList(),
    /** Whether every row in the selection is already a favourite, so the bar offers the way out. */
    selectionAllFavourite: Boolean = false,
    notice: String? = null,
    onDismissNotice: () -> Unit = {},
) {
    val c = Venx.colors
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            // A beat, so the field exists before it is asked for: the destination is chosen from
            // the bar and this screen is built in the same frame.
            kotlinx.coroutines.delay(120)
            runCatching { searchFocus.requestFocus() }
        }
    }
    var openGroup by remember { mutableStateOf<GroupRow?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            // The same wash the player takes, at just over half strength: the list still has to
            // be read, but the tint is the thing he asked for and at a third of the strength it
            // was only visible in the accents, not on the screen.
            .background(Brush.verticalGradient(artworkWash(c.accent, c.bg, strength = 0.55f))),
    ) {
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

            LibraryUiState.NoFavourites -> {
                ScreenHeader(title = "Library")
                Spacer(Modifier.weight(1f))
                EmptyState(
                    icon = Icons.Rounded.Favorite,
                    headline = stringResource(R.string.library_no_favourites_headline),
                    sentence = stringResource(R.string.library_no_favourites_sentence),
                    actionLabel = stringResource(R.string.library_show_all),
                    onAction = onToggleFavourites,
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
                if (removedTitle != null) {
                    // The removal is offered back before anything else on the screen, because it
                    // is the only thing here that changed something.
                    VenxUndoBar(label = removedTitle, onUndo = onUndoRemove)
                }
                val totalMs = state.tracks.sumOf { it.duration.value }
                // While a query is active the subtitle says "2 of 9", not "2 tracks": the second
                // reads as the size of his library, which is the opposite of what a search is
                // telling him. With no query it stays the plain count.
                val subtitle = if (state.query.isBlank()) {
                    "${countOf(state.tracks.size, "track")} · ${formatTotal(totalMs)}"
                } else {
                    "${state.tracks.size} of ${countOf(state.librarySize, "track")}"
                }
                ScreenHeader(
                    title = "Library",
                    subtitle = subtitle,
                    trailing = {
                        // The order the list is in. In the header rather than in a row of chips
                        // because it is a property of the whole list, like the tabs, and not a
                        // filter over it - and because six chips would be a second tab row.
                        SortMenu(sort = sort, onSort = onSort)
                        // The way into playlists. A tab would be more findable, but the tab row is
                        // a projection of the library's own grouping and a playlist is not a
                        // grouping of it: it is a list a person made. The header is where the
                        // things that are not the library belong.
                        IconButton(onClick = onOpenPlaylists) {
                            Icon(
                                Icons.Rounded.PlaylistPlay,
                                contentDescription = "Playlists",
                                tint = c.textMuted,
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.settings_open),
                                tint = c.textMuted,
                            )
                        }
                    },
                )
                LibraryTabs(
                    tab = tab,
                    onTabChange = { openGroup = null; onTabChange(it) },
                    composers = !groupings[LibraryTab.COMPOSERS].isNullOrEmpty(),
                    genres = !groupings[LibraryTab.GENRES].isNullOrEmpty(),
                )
                if (notice != null) {
                    // The result of an action that leaves the screen - a ringtone set, or a
                    // permission the phone wants first. A silent action on a row would leave a
                    // person unsure whether anything happened at all.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onDismissNotice)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = notice,
                            style = Venx.type.caption,
                            color = c.accent,
                            modifier = Modifier.weight(1f),
                        )
                        Text("Dismiss", style = Venx.type.caption, color = c.textMuted)
                    }
                }
                if (tab == LibraryTab.SONGS) {
                    // Favourites first, above the search field: it is a way of narrowing the
                    // list that a person reaches for before they start typing, and it was under
                    // the field, where it read as a footnote to the search.
                    FavouritesChip(
                        count = favouriteCount,
                        selected = favouritesOnly,
                        onClick = onToggleFavourites,
                    )
                    SearchField(value = state.query, onValueChange = onQueryChange, focusRequester = searchFocus)
                }
                if (selection.isNotEmpty()) {
                    // The bar replaces the tabs while a selection is open: the list is what the
                    // person is looking at, and the actions they chose the rows for are the only
                    // thing they can want from the top of the screen.
                    SelectionBar(
                        count = selection.size,
                        allFavourite = selectionAllFavourite,
                        playlists = playlistChoices,
                        onPlayNext = onBulkPlayNext,
                        onAddToQueue = onBulkAddToQueue,
                        onFavourite = onBulkFavourite,
                        onAddToPlaylist = onBulkAddToPlaylist,
                        onDone = onClearSelection,
                    )
                }
                Spacer(Modifier.height(12.dp))
                val groups = groupings[tab].orEmpty()
                val open = openGroup
                if (tab != LibraryTab.SONGS && open != null) {
                    // One group, in the order it is heard in. The rows are resolved from the
                    // library the screen already has, so a group cannot show a track that is not
                    // in the library or hide one that is.
                    // Every song here already a favourite? Then the one control on this header
                    // takes them all back out, and until then it puts them all in. One control
                    // rather than two, so the header never offers an action that would do nothing.
                    val allFavourite = open.trackIds.isNotEmpty() &&
                        open.trackIds.all { it in favourites }
                    GroupHeader(
                        title = open.title,
                        subtitle = open.subtitle,
                        favourite = allFavourite,
                        onToggleFavourite = {
                            onSetGroupFavourite(open.trackIds, !allFavourite)
                        },
                        onBack = { openGroup = null },
                    )
                    val byId = remember(state.tracks) { state.tracks.associateBy { it.id.value } }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        items(open.trackIds.mapNotNull { byId[it] }, key = { it.id.value }) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.playing,
                                onClick = {
                                    if (selection.isEmpty()) onPlay(track) else onToggleSelection(track)
                                },
                                favourite = track.id.value in favourites,
                                onToggleFavourite = { onToggleFavourite(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onSetRingtone = { onSetRingtone(track) },
                                onRemoveFromLibrary = { onRemoveFromLibrary(track) },
                                selected = if (selection.isEmpty()) null else track.id.value in selection,
                                onSelect = { onStartSelection(track) },
                            )
                        }
                    }
                } else if (tab != LibraryTab.SONGS) {
                    // The view transition from 0.2.281: the list arrives rather than replacing
                    // its predecessor. Keyed by the tab, so switching tabs is what re-runs it.
                    EnterOnChange(tab, Modifier.weight(1f).fillMaxWidth(), reduceMotion) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(groups, key = { it.key }) { group ->
                            GroupRowItem(group = group, onClick = { openGroup = group })
                        }
                    }
                    }
                } else {
                    val listState = rememberLazyListState()
                    val sections = remember(state.tracks) { state.tracks.sectionsBy { it.title } }
                    val scope = rememberCoroutineScope()
                    // The rail is a column beside the list, not a layer over it. As an overlay its
                    // letters were positioned against the viewport, so on a short list they landed
                    // on the rows' text and on a long one they sat on the durations. Beside the
                    // list it can only ever be beside the rows, whatever the list is doing.
                    EnterOnChange(tab, Modifier.weight(1f).fillMaxWidth(), reduceMotion) {
                    Row(Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxHeight()) {
                        items(state.tracks, key = { it.id.value }) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.playing,
                                onClick = {
                                    if (selection.isEmpty()) onPlay(track) else onToggleSelection(track)
                                },
                                favourite = track.id.value in favourites,
                                onToggleFavourite = { onToggleFavourite(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onSetRingtone = { onSetRingtone(track) },
                                onRemoveFromLibrary = { onRemoveFromLibrary(track) },
                                selected = if (selection.isEmpty()) null else track.id.value in selection,
                                onSelect = { onStartSelection(track) },
                            )
                        }
                        if (state.missing.isNotEmpty()) {
                            item {
                                // The heading carries the action. A person who has just been told
                                // that files are missing reads this row looking for what to do
                                // about it, and the answer belongs where the question is.
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.library_missing_section),
                                        style = Venx.type.caption,
                                        color = c.textMuted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(R.string.library_rescan),
                                        style = Venx.type.caption,
                                        color = c.accent,
                                        modifier = Modifier.clickable(onClick = onScanAgain),
                                    )
                                }
                            }
                            items(state.missing, key = { "missing-" + it.id }) { gone ->
                                MissingRowItem(
                                    title = gone.title,
                                    artist = gone.artist,
                                    onRescan = onScanAgain,
                                )
                            }
                        }
                    }
                    JumpRail(
                        sections = sections,
                        reduceMotion = reduceMotion,
                        onJump = { index ->
                            // A rail is a jump, so it goes where it was asked instantly when
                            // motion is reduced and glides otherwise - the same rule the lyrics
                            // screen follows, from the same setting.
                            scope.launch {
                                if (reduceMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
                            }
                        },
                    )
                    }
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

/**
 * The four destinations of the library.
 *
 * One row of text, not a Material tab strip: the design's header already carries the library's
 * name and count, and a second heavy bar under it would be two headers for one screen. The
 * selected destination is the accent colour; the rest are muted, so the eye lands on where it is.
 */
@Composable
private fun LibraryTabs(
    tab: LibraryTab,
    onTabChange: (LibraryTab) -> Unit,
    composers: Boolean = false,
    genres: Boolean = false,
) {
    val c = Venx.colors
    val t = Venx.type
    val labels = buildList {
        add(LibraryTab.SONGS to "Songs")
        add(LibraryTab.ALBUMS to "Albums")
        add(LibraryTab.ARTISTS to "Artists")
        // Offered only when at least one row carries a composer tag. A tab that opens on
        // nothing is the app promising a view it cannot fill.
        if (composers) add(LibraryTab.COMPOSERS to "Composers")
        // Same rule for genres: offered only when a row carries the tag.
        if (genres) add(LibraryTab.GENRES to "Genres")
        add(LibraryTab.FOLDERS to "Folders")
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            labels.forEach { (value, label) ->
                val on = value == tab
                // IntrinsicSize.Max because a Row measures its unweighted children with an
                // unbounded width: the 2dp rule under the label is fillMaxWidth, and without a
                // bounded column each tab took the whole screen and pushed the rest of the strip
                // off the edge - which is exactly what the first run of this slice did.
                Column(
                    Modifier
                        .width(IntrinsicSize.Max)
                        .clickable { onTabChange(value) },
                ) {
                    // 0.2.281's .tabbar-top: 14px, weight 500, 12 above and 11 below; the chosen
                    // one is the text colour at weight 600 with a 2px accent rule on the strip's
                    // own hairline. Not the accent in the text: in the reference the colour on a
                    // tab is the person's position in the library, and the accent is the rule.
                    Text(
                        text = label,
                        style = t.caption.copy(
                            fontSize = 14.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (on) c.text else c.textMuted,
                        modifier = Modifier.padding(top = 12.dp, bottom = 11.dp),
                    )
                    // Three points tall rather than two, and it runs the width of its tab: at two
                    // it read as a dark hairline at arm's length even when the accent under it was
                    // the sleeve's own gold. An accent that cannot be seen is not carrying anything.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            // Lifted a little towards white: the accent the extractor keeps is
                            // held dark enough to carry text, and a 3dp rule of it at that
                            // luminance still read as a white hairline at arm's length.
                            .background(
                                if (on) androidx.compose.ui.graphics.lerp(c.accent, Color.White, 0.18f)
                                else Color.Transparent,
                            ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

/**
 * The favourites filter, with its count.
 *
 * A chip rather than a tab because it narrows the list the person is already looking at: the
 * count is how many of those rows are flagged, and turning it off puts the list back rather than
 * moving them somewhere else.
 */
@Composable
private fun FavouritesChip(count: Int, selected: Boolean, onClick: () -> Unit) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) c.accent else c.surface2)
                .border(1.dp, if (selected) c.accent else c.line, RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = null,
                tint = if (selected) c.onAccent else c.textMuted,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (count > 0) "${stringResource(R.string.library_favourites)} · $count" else stringResource(R.string.library_favourites),
                style = Venx.type.caption,
                color = if (selected) c.onAccent else c.textMuted,
            )
        }
    }
}

/** One album, artist or folder in the list: what it is called and what is in it. */
/**
 * A row whose file the last scan could not find.
 *
 * Not a row that can be played and not a row that has been deleted: it is the app saying "this was
 * here and it is not now", which is the sentence that stops a person wondering whether they
 * imagined a song. It cannot be tapped, and the way to make it honest again is a rescan, offered
 * once under the group rather than on every row.
 */
@Composable
private fun MissingRowItem(title: String, artist: String?, onRescan: () -> Unit) {
    val c = Venx.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(VenxSize.rowHeight)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(VenxRadius.art))
                    .background(c.surface2),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist ?: stringResource(R.string.library_missing_row),
                    style = Venx.type.caption,
                    color = c.textFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Hairline()
    }
}

/**
 * The letters down the right edge, and the list behind them.
 *
 * A rail rather than a scrollbar with letters on it: it names the stops, so a person can see that
 * the Arabic block comes first and the Latin block after, and can reach either without scrolling
 * through the other. The rail is drawn from the same list it jumps into, so a stop can never land
 * somewhere the letter is not.
 */
@Composable
private fun JumpRail(
    sections: List<LibrarySection>,
    reduceMotion: Boolean,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sections.size < 2) return
    val c = Venx.colors
    Column(
        // On the right edge, over the end of the rows rather than over their artwork: the rail is
        // a column of letters and a thumb reaches it from the edge, which is the only place a
        // person's thumb already is when they are scrolling.
        // A width of its own, so the letters cannot be laid out past the screen's edge: the rail
        // was sized by its text and the last pixel of it fell outside the row, which the frame
        // showed as a column of half letters against the right edge.
        // 24 wide with 10 clear at the end: the letters sat against the screen edge and the last
        // of them read as clipped even once the rail had a width of its own. A gutter is cheaper
        // than a person wondering whether the letter is a letter.
        modifier
            .fillMaxHeight()
            .width(24.dp)
            .padding(end = 10.dp, top = 8.dp, bottom = 8.dp),
        // Spread over the column's whole height rather than gathered in the middle: a section
        // index that floats in the centre of a short list looks like two letters that fell there,
        // and a person cannot tell whether the top letter is the first section or the middle one.
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (section in sections) {
            Text(
                text = section.label,
                style = Venx.type.micro,
                color = c.textMuted,
                modifier = Modifier
                    .clickable { onJump(section.firstIndex) }
                    .padding(vertical = 1.dp),
            )
        }
    }
}

/**
 * The six orders, behind one control that names the order in force.
 *
 * The menu marks the current one with a tick, the settings screen's answer to "which of these is
 * on" - a menu item cannot fill like a heart, so it gets the mark.
 */
@Composable
private fun SortMenu(sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val c = Venx.colors
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Rounded.Sort,
                contentDescription = stringResource(R.string.library_sort),
                tint = c.textMuted,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (option in LibrarySort.entries) {
                DropdownMenuItem(
                    text = { Text(option.label) },
                    trailingIcon = {
                        if (option == sort) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.settings_selected),
                                tint = c.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    onClick = { open = false; onSort(option) },
                )
            }
        }
    }
}

@Composable
private fun GroupRowItem(group: GroupRow, onClick: () -> Unit) {
    val c = Venx.colors
    val t = Venx.type
    Row(
        Modifier
            .fillMaxWidth()
            .height(VenxSize.rowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = group.title,
                style = t.body,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = group.subtitle,
                style = t.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = c.textFaint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The header of one open group, with the way back to the list it came from. */
@Composable
private fun GroupHeader(
    title: String,
    subtitle: String,
    favourite: Boolean,
    onToggleFavourite: () -> Unit,
    onBack: () -> Unit,
) {
    val c = Venx.colors
    val t = Venx.type
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to the list", tint = c.textMuted)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = t.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = t.caption, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // The whole group at once. A person who likes an album should not have to press eleven
        // hearts to say so, and the filled heart says which way the next press will go.
        IconButton(onClick = onToggleFavourite, modifier = Modifier.size(48.dp)) {
            Icon(
                if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (favourite) {
                    "Remove every song here from favourites"
                } else {
                    "Add every song here to favourites"
                },
                tint = if (favourite) c.accent else c.textMuted,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * What a person can do with the rows they picked.
 *
 * The count comes first because it is the thing that has to be right: a bulk action applies to
 * what this says, and a bar that said "3 selected" while four rows carried a tick would be the
 * one bug in this screen that could change a playlist without being noticed.
 *
 * "Favourite" turns into "Unfavourite" when every picked row is already flagged, the same rule the
 * album header keeps: one control that always does something, never a control that does nothing.
 */
@Composable
private fun SelectionBar(
    count: Int,
    allFavourite: Boolean,
    playlists: List<Pair<String, String>>,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onFavourite: () -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onDone: () -> Unit,
) {
    val c = Venx.colors
    var playlistMenu by remember { mutableStateOf(false) }
    // Glass, with the top corners rounded: it is a sheet that came up over the list, and the
    // list should still be visible under it rather than cut off by a slab.
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp), strength = 0.18f, opacity = 0.78f),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library_selection_count, count),
                style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDone) {
                Text(stringResource(R.string.library_selection_done), color = c.accent)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionAction(stringResource(R.string.library_selection_play_next), onPlayNext)
            SelectionAction(stringResource(R.string.library_selection_queue), onAddToQueue)
            SelectionAction(
                stringResource(
                    if (allFavourite) R.string.library_selection_unfavourite
                    else R.string.library_selection_favourite,
                ),
                onFavourite,
            )
            Box {
                SelectionAction(stringResource(R.string.library_selection_playlist)) { playlistMenu = true }
                DropdownMenu(expanded = playlistMenu, onDismissRequest = { playlistMenu = false }) {
                    if (playlists.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_selection_no_playlists)) },
                            onClick = { playlistMenu = false },
                            enabled = false,
                        )
                    }
                    for ((id, name) in playlists) {
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = { playlistMenu = false; onAddToPlaylist(id) },
                        )
                    }
                }
            }
        }
        Hairline()
    }
}

@Composable
private fun SelectionAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, style = Venx.type.caption, color = Venx.colors.text)
    }
}

