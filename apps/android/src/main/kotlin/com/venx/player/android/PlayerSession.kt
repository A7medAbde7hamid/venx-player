package com.venx.player.android

import com.venx.player.data.M3uImport
import com.venx.player.data.OldBackupImport
import com.venx.player.data.Restore
import com.venx.player.data.RestorePlan
import com.venx.player.model.AccentChoice
import com.venx.player.model.Grouping
import com.venx.player.model.LibraryIndex
import com.venx.player.model.PlayCounter
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.LibrarySort
import com.venx.player.model.librarySortKey
import com.venx.player.model.sortedForLibrary
import com.venx.player.model.RepeatMode
import com.venx.player.model.PlaylistTrack
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.EngineEvent
import com.venx.player.playback.QueueOrigin
import com.venx.player.playback.SleepChoice
import com.venx.player.playback.SleepTimer
import com.venx.player.playback.SleepWatcher
import com.venx.player.playback.sleepRemainingLabel
import com.venx.player.ui.model.Track as UiTrack
import com.venx.player.ui.model.TrackId as UiTrackId
import com.venx.player.ui.state.GroupRow
import com.venx.player.ui.state.LibraryTab
import com.venx.player.model.missingFrom
import com.venx.player.model.snapshotOf
import com.venx.player.ui.state.MissingRow
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.state.ListeningArtistRow
import com.venx.player.ui.state.ListeningTrackRow
import com.venx.player.ui.state.ListeningUiState
import com.venx.player.ui.state.countOf
import com.venx.player.ui.state.PlaybackError
import com.venx.player.ui.state.QueueUiState
import com.venx.player.ui.state.PlaylistEntryUi
import com.venx.player.ui.state.PlaylistRow
import com.venx.player.ui.state.PlaylistUiState
import com.venx.player.ui.state.QueueRow
import com.venx.player.ui.state.PlayerBarState
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.state.libraryUiState
import com.venx.player.ui.state.playerBarState
import com.venx.player.ui.state.playerScreenState
import com.venx.player.lyrics.LyricsResult
import com.venx.player.lyrics.fetch.FetchOutcome
import com.venx.player.lyrics.Timing
import com.venx.player.ui.state.LyricsLookupRun
import com.venx.player.ui.state.LyricsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What the screens read, and the only place the screens' actions reach the real controller.
 *
 * This replaces the standalone module's `PlayerViewModel` and its `FakePlaybackController`.
 * There is no fake behind it: `graph` is the app's own queue machine, Media3 engine and session
 * store, and every action below goes through the same controller the rest of the app uses, so a
 * screen cannot show a state the player is not in.
 *
 * The screen state is derived, not stored: the library, the player bar and the player screen are
 * pure functions of the queue state, the position, the scanned rows and the last failure. That is
 * his design, and it is why there is nothing here to keep in sync by hand.
 */
class PlayerSession(
    private val graph: AppGraph,
    private val scope: CoroutineScope,
) {

    private val rows = MutableStateFlow<List<Track>>(emptyList())
    private val scanning = MutableStateFlow(false)
    /**
     * The uid the app's own commands carry.
     *
     * The queue machine is built with the default app uid of 0 (AppGraph constructs it with no
     * arguments), and shuffle, repeat and reorder are app-only commands: a controller belonging
     * to somebody else may press play, not reorder what this person will hear. This constant is
     * the one place that number is written, so the day the graph is built with a real uid there
     * is one line to change.
     */
    private val APP_UID = 0

    private companion object {
        /**
         * How much the screen shows. Ten songs and five artists is a page a person reads; the
         * whole library sorted by plays is a list they scroll, and the totals at the top already
         * say how much there is.
         */
        const val TOP_SONGS = 10
        const val TOP_ARTISTS = 5
    }

    private val lastError = MutableStateFlow<PlaybackError?>(null)

    private val uiTracks = MutableStateFlow<List<UiTrack>>(emptyList())
    private val uiTracksById = MutableStateFlow<Map<UiTrackId, UiTrack>>(emptyMap())

    /**
     * The order the library list is in, mirrored from the settings so the projection can sort
     * without waiting for a screen to ask.
     */
    private val sortVersion = MutableStateFlow(LibrarySort.TITLE)

    /**
     * Bumped after every recorded play. The rows carry their own count and last-played time, so a
     * play has to re-run the projection that applies them, exactly as a favourite toggle does.
     */
    private val statsVersion = MutableStateFlow(0)

    /** The play-count rule from parity decision 7, one counter for the current play-through. */
    private val playCounter = PlayCounter()

    /**
     * The accent the current cover suggests, when the person asked the app to follow the artwork.
     *
     * Null is a real answer and not a failure: it is what the theme choice asks for, and it is also
     * what a cover with no colour in it gives - a black-and-white sleeve, or a file with no picture.
     * The theme reads null as "keep the palette's own accent", so there is no second flag saying
     * whether the app is in artwork mode: the colour being absent is enough.
     */
    private val artworkAccent = MutableStateFlow<Int?>(null)

    /** The accent the whole app draws in. See [artworkAccent]. */
    val accent: StateFlow<Int?> = artworkAccent

    /** Rows the last scan had and this one did not, for the library to say out loud. */
    private val missing = MutableStateFlow<List<MissingRow>>(emptyList())

    /** What the person has typed. The library reads it; nothing else does. */
    private val query = MutableStateFlow("")

    /**
     * The folded library, built when the scan lands rather than when a key is pressed. Ten
     * thousand titles folded per keystroke is what makes a search feel slow.
     */
    private val index = MutableStateFlow(LibraryIndex.of(emptyList()))

    init {
        // The play counter watches the playhead. It is the only writer of the play counts, and it
        // writes only when the rule says a play happened, so a scrub or a pause costs nothing.
        scope.launch {
            combine(graph.state, graph.controller.position) { state, position ->
                Triple(state.current, state.playing, position.value)
            }
                .collect { (current, playing, positionMs) ->
                    if (current == null) {
                        playCounter.reset()
                        return@collect
                    }
                    val track = graph.track(current) ?: return@collect
                    if (playCounter.observe(current, positionMs, track.duration.value, playing)) {
                        graph.playStats.record(current, System.currentTimeMillis())
                        statsVersion.value++
                    }
                }
        }

        // The sort is applied once, here, rather than in the screen: the list, the search corpus
        // and the queue a row starts all come from this one ordering, so they cannot disagree
        // about which row is where.
        scope.launch {
            // The collation key is built once per distinct string and kept, which is the whole
            // reason sortedForLibrary takes a key function: a few thousand rows sorted by artist
            // would otherwise build a few thousand collation keys on every sort.
            val keys = HashMap<String, String>()
            combine(rows, sortVersion, statsVersion) { list, sort, _ ->
                // The counts are applied before the sort, not inside the screen: the list, the
                // queue a row starts and the "recently played" order all come from here, and an
                // order that lived in a screen would disagree with the one the queue uses.
                val counted = list.map { track ->
                    val stat = graph.playStats.stat(track.id)
                    if (stat == null) track else track.copy(
                        playCount = stat.count,
                        playedAtMs = stat.lastPlayedMs,
                    )
                }
                counted.sortedForLibrary(sort) { text ->
                    keys.getOrPut(text) { librarySortKey(text) { CollationKeys.of(it) } }
                }
            }
                .collect { sorted ->
                    val projected = sorted.map { it.toUiTrack() }
                    uiTracks.value = projected
                    uiTracksById.value = projected.associateBy { it.id }
                    index.value = LibraryIndex.of(sorted)
                }
        }
    }

    /**
     * The listening screen's numbers. Derived from the rows and the counts, so a play shows up
     * here the moment it is recorded and there is no second copy of anything to keep in step.
     */
    val listening: StateFlow<ListeningUiState> = combine(rows, statsVersion) { list, _ ->
        val played = com.venx.player.model.Listening.played(list, graph.playStats.all())
        ListeningUiState(
            totalPlays = com.venx.player.model.Listening.totalPlays(played),
            playedTracks = played.size,
            tracks = played.take(TOP_SONGS).map {
                ListeningTrackRow(
                    title = it.track.title,
                    artist = it.track.artist,
                    plays = it.plays,
                )
            },
            artists = com.venx.player.model.Listening.artists(played).take(TOP_ARTISTS).map {
                ListeningArtistRow(artist = it.artist, plays = it.plays, tracks = it.trackCount)
            },
        )
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        ListeningUiState(0, 0, emptyList(), emptyList()),
    )

    /**
     * The last thing an action had to say, for a row that does something off this screen. Null
     * when there is nothing to say, which is most of the time.
     */
    private val noticeFlow = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = noticeFlow

    /** The one Android screen that grants WRITE_SETTINGS, for the screen that asked. */
    fun ringtonePermissionIntent() = graph.ringtone.permissionIntent()

    fun dismissNotice() {
        noticeFlow.value = null
    }

    /**
     * Set as ringtone: copy the song into the phone's Ringtones, then make it the default.
     *
     * [onNeedsPermission] is the one screen in Android that grants WRITE_SETTINGS. It is called
     * rather than started here so the screen that asked is the screen the person comes back to.
     */
    fun onSetRingtone(track: UiTrack, onNeedsPermission: () -> Unit) {
        scope.launch {
            val core = rows.value.firstOrNull { it.id.raw == track.id.value }
            val source = core?.let { graph.openTrack(it) }
            if (core == null || source == null) {
                noticeFlow.value = "That file is not on the phone any more."
                return@launch
            }
            val name = core.fileName ?: (core.title + ".mp3")
            when (val outcome = graph.ringtone.set(source, name, mimeTypeOf(core.relPath))) {
                is com.venx.player.android.RingtoneSetter.Outcome.Done ->
                    noticeFlow.value = "\"${core.title}\" is now your ringtone."
                is com.venx.player.android.RingtoneSetter.Outcome.NeedsPermission -> {
                    noticeFlow.value = "Allow Venx to change system settings, then set it again."
                    onNeedsPermission()
                }
                is com.venx.player.android.RingtoneSetter.Outcome.Failed ->
                    noticeFlow.value = outcome.reason
                com.venx.player.android.RingtoneSetter.Outcome.Unsupported ->
                    noticeFlow.value = "This phone needs storage access the app does not ask for."
            }
        }
    }

    private fun mimeTypeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "ogg", "opus" -> "audio/ogg"
        "m4a", "aac" -> "audio/mp4"
        else -> "audio/mpeg"
    }

    /** Bumped after every toggle, for the same reason the playlist counter exists. */
    private val favouritesVersion = MutableStateFlow(0)

    /**
     * The flagged ids, as the screen's own id type.
     *
     * A flow of its own so the library can narrow to it without the screen holding a second copy
     * of the library.
     */
    private val favouriteIds: StateFlow<Set<String>> = favouritesVersion
        .map { graph.favourites.all().mapTo(HashSet()) { id -> id.raw } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /**
     * The rows taken out of the library, as the screen's own id type.
     *
     * A flow of its own for the same reason the favourites have one: the list is narrowed here,
     * once, so a hidden row cannot reappear through a second path.
     */
    private val removedFlow = MutableStateFlow<String?>(null)
    private val hiddenVersion = MutableStateFlow(0)
    private val hiddenIds: StateFlow<Set<String>> = hiddenVersion
        .map { graph.hiddenTracks.all().mapTo(HashSet()) { id -> id.raw } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Whether the library is showing favourites only. */
    private val favouritesOnly = MutableStateFlow(false)

    /** The rows the library screen lists, in scan order. */
    val tracks: List<UiTrack> get() = uiTracks.value

    /**
     * The library, narrowed to the favourites when the chip is on.
     *
     * The chip filters the list rather than replacing it: a search typed while the chip is on
     * searches the favourites, which is what the two controls on one screen mean together.
     */
    private val filteredRows = combine(uiTracks, favouriteIds, favouritesOnly, hiddenIds) { tracks, flagged, only, hidden ->
        // Hidden rows leave the list here, before the chip and before a search, so no filter or
        // query can bring one back: "remove from library" means the library no longer lists it.
        val shown = tracks.filter { it.id.value !in hidden }
        if (only) shown.filter { it.id.value in flagged } else shown
    }

    /**
     * The rows the library shows: all of them, or the ones the query matches, in the search's
     * own order. The scan's order is the library's order; a search's order is the search's.
     */
    private val visible = combine(filteredRows, uiTracksById, index, query) { tracks, byId, search, q ->
        if (q.isBlank()) {
            tracks
        } else {
            search.search(q).mapNotNull { byId[UiTrackId(it.id.raw)] }
        }
    }

    /**
     * The code of the last playback error this session saw, for the diagnostics export.
     *
     * A getter rather than a flow: the report is written once, when a person asks, and a report
     * that kept a live subscription to the session's errors would be a report with a lifecycle.
     */
    fun lastErrorCode(): String? = lastError.value?.code?.name

    val library: StateFlow<LibraryUiState> = combine(
        visible, graph.state, scanning, query, missing,
    ) { list, state, isScanning, q, gone ->
        libraryUiState(
            tracks = list,
            state = state.toUiQueueState(),
            scanning = isScanning,
            found = uiTracks.value.size,
            query = q,
            // Read rather than combined: every change to it changes `visible`, so this lambda
            // runs again and the flag is current by the time it is read.
            favouritesOnly = favouritesOnly.value,
            // Only when the whole library is on screen: a search is a question about the songs
            // that are here, and answering it with a song that is not would be noise.
            missing = if (q.isBlank()) gone else emptyList(),
        )
    }.stateIn(scope, SharingStarted.Eagerly, LibraryUiState.Empty)

    /**
     * The queue, in the order it will play, for the screen that lets a row be taken out of it.
     *
     * Rows the library cannot resolve are dropped here rather than shown as blanks: the queue can
     * outlive a rescan that removed a file, and a row nobody can play is not a row to offer.
     */
    val queue: StateFlow<QueueUiState> = combine(graph.state, uiTracksById) { state, byId ->
        if (state.queue.isEmpty()) {
            QueueUiState.Empty
        } else {
            QueueUiState.Rows(
                rows = state.queue.mapIndexedNotNull { index, id ->
                    byId[UiTrackId(id.raw)]?.let { track ->
                        QueueRow(index = index, track = track, isCurrent = index == state.index.value)
                    }
                },
                currentIndex = state.index.value,
                playing = state.playing,
                shuffle = state.shuffle,
                repeat = state.repeat,
                undoTitle = state.lastRemoved?.let { removed -> byId[UiTrackId(removed.track.raw)]?.title },
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, QueueUiState.Empty)

    /**
     * Bumped when the folder the person granted changes. The lookup is keyed on it as well as on
     * the track, because granting a folder changes the answer for the track that is already
     * playing, and nothing else about that track changed.
     */
    private val lyricsEpoch = MutableStateFlow(0)

    /**
     * What the app knows about the granted folder, for the screen's own words.
     *
     * Read off the main thread: deciding whether a grant is still reachable means asking the
     * document provider, and that is a binder call, not something a screen waits on. Until the
     * first answer arrives the screen says [LyricsFolder.Grant.None], which is true in the only
     * sense that matters - nothing has been read yet.
     */
    val lyricsFolder: StateFlow<LyricsFolder.Grant> = lyricsEpoch
        .mapLatest { withContext(Dispatchers.IO) { graph.lyricsGrant } }
        .stateIn(scope, SharingStarted.Eagerly, LyricsFolder.Grant.None)

    /** Look again, after a folder was granted or the person asked for a fresh read. */
    fun reloadLyrics() {
        lyricsEpoch.value += 1
    }

    fun onLyricsFolderChosen(uri: android.net.Uri, resultFlags: Int) {
        graph.saveLyricsFolder(uri, resultFlags)
        reloadLyrics()
    }

    private val lookup = MutableStateFlow<LyricsLookupRun>(LyricsLookupRun.Idle)

    /** What the last hand-asked lookup is doing, for the line under the empty state. */
    val lyricsLookup: StateFlow<LyricsLookupRun> = lookup

    /**
     * Look up the song that is playing because a person asked, not because the library changed.
     *
     * The automatic pass is the app's own business and runs when a scan lands. This is the one
     * place a person can say "now, for this song", and it is what makes the difference between
     * "there are no lyrics" and "nobody has looked" a thing they can act on rather than a thing
     * they have to guess at.
     */
    /**
     * Keep the words the person pasted for the song that is playing.
     *
     * The screen's own quiet line offers this, next to the folder: the automatic fetch is still
     * the way lyrics arrive, and this is the fallback for a song the service does not have.
     */
    fun pasteLyrics(text: String) {
        val id = graph.state.value.current ?: return
        val track = graph.track(id) ?: return
        scope.launch {
            withContext(Dispatchers.IO) { graph.savePastedLyrics(track, text) }
            reloadLyrics()
        }
    }

    fun lookUpLyrics() {
        if (lookup.value is LyricsLookupRun.Looking) return
        val id = graph.state.value.current ?: return
        val track = graph.track(id) ?: return
        lookup.value = LyricsLookupRun.Looking
        scope.launch {
            val outcome = graph.fetchLyricsNow(track)
            lookup.value = LyricsLookupRun.Answered(
                trackId = id.raw,
                found = outcome == FetchOutcome.FETCHED || outcome == FetchOutcome.ALREADY_CACHED,
                failed = outcome == FetchOutcome.UNREACHABLE || outcome == FetchOutcome.DEFERRED_RATE_LIMIT,
            )
            reloadLyrics()
        }
    }

    /**
     * One line for the diagnostics report: how many songs the app has already decided about.
     *
     * Counts only - no song, no file, no folder - and it says so when nothing has been counted
     * since the process started rather than reporting zeros it did not measure.
     */
    fun lyricsTallyLine(): String =
        graph.lyricsTallyNow()?.describe() ?: "lyrics: not counted since launch"

    /**
     * The lyrics for the track that is playing, read from the file beside it.
     *
     * The lookup runs when the current row changes, not on every position tick: a lyric file does
     * not change while a song plays, and re-reading it five times a second would be a file read
     * per tick. The screen follows playback from the times in the lines themselves. It is also
     * keyed on the granted folder, because granting one changes the answer for the track that is
     * already playing and nothing else about that track changed.
     */
    val lyrics: StateFlow<LyricsUiState> = combine(graph.state, uiTracksById, lyricsEpoch) { state, byId, epoch ->
        // The row has to be resolvable before there is a file name to look for. The epoch is part
        // of what is compared, not just what triggers: without it, a folder granted or a fetch
        // finished while a song plays changes the answer and not the track, the pair would be
        // suppressed as unchanged, and the words would not appear until the next song - which is
        // the bug this test found on a device.
        val id = state.current?.takeIf { byId.containsKey(UiTrackId(it.raw)) }
        id to epoch
    }.distinctUntilChanged().mapLatest { (id, _) ->
        val track = id?.let { graph.track(it) } ?: return@mapLatest LyricsUiState.NoTrack
        withContext(Dispatchers.IO) {
            when (val result = graph.lyrics(track)) {
                is LyricsResult.Available -> LyricsUiState.Lines(
                    title = track.title,
                    lines = result.lyrics.lines.map { it.text },
                    starts = result.lyrics.lines.map { it.startMs },
                    synced = result.lyrics.timing == Timing.SYNCED,
                )
                is LyricsResult.Unavailable -> LyricsUiState.None(graph.lyricsStanding(track))
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, LyricsUiState.NoTrack)

    /** The playhead, for a screen that follows it - the lyrics screen highlights the sung line. */
    val position: StateFlow<PositionMs> get() = graph.controller.position

    /**
     * How far the playing song's lyrics are out, as the person set it.
     *
     * Rebuilt from the same three flows the lyrics themselves are, so changing the offset shows
     * immediately and changing the track reads that track's own value.
     */
    val lyricsOffset: StateFlow<Long> = combine(graph.state, uiTracksById, lyricsEpoch) { state, byId, epoch ->
        val id = state.current?.takeIf { byId.containsKey(UiTrackId(it.raw)) }
        (id?.let { graph.track(it) } to epoch)
    }.distinctUntilChanged().mapLatest { (track, _) ->
        withContext(Dispatchers.IO) { track?.let { graph.lyricsOffset(it) } ?: 0L }
    }.stateIn(scope, SharingStarted.Eagerly, 0L)

    /** Move the playing song's lyrics, in milliseconds, and remember it. */
    fun nudgeLyricsTiming(deltaMs: Long) {
        val track = graph.state.value.current?.let { graph.track(it) } ?: return
        graph.setLyricsOffset(track, graph.lyricsOffset(track) + deltaMs)
        reloadLyrics()
    }

    /** Put the playing song's lyrics back where the file says they are. */
    fun resetLyricsTiming() {
        val track = graph.state.value.current?.let { graph.track(it) } ?: return
        graph.setLyricsOffset(track, 0L)
        reloadLyrics()
    }

    /**
     * The library grouped the three ways a person browses it.
     *
     * Built from the same scanned rows the list shows, so a group and the flat list can never
     * disagree about what is in the library. Rebuilt when the scan lands, not per frame.
     */
    val groupings: StateFlow<Map<LibraryTab, List<GroupRow>>> = rows.map { list ->
        fun ids(ids: List<TrackId>): List<String> = ids.map { it.raw }
        mapOf(
            LibraryTab.ALBUMS to Grouping.albums(list).map { group ->
                GroupRow(
                    key = group.key,
                    title = group.album,
                    subtitle = listOfNotNull(group.artist, countOf(group.tracks.size, "track")).joinToString(" · "),
                    trackIds = ids(group.tracks),
                )
            },
            LibraryTab.ARTISTS to Grouping.artists(list).map { group ->
                GroupRow(
                    key = group.artist.lowercase(),
                    title = group.artist,
                    subtitle = "${countOf(group.albumCount, "album")} · ${countOf(group.tracks.size, "track")}",
                    trackIds = ids(group.tracks),
                )
            },
            // Only when the tags carry composers at all: a tab that opens on an empty screen is
            // a promise the library cannot keep.
            LibraryTab.COMPOSERS to Grouping.composers(list).map { group ->
                GroupRow(
                    key = group.composer.lowercase(),
                    title = group.composer,
                    subtitle = "${countOf(group.albumCount, "album")} · ${countOf(group.tracks.size, "track")}",
                    trackIds = ids(group.tracks),
                )
            },
            LibraryTab.GENRES to Grouping.genres(list).map { group ->
                GroupRow(
                    key = group.genre.lowercase(),
                    title = group.genre,
                    subtitle = "${countOf(group.artistCount, "artist")} · ${countOf(group.tracks.size, "track")}",
                    trackIds = ids(group.tracks),
                )
            },
            LibraryTab.FOLDERS to Grouping.folders(list).map { group ->
                GroupRow(
                    key = group.folder,
                    title = group.name,
                    subtitle = countOf(group.tracks.size, "track"),
                    trackIds = ids(group.tracks),
                )
            },
        )
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val playerBar: StateFlow<PlayerBarState?> = combine(
        graph.state, graph.controller.position, uiTracksById,
    ) { state, position, byId ->
        playerBarState(
            state = state.toUiQueueState(),
            position = com.venx.player.ui.model.PositionMs(position.value),
            tracks = byId,
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val playerScreen: StateFlow<PlayerScreenState?> = combine(
        graph.state, graph.controller.position, uiTracksById, lastError,
    ) { state, position, byId, error ->
        playerScreenState(
            state = state.toUiQueueState(),
            position = com.venx.player.ui.model.PositionMs(position.value),
            tracks = byId,
            error = error,
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * The sleep timer. The countdown lives in the core as a plain object with time handed in, and
     * this class only ticks it once a second and shows what it says. The pause goes through the
     * same controller as every other transport action, so a timer that ends leaves the app in the
     * state a person would reach by pressing pause themselves.
     */
    private val sleepTimer = SleepTimer()
    private val sleepWatcher = SleepWatcher(sleepTimer) { graph.controller.pause() }
    private val sleepLabel = MutableStateFlow<String?>(null)

    /** How long is left, as the player shows it, or null when no timer is running. */
    val sleep: StateFlow<String?> = sleepLabel

    private val volumeLevel = MutableStateFlow(graph.volume.level())

    /** The phone's media volume, 0f to 1f, as the settings slider shows it. */
    val volume: StateFlow<Float> = volumeLevel

    /**
     * Moves the system stream and then reads the level back rather than trusting the value that
     * was asked for: a phone in Do Not Disturb will refuse, and the slider must show what the
     * phone actually did instead of what the finger said.
     */
    fun onSetVolume(fraction: Float) {
        volumeLevel.value = graph.volume.setLevel(fraction)
    }

    /** The ticker, alive only while a countdown is. Null means nothing is running. */
    private var sleepTicker: Job? = null

    fun onSetSleep(choice: SleepChoice) {
        sleepTicker?.cancel()
        sleepTicker = null
        sleepTimer.start(choice, System.currentTimeMillis())
        sleepLabel.value = sleepTimer.remainingMs(System.currentTimeMillis())
            ?.let(::sleepRemainingLabel)
        if (!sleepTimer.active) return
        // The ticker exists only while the countdown does. A coroutine waking once a second for
        // the life of the app is a cost that never shows up in a test and always shows up in a
        // battery report, and the case it would cost most in is the one this feature is for: a
        // phone playing for hours with the screen off.
        sleepTicker = scope.launch {
            while (true) {
                delay(1_000)
                val now = System.currentTimeMillis()
                val fired = sleepWatcher.tick(now)
                sleepLabel.value = sleepTimer.remainingMs(now)?.let(::sleepRemainingLabel)
                // Fired, or cancelled from under it: either way this tick was the last one.
                if (fired || !sleepTimer.active) break
            }
        }
    }

    fun onCancelSleep() {
        sleepTicker?.cancel()
        sleepTicker = null
        sleepTimer.cancel()
        sleepLabel.value = null
    }

    init {
        // A failure from the engine becomes the player screen's error card. The screen offers one
        // action for it (skip), and dismissing it clears the card without touching the queue.
        scope.launch {
            graph.controller.failures.collect { failure ->
                lastError.value = PlaybackError(
                    code = failure.code.toUiErrorCode(),
                    detail = failure.trackId.raw,
                    retryable = false,
                )
            }
        }
    }

    /** Typing, as it arrives. No debounce: the index is built, so a search is a millisecond. */
    fun onQueryChange(text: String) {
        query.value = text
    }

    fun onScanStarted() {
        scanning.value = true
    }

    fun onLibraryScanned(found: List<Track>) {
        rows.value = found
        scanning.value = false
        // What the last scan had and this one does not. Read before the snapshot is replaced,
        // and written after, so the two are never the same list.
        scope.launch {
            val previous = graph.librarySnapshot.load()
            missing.value = missingFrom(previous, found.map { it.id }).map {
                MissingRow(id = it.id.raw, title = it.title, artist = it.artist)
            }
            graph.librarySnapshot.save(snapshotOf(found))
        }
        // Off the scan's own thread: resolving the rows asks the controller to prepare, which
        // talks to the engine.
        scope.launch {
            graph.remember(found)
            // The policy's first network case: lyrics for a song that has none, without asking.
            // It is silent by construction - the fetcher returns a value for every outcome and
            // there is no error state for a screen to show - and the cache is what keeps it to
            // one request per song.
            val report = graph.fetchMissingLyrics(found)
            if (report.requests > 0) reloadLyrics()
        }
    }

    fun play(track: UiTrack) {
        // The same ordering the screen is showing, so the queue starts at the row that was
        // tapped rather than at that row's position in the scan's own order.
        val queue = rows.value.sortedForLibrary(sortVersion.value) { text ->
            librarySortKey(text) { CollationKeys.of(it) }
        }
        val index = queue.indexOfFirst { it.id.raw == track.id.value }
        if (index < 0) return
        scope.launch {
            graph.controller.set(queue, QueueIndex(index), QueueOrigin.App)
            graph.controller.play()
        }
    }

    fun togglePlay() {
        scope.launch {
            if (graph.state.value.playing) graph.controller.pause() else graph.controller.play()
        }
    }

    fun next() {
        scope.launch { graph.controller.next() }
    }

    fun previous() {
        scope.launch { graph.controller.previous() }
    }

    fun seekTo(positionMs: Long) {
        scope.launch { graph.controller.seekTo(com.venx.player.model.PositionMs(positionMs)) }
    }

    /** R12: out of the queue, and into the row that takes its place if it was the current one. */
    fun removeAt(index: Int) {
        scope.launch { graph.controller.remove(QueueIndex(index)) }
    }

    /**
     * R11: moves a row. The queue screen reorders by an explicit move in the row's own menu, the
     * same way the playlist screen does, so the gesture is reachable with a screen reader and
     * provable in a test.
     */
    fun moveQueueRow(from: Int, to: Int) {
        scope.launch { graph.controller.move(QueueIndex(from), QueueIndex(to), APP_UID) }
    }

    /** Puts the last removed row back where it was. */
    fun undoRemove() {
        scope.launch { graph.controller.undoRemove() }
    }

    /** R10: shuffle on or off, from the queue screen. */
    fun setShuffle(on: Boolean) {
        scope.launch { graph.controller.setShuffle(on, APP_UID) }
    }

    /**
     * R4 with 4.9: the playback rate. App-only, so it goes through the controller's own door with
     * the app's uid, exactly as shuffle and repeat do.
     */
    fun onSetSpeed(rate: Float) {
        scope.launch { graph.controller.setSpeed(PlaybackRate(rate), APP_UID) }
    }

    /** R7: the three repeat modes, in the order a person expects to walk through them. */
    fun cycleRepeat() {
        val next = when (repeatMode()) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        scope.launch { graph.controller.setRepeat(next, APP_UID) }
    }

    private fun repeatMode(): RepeatMode =
        (queue.value as? QueueUiState.Rows)?.repeat ?: RepeatMode.OFF

    /**
     * R6: this track plays next, without touching what is playing now.
     *
     * The row comes from the scan's own list rather than from the screen's projection: the queue
     * holds the track the player was handed, and a second copy built from a view model would be a
     * queue row that cannot be prepared.
     */
    fun playNext(track: UiTrack) {
        val row = rows.value.firstOrNull { it.id.raw == track.id.value } ?: return
        scope.launch { graph.controller.insert(row) }
    }

    /** And this one plays last. */
    fun addToQueue(track: UiTrack) {
        val row = rows.value.firstOrNull { it.id.raw == track.id.value } ?: return
        scope.launch { graph.controller.append(row) }
    }

    // ---- Selection -------------------------------------------------------------------------

    /**
     * The rows a bulk action will apply to, as the screen's own ids.
     *
     * Kept here rather than in the screen because every action it feeds - the queue, the
     * favourites file, a playlist - is a command through the session, and a selection that lived
     * in a screen would have to be handed back for each one.
     */
    private val selection = MutableStateFlow<Set<String>>(emptySet())

    val selected: StateFlow<Set<String>> = selection

    /** Long-pressing a row's menu offers this: the row becomes the first of a selection. */
    fun startSelection(track: UiTrack) {
        selection.value = setOf(track.id.value)
    }

    /** A tap in selection mode. The last row leaving the selection leaves the mode. */
    fun toggleSelection(track: UiTrack) {
        val id = track.id.value
        val now = if (id in selection.value) selection.value - id else selection.value + id
        selection.value = now
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    /** The rows in the selection, in the order the library holds them. */
    private fun selectedRows(): List<Track> {
        val ids = selection.value
        if (ids.isEmpty()) return emptyList()
        return rows.value.filter { it.id.raw in ids }
    }

    /** All of them play next, in library order, in one command each but one coroutine. */
    fun onBulkPlayNext() {
        val chosen = selectedRows()
        if (chosen.isEmpty()) return
        scope.launch {
            for (row in chosen) graph.controller.insert(row)
            selection.value = emptySet()
        }
    }

    /** All of them at the end of the queue. */
    fun onBulkAddToQueue() {
        val chosen = selectedRows()
        if (chosen.isEmpty()) return
        scope.launch {
            for (row in chosen) graph.controller.append(row)
            selection.value = emptySet()
        }
    }

    /**
     * The whole selection flagged, or unflagged when every row in it already is.
     *
     * One write, not one per row: see [com.venx.player.data.FavouritesBook.setAll].
     */
    fun onBulkFavourite() {
        val chosen = selectedRows()
        if (chosen.isEmpty()) return
        val allFlagged = chosen.all { graph.favourites.isFavourite(it.id) }
        scope.launch {
            graph.favourites.setAll(chosen.map { it.id }, !allFlagged)
            favouritesVersion.value++
            selection.value = emptySet()
        }
    }

    /** The whole selection into one playlist, at the end, in the order the library holds them. */
    fun onBulkAddToPlaylist(playlistId: String) {
        val chosen = selectedRows()
        if (chosen.isEmpty()) return
        scope.launch {
            val entries = chosen.map { PlaylistTrack(it.id, it.title) }
            if (graph.playlists.add(playlistId, entries) != null) playlistVersion.value++
            selection.value = emptySet()
        }
    }

    /** Jump to a row and play it: the queue screen's other action. */
    fun playAt(index: Int) {
        scope.launch {
            graph.controller.jumpTo(QueueIndex(index))
            graph.controller.play()
        }
    }

    fun dismissError() {
        lastError.value = null
    }

    // ---- Playlists -------------------------------------------------------------------------

    /** Which playlist the surface is showing. Null is the list of playlists. */
    private val openPlaylist = MutableStateFlow<String?>(null)

    /**
     * Bumped after every playlist change.
     *
     * The book keeps the playlists and is not a flow - it is a small file and the operations are
     * suspend - so the screens watch this instead. One counter for the whole surface is enough
     * because every change republishes the same two things: the list and, if one is open, its
     * rows.
     */
    private val playlistVersion = MutableStateFlow(0)

    val playlists: StateFlow<PlaylistUiState> =
        combine(playlistVersion, openPlaylist, uiTracksById) { _, openId, byId ->
            val all = graph.playlists.all()
            if (openId == null) {
                if (all.isEmpty()) {
                    PlaylistUiState.Empty
                } else {
                    PlaylistUiState.Rows(all.map { PlaylistRow(it.id, it.name, it.tracks.size) })
                }
            } else {
                val playlist = all.firstOrNull { it.id == openId }
                if (playlist == null) {
                    // Deleted while it was open, or a stale id from a restored screen: the list
                    // is the honest answer, not a blank screen with a name on it.
                    PlaylistUiState.Empty
                } else {
                    // Every entry, resolved or not. The label travels with the entry so a dead
                    // row can still say what it used to be.
                    val entries = playlist.tracks.mapIndexed { index, entry ->
                        val track = byId[UiTrackId(entry.id.raw)]
                        PlaylistEntryUi(
                            index = index,
                            label = entry.label ?: track?.title.orEmpty(),
                            track = track,
                        )
                    }
                    PlaylistUiState.Open(
                        id = playlist.id,
                        name = playlist.name,
                        entries = entries,
                    )
                }
            }
        }.stateIn(scope, SharingStarted.Eagerly, PlaylistUiState.Empty)

    // ---- Settings --------------------------------------------------------------------------

    private val settingsVersion = MutableStateFlow(0)

    val settings: StateFlow<com.venx.player.model.AppSettings> = settingsVersion
        .map { graph.settings.current() }
        .stateIn(scope, SharingStarted.Eagerly, com.venx.player.model.AppSettings())

    /**
     * The accent follows the cover of what is playing, when that is what was asked for.
     *
     * Declared after [settings] on purpose, and started here rather than in the init block: the
     * collector reads that flow, and a collector started before the flow it reads exists is a null
     * at the first emission - which is a crash at launch, and was: the app died on every start
     * with a NullPointerException inside this map, before any screen drew.
     *
     * The colour is computed once per album and then remembered: the extraction reads pixels, and
     * the same sleeve comes back every time the album plays.
     */
    private fun startAccentCollector() {
        scope.launch {
            combine(
                graph.state.map { it.current }.distinctUntilChanged(),
                settings.map { it.accent }.distinctUntilChanged(),
            ) { current, choice -> current to choice }
                .collectLatest { (current, choice) ->
                    if (choice != AccentChoice.ARTWORK) {
                        artworkAccent.value = null
                        return@collectLatest
                    }
                    val track = current?.let { graph.track(it) }
                    if (track == null) {
                        artworkAccent.value = null
                        return@collectLatest
                    }
                    val key = Grouping.albumKeyOf(track)
                    val remembered = key?.let { graph.accents.get(it) }
                    if (remembered != null) {
                        artworkAccent.value = remembered
                        return@collectLatest
                    }
                    val color = graph.accentOf(track)
                    if (color != null && key != null) graph.accents.put(key, color)
                    artworkAccent.value = color
                }
        }
    }

    /** The library's order, remembered like the theme and the language. */
    fun onSetLibrarySort(sort: LibrarySort) {
        scope.launch {
            graph.settings.setLibrarySort(sort)
            settingsVersion.value++
        }
    }

    /** The shape of the seek band. Persisted, because a shape lost on relaunch is a question asked twice. */
    fun onSetSeekStyle(style: com.venx.player.model.SeekStyle) {
        scope.launch {
            graph.settings.setSeekStyle(style)
            settingsVersion.value++
        }
    }

    /**
     * This phone's backup as text.
     *
     * Reading the library rows here rather than in the caller keeps the one thing that could be
     * wrong about a backup - which rows it names - next to the code that knows what a row is.
     */
    suspend fun backupText(): String = BackupWork.writeText(graph, System.currentTimeMillis())

    /**
     * What restoring [backup] would add, worked out against this phone before anything is written.
     *
     * The plan is shown before it is applied: a restore writes into data the person did not make
     * on this phone, and a person restoring a backup is usually already having a bad day.
     */
    fun restorePlan(backup: com.venx.player.model.Backup): RestorePlan = Restore.plan(
        backup = backup,
        library = graph.rows(),
        currentFavourites = graph.favourites.all(),
        currentPlaylistNames = graph.playlists.all().map { it.name },
        currentPlays = graph.playStats.all().associate { it.trackId to it.count },
        currentAccents = graph.accents.all(),
        currentSettings = graph.settings.current(),
    )

    /** Applies a plan the person has seen. Everything in it is additive. */
    suspend fun applyRestore(plan: RestorePlan) {
        BackupWork.apply(graph, plan)
        favouritesVersion.value++
        playlistVersion.value++
        statsVersion.value++
        settingsVersion.value++
    }

    /**
     * Where the accent comes from: the palette, or the cover of what is playing.
     *
     * Persisted for the same reason as the seek shape - a theme that forgets itself on relaunch is
     * a question asked twice - and the value takes effect at once because the theme is read from
     * this same flow above the first composition.
     */
    fun onSetAccent(choice: AccentChoice) {
        scope.launch {
            graph.settings.setAccent(choice)
            settingsVersion.value++
        }
    }

    fun onSetTheme(theme: com.venx.player.model.ThemeChoice) {
        scope.launch {
            graph.settings.setTheme(theme)
            settingsVersion.value++
        }
    }

    fun onSetLanguage(language: com.venx.player.model.LanguageChoice) {
        scope.launch {
            graph.settings.setLanguage(language)
            settingsVersion.value++
        }
    }

    fun onSetReduceMotion(reduced: Boolean) {
        scope.launch {
            graph.settings.setReduceMotion(reduced)
            settingsVersion.value++
        }
    }

    // ---- Favourites ------------------------------------------------------------------------

    /** The flagged tracks, as the screen's own ids. A set: the list's order comes from the library. */
    init {
        // Declared after `settings`, so the collector cannot run before the flow it reads exists.
        // A restore therefore lands here and the library is in the stored order on the first frame.
        scope.launch { settings.collect { sortVersion.value = it.librarySort } }
        startAccentCollector()
    }

    /**
     * Take a row out of the library.
     *
     * The file is not touched - this is the app's own list, not the phone's storage - and the
     * removal is offered back for undo straight away, because a list that loses a row with no way
     * to put it back is a list a person stops trusting.
     */
    fun removeFromLibrary(id: String) {
        val trackId = TrackId(id)
        val title = graph.track(trackId)?.title ?: "That song"
        scope.launch {
            if (graph.hiddenTracks.hide(trackId)) {
                hiddenVersion.value++
                removedFlow.value = id
            }
        }
    }

    /** Puts the last removed row back. The undo the notice offers. */
    fun undoRemoveFromLibrary(id: String) {
        scope.launch {
            if (graph.hiddenTracks.unhide(TrackId(id))) {
                hiddenVersion.value++
                removedFlow.value = null
            }
        }
    }

    /** The row just removed, by id, while its undo is still on offer. */
    /**
     * The songs the library holds twice, recomputed when the library or the hidden rows change.
     *
     * Read rather than stored: a duplicate is a fact about the rows that are visible right now,
     * so a row removed a moment ago cannot be offered for removal again.
     */
    val duplicates: StateFlow<List<com.venx.player.data.Duplicates.Group>> =
        combine(rows, hiddenVersion) { list, _ ->
            com.venx.player.data.Duplicates.find(list.filter { !graph.hiddenTracks.isHidden(it.id) })
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val removedId: StateFlow<String?> = removedFlow

    /** What that row is called, for the bar that offers it back. */
    val removedTitle: StateFlow<String?> = removedFlow
        .map { id -> id?.let { graph.track(TrackId(it))?.title } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Puts back the row the bar is offering. */
    fun undoLastRemoval() {
        val id = removedFlow.value ?: return
        undoRemoveFromLibrary(id)
    }

    val favourites: StateFlow<Set<UiTrackId>> = favouriteIds
        .map { ids -> ids.mapTo(HashSet()) { UiTrackId(it) } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    fun onToggleFavouritesFilter() {
        favouritesOnly.value = !favouritesOnly.value
    }

    /** How many tracks are flagged, for the chip's count. */
    val favouriteCount: StateFlow<Int> = favouriteIds
        .map { it.size }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    val showingFavourites: StateFlow<Boolean> = favouritesOnly

    /**
     * A whole group at once: an album, an artist or a folder. Every row is set to the same answer
     * rather than flipped, so pressing it twice on a group that was half-favourited lands where
     * the heart says it will.
     */
    fun onSetGroupFavourite(ids: List<String>, favourite: Boolean) {
        scope.launch {
            for (id in ids) {
                graph.favourites.set(com.venx.player.model.TrackId(id), favourite)
            }
            favouritesVersion.value++
        }
    }

    fun onToggleFavourite(track: UiTrack) {
        scope.launch {
            graph.favourites.toggle(com.venx.player.model.TrackId(track.id.value))
            favouritesVersion.value++
        }
    }

    fun onOpenPlaylist(id: String) {
        openPlaylist.value = id
    }

    fun onClosePlaylist() {
        openPlaylist.value = null
    }

    /** Creates a playlist and opens it: a new playlist with no rows is a thing to fill, not a name. */
    fun onCreatePlaylist(name: String) {
        scope.launch {
            val created = graph.playlists.create(name) ?: return@launch
            playlistVersion.value++
            openPlaylist.value = created.id
        }
    }

    /**
     * A playlist from a `.m3u` or `.m3u8` file the person picked.
     *
     * The file is the person's own, read through the system's picker, and nothing about it goes
     * anywhere else. Every line is kept: a line whose file is not on this phone becomes a row
     * with a label and no track, the same way a playlist entry whose file went is kept, because
     * an import that quietly drops half a list is worse than one that says what it could not find.
     */
    /**
     * The old app's own backup file, read for the two things the parity row promises: favourites
     * and playlists, in the order they were made.
     *
     * Nothing else in the file is taken. Settings, play counts, months and covers stay where they
     * are, because a narrower import is one a person can check against what they remember, and a
     * file that is not a version-1 VENX backup is refused rather than guessed at.
     */
    fun importOldBackup(fileName: String, text: String?) {
        if (text == null) {
            noticeFlow.value = "That file could not be read."
            return
        }
        val backup = OldBackupImport.read(text)
        if (backup == null) {
            noticeFlow.value = "That is not a backup this app can read."
            return
        }
        scope.launch {
            val plan = withContext(Dispatchers.Default) { OldBackupImport.plan(backup, graph.rows()) }
            if (plan.isEmpty) {
                noticeFlow.value = "That backup names no song this phone has."
                return@launch
            }
            if (plan.favourites.isNotEmpty()) {
                graph.favourites.setAll(plan.favourites, true)
                favouritesVersion.value++
            }
            val existing = graph.playlists.all().map { it.name }.toSet()
            var created = 0
            for (playlist in plan.playlists) {
                // A playlist whose name is already here is left alone: merging two playlists
                // with one name would make a third that nobody made.
                if (playlist.name in existing) continue
                val at = System.currentTimeMillis()
                if (graph.playlists.import(playlist.name, playlist.entries, at, at) != null) created++
            }
            if (created > 0) playlistVersion.value++
            noticeFlow.value = buildString {
                append("Imported ${plan.favourites.size} favourites and $created playlists.")
                if (plan.missingEntries > 0) {
                    append(" ${plan.missingEntries} entries had no file on this phone and kept their names.")
                }
            }
        }
    }

    fun importPlaylist(fileName: String, text: String?) {
        if (text == null) {
            noticeFlow.value = "That file could not be read."
            return
        }
        scope.launch {
            val entries = M3uImport.parse(text)
            if (entries.isEmpty()) {
                noticeFlow.value = "That file names no songs."
                return@launch
            }
            val matches = withContext(Dispatchers.Default) { M3uImport.match(entries, graph.rows()) }
            val rows = M3uImport.toPlaylistTracks(matches)
            val missing = matches.count { it.track == null }
            val name = fileName.substringBeforeLast('.').ifBlank { "Imported playlist" }
            val at = System.currentTimeMillis()
            val created = graph.playlists.import(name, rows, at, at)
            if (created == null) {
                noticeFlow.value = "That playlist could not be created."
                return@launch
            }
            playlistVersion.value++
            openPlaylist.value = created.id
            noticeFlow.value = if (missing == 0) {
                "Imported ${rows.size} songs from $fileName."
            } else {
                "Imported ${rows.size} songs from $fileName; $missing lines had no file on this phone."
            }
        }
    }

    fun onRenamePlaylist(id: String, name: String) {
        scope.launch {
            if (graph.playlists.rename(id, name) != null) playlistVersion.value++
        }
    }

    fun onDeletePlaylist(id: String) {
        scope.launch {
            if (graph.playlists.delete(id)) {
                if (openPlaylist.value == id) openPlaylist.value = null
                playlistVersion.value++
            }
        }
    }

    /** Adds the given library rows to the end of a playlist, in the order they were given. */
    fun onAddToPlaylist(id: String, tracks: List<UiTrack>) {
        scope.launch {
            // The title at the moment it was added is what the entry keeps, so the row is still
            // recognisable if the file goes later.
            val entries = tracks.map {
                com.venx.player.model.PlaylistTrack(
                    id = com.venx.player.model.TrackId(it.id.value),
                    label = it.title,
                )
            }
            if (graph.playlists.add(id, entries) != null) playlistVersion.value++
        }
    }

    /**
     * What the last playlist change took, as a line a person can read.
     *
     * Rebuilt from the book whenever the playlists change, so the bar and the store cannot
     * disagree about whether there is anything to put back.
     */
    val playlistUndo: StateFlow<String?> = playlistVersion.map {
        when (val undo = graph.playlists.undoable) {
            null -> null
            is com.venx.player.data.PlaylistUndo.EntryRemoved ->
                undo.entry.label ?: uiTracksById.value[UiTrackId(undo.entry.id.raw)]?.title ?: "that track"
            is com.venx.player.data.PlaylistUndo.PlaylistDeleted -> undo.playlist.name
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Puts back what the last playlist removal or delete took. */
    fun undoPlaylistChange() {
        scope.launch {
            if (graph.playlists.undo()) playlistVersion.value++
        }
    }

    fun onRemoveFromPlaylist(id: String, index: Int) {
        scope.launch {
            if (graph.playlists.removeAt(id, index) != null) playlistVersion.value++
        }
    }

    fun onMoveInPlaylist(id: String, from: Int, to: Int) {
        scope.launch {
            if (graph.playlists.move(id, from, to) != null) playlistVersion.value++
        }
    }

    /**
     * Plays a playlist from its first row.
     *
     * The queue is a copy of the list, not a reference to it: editing the playlist while it
     * plays changes the playlist and leaves what is playing alone, which is what the behaviour
     * spec asks for and what a person expects when they tidy a list mid-album.
     */
    fun onPlayPlaylist(id: String) {
        val playlist = graph.playlists.byId(id) ?: return
        val byId = rows.value.associateBy { it.id.raw }
        // Entries whose file has gone are skipped: they are visible on the screen, so a skip is
        // not a surprise, and a playlist that refused to play because one song was missing would
        // be worse than one that plays the rest.
        val tracks = playlist.tracks.mapNotNull { byId[it.id.raw] }
        if (tracks.isEmpty()) return
        scope.launch {
            graph.controller.set(tracks, QueueIndex(0), QueueOrigin.App)
            graph.controller.play()
        }
    }
}
