package com.venx.player.android

import android.content.Context
import com.venx.player.data.FileHiddenTracksStore
import com.venx.player.data.HiddenTracksBook
import com.venx.player.data.FavouritesBook
import com.venx.player.data.AccentBook
import com.venx.player.data.FileAccentStore
import com.venx.player.data.FileFavouritesStore
import com.venx.player.data.FilePlayStatsStore
import com.venx.player.data.PlayStatsBook
import com.venx.player.data.FilePastedLyricsStore
import com.venx.player.data.FilePlaylistStore
import com.venx.player.data.PastedLyricsStore
import com.venx.player.data.FileLibrarySnapshotStore
import com.venx.player.data.FileSettingsStore
import com.venx.player.data.SettingsBook
import com.venx.player.data.PlaylistBook
import com.venx.player.model.QueueState
import com.venx.player.model.Accent
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.PlaybackController
import com.venx.player.playback.QueueMachine
import com.venx.player.playback.QueueStore
import com.venx.player.playback.SessionPersister
import com.venx.player.lyrics.LyricsRequest
import com.venx.player.lyrics.LyricsResult
import com.venx.player.lyrics.LyricsStanding
import com.venx.player.lyrics.fetch.FetchOutcome
import com.venx.player.lyrics.fetch.LyricsTally
import com.venx.player.lyrics.UnavailableReason
import com.venx.player.lyrics.SidecarDirectory
import com.venx.player.lyrics.SidecarLyricsReader
import com.venx.player.lyrics.fetch.AutoLyricsFetcher
import com.venx.player.lyrics.fetch.BatchReport
import com.venx.player.lyrics.fetch.CachedLyrics
import com.venx.player.lyrics.fetch.FetchPolicy
import com.venx.player.lyrics.fetch.FileLyricsCache
import com.venx.player.lyrics.fetch.FileLyricsOffsets
import com.venx.player.lyrics.fetch.LyricsOffsets
import com.venx.player.lyrics.fetch.LrclibLyricsSource
import com.venx.player.lyrics.fetch.LyricsCache
import com.venx.player.lyrics.fetch.LyricsQuery
import com.venx.player.lyrics.fetch.SongForLyrics
import com.venx.player.lyrics.net.HttpUrlConnectionTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's one of each: the queue machine, the engine behind it, the controller that
 * joins them, and the store that survives the process (P1-C13, P1-C7).
 *
 * [start] is the launch order and it matters: the controller subscribes to the engine
 * before anything is prepared, the saved session is applied through the machine's own
 * gate, and only then does the persister begin writing. Restoring after a command would
 * overwrite what the user asked for; persisting before the restore would overwrite the
 * session with the empty queue a launch starts from.
 */
class AppGraph(private val context: Context, private val scope: CoroutineScope) {

    private val machine = QueueMachine()
    private val engine = Media3AudioEngine(context, scope)
    private val tracks = ConcurrentHashMap<TrackId, Track>()

    // The interface core:data's SQLDelight store also satisfies; see FileQueueStore for
    // why this slice persists to a file instead.
    val store: QueueStore = FileQueueStore(context)
    val controller = PlaybackController(machine, engine, { id -> tracks[id] }, scope)

    /** The phone's own media volume, which the app's slider moves rather than duplicating. */
    val volume = SystemVolume(context)
    val persister = SessionPersister(machine, store, scope)

    /** What the screen renders. */
    val state: StateFlow<QueueState> get() = machine.state

    /**
     * Rows resolved by [remember] so the controller can prepare what the list shows.
     *
     * The scan landing is the moment a queue restored before it can finally be prepared: a
     * saved session names rows by id, and until the library has those rows the controller has
     * nothing to hand the engine. That is why this asks the controller to look again rather
     * than only filling the map - a cold start would otherwise come back at the saved row and
     * do nothing with it until the person pressed something.
     */
    suspend fun remember(list: List<Track>) {
        list.forEach { tracks[it.id] = it }
        controller.rowsResolved()
    }

    /**
     * The row behind a queue entry. The machine knows a track by id; only the library knows
     * what to call it, so anything that renders a current track asks here rather than printing
     * the id. A missing row is null, not an exception: the queue can outlive a rescan that
     * dropped the file.
     */
    fun track(id: TrackId): Track? = tracks[id]

    /** Every row the last scan remembered. A backup writes these down; nothing else needs them all. */
    fun rows(): List<Track> = tracks.values.toList()
    /**
     * The accent the row's own cover suggests, or null when the cover has no colour worth taking.
     *
     * The picture is decoded small on purpose: the rule samples every sixteenth pixel, so a
     * hundred-pixel cover gives it the same answer as the two-thousand-pixel original and costs a
     * fraction of the memory. The decode itself is [ArtworkLoader]'s, which already keeps covers in
     * a cache - asking it for a small copy is a miss once per album, not once per play.
     */
    suspend fun accentOf(track: Track): Int? {
        val bitmap = ArtworkLoader.load(context, TrackUris.uriOf(track).toString(), ACCENT_SAMPLE_PX)
            ?: return null
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return Accent.from(pixels, width, height)
    }

    private companion object {
        /** Small enough to be cheap, large enough that the stride still has pixels to look at. */
        const val ACCENT_SAMPLE_PX = 96
    }

    private val lyricsReader = SidecarLyricsReader()

    /** The folder the person granted for lyrics, and whether it can still be read. */
    val lyricsGrant: LyricsFolder.Grant get() = LyricsFolder.state(context)

    /** Remembers a folder the person picked, so the next lookup can reach their lyrics. */
    fun saveLyricsFolder(uri: android.net.Uri, resultFlags: Int): Boolean =
        LyricsFolder.save(context, uri, resultFlags)

    /**
     * The sidecar lyrics beside a track's audio file, or the ordinary "none" the reader returns.
     *
     * The reader is handed a folder and nothing else, and the folder is resolved by
     * [SidecarLookup] on this device. Nothing here reaches a network: local files only, which is
     * the whole of the lyrics scope for this build.
     */
    fun lyrics(track: Track): LyricsResult {
        // Words the person pasted themselves come first. They typed them for this song, which is
        // a stronger statement about what should be on the screen than any file the app finds.
        pastedLyricsFor(track)?.let { return it }
        val local = sidecarLyrics(track)
        if (local is LyricsResult.Available) return local
        // A file beside the song wins, and a fetched one is what is left. Both go through the
        // same reader, so a fetched file is parsed, checked for quality and checked against the
        // track exactly as a sidecar is - the network does not get a shortcut past those.
        return cachedLyrics(track) ?: local
    }

    /** Words pasted by hand, kept one file per song in the app's own storage. */
    val pastedLyrics: PastedLyricsStore by lazy {
        FilePastedLyricsStore(File(context.filesDir, "lyrics/pasted"))
    }

    /**
     * Keep the words the person pasted, or forget them when the text is empty.
     *
     * Returns true when something was written. The lyrics screen reloads its own state; nothing
     * here decides what the screen shows.
     */
    fun savePastedLyrics(track: Track, text: String): Boolean {
        val body = text.trimEnd()
        if (body.isBlank()) {
            pastedLyrics.delete(track.id.raw)
            return false
        }
        pastedLyrics.write(track.id.raw, body + "\n")
        return true
    }

    /**
     * The pasted words, read through the same reader a sidecar goes through: the same parsing,
     * the same timing, the same offset. What is skipped is only the "does this look like lyrics"
     * gate, because a person who pasted them has already answered that.
     */
    private fun pastedLyricsFor(track: Track): LyricsResult? {
        val text = pastedLyrics.read(track.id.raw) ?: return null
        if (text.isBlank()) return null
        val name = track.fileName ?: return null
        val base = name.substringBeforeLast('.', name)
        val pastedName = base + if (text.trimStart().startsWith("[")) ".lrc" else ".txt"
        val directory = object : SidecarDirectory {
            override fun entries(): List<String> = listOf(pastedName)
            override fun readText(entryName: String): String? = if (entryName == pastedName) text else null
        }
        val request = LyricsRequest(
            fileName = name,
            title = track.title,
            artist = track.artist,
            durationMs = track.duration.value,
        )
        return lyricsReader.read(request, directory)
    }

    private fun sidecarLyrics(track: Track): LyricsResult {
        val name = track.fileName ?: return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)
        val directory = SidecarLookup.directory(context, track)
            ?: return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)
        val request = LyricsRequest(
            fileName = name,
            title = track.title,
            artist = track.artist,
            durationMs = track.duration.value,
        )
        return lyricsReader.read(request, directory)
    }

    /** Lyrics that were fetched earlier, handed to the same reader as a file in a folder. */
    private fun cachedLyrics(track: Track): LyricsResult? {
        val name = track.fileName ?: return null
        val query = LyricsQuery.of(track.title, track.artist, track.album) ?: return null
        val cached = lyricsCache.read(query.key) as? CachedLyrics.Text ?: return null
        val base = name.substringBeforeLast('.', name)
        val cachedName = base + if (cached.text.trimStart().startsWith("[")) ".lrc" else ".txt"
        val directory = object : SidecarDirectory {
            override fun entries(): List<String> = listOf(cachedName)
            override fun readText(entryName: String): String? = if (entryName == cachedName) cached.text else null
        }
        val request = LyricsRequest(
            fileName = name,
            title = track.title,
            artist = track.artist,
            durationMs = track.duration.value,
        )
        return lyricsReader.read(request, directory)
    }

    /** Where fetched lyrics are kept: one small file per song, in the app's own storage. */
    val lyricsCache: LyricsCache by lazy { FileLyricsCache(File(context.filesDir, "lyrics")) }

    /** The person's own timing adjustment per song, kept apart from the words it adjusts. */
    private val lyricsOffsets: LyricsOffsets by lazy {
        FileLyricsOffsets(File(context.filesDir, "lyrics/offsets.txt"))
    }

    /** How far this song's lyrics are out, as the person set it. Zero when untouched. */
    fun lyricsOffset(track: Track): Long {
        val query = LyricsQuery.of(track.title, track.artist, track.album) ?: return 0L
        return lyricsOffsets.offsetFor(query.key)
    }

    /** Move this song's lyrics, in milliseconds, remembering it across launches. */
    fun setLyricsOffset(track: Track, offsetMs: Long) {
        val query = LyricsQuery.of(track.title, track.artist, track.album) ?: return
        lyricsOffsets.setOffset(query.key, offsetMs)
    }

    /**
     * What the app can say about a song it has no lyrics for.
     *
     * The screen used to have one empty state, which meant a song the service had lyrics for and a
     * song nobody had asked about read the same. This is the difference, read from the one place
     * that records it: the cache entry for the song.
     */
    fun lyricsStanding(track: Track): LyricsStanding {
        val query = LyricsQuery.of(track.title, track.artist, track.album)
        return LyricsStanding.of(
            cached = query?.let { lyricsCache.read(it.key) },
            canAsk = query != null,
        )
    }

    /**
     * Look up this one song because a person asked, not because the library changed.
     *
     * It goes through the same fetcher as the quiet pass, with the parking overridden: the app's
     * own rules about when not to ask again are rules about asking on its own, and the person in
     * front of the screen has just asked. A recorded source is honoured here too, so a test can
     * drive this without a third party.
     */
    suspend fun fetchLyricsNow(track: Track): FetchOutcome = withContext(Dispatchers.IO) {
        val source = LyricsTestHooks.source
        val fetcher = if (source == null) {
            lyricsFetcher
        } else {
            AutoLyricsFetcher(
                source = source,
                cache = lyricsCache,
                now = { System.currentTimeMillis() },
                pause = { ms -> delay(ms) },
                policy = FetchPolicy(),
            )
        }
        val outcome = fetcher.fetch(
            SongForLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.duration.value,
            ),
            overrideParking = true,
        )
        recountLyrics()
        outcome
    }

    /**
     * Counted after each pass over the library and after a hand-asked lookup, and kept, so a
     * diagnostics report never waits on a directory walk - and never claims a count it did not
     * take: null means nothing has been counted since this process started.
     */
    @Volatile
    private var lastLyricsTally: LyricsTally? = null

    private suspend fun recountLyrics(): LyricsTally = withContext(Dispatchers.IO) {
        lyricsCache.tally().also { lastLyricsTally = it }
    }

    /** What the last count said, or null when nothing has been counted since launch. */
    fun lyricsTallyNow(): LyricsTally? = lastLyricsTally

    /**
     * What the app calls itself to a lyrics service.
     *
     * LRCLIB asks clients to identify themselves with a name, a version and a link, and this is
     * that: the app's own version from the package, and the published policy page so anyone
     * reading their logs can see what the client is and what it promises.
     */
    val lyricsUserAgent: String by lazy {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (e: Exception) {
            null
        } ?: "0"
        "Venx Player/$version (+https://a7medabde7hamid.github.io/venx-legal/privacy/)"
    }

    private val lyricsFetcher: AutoLyricsFetcher by lazy {
        AutoLyricsFetcher(
            source = LrclibLyricsSource(HttpUrlConnectionTransport(), lyricsUserAgent),
            cache = lyricsCache,
            now = { System.currentTimeMillis() },
            pause = { ms -> delay(ms) },
            policy = FetchPolicy(),
        )
    }

    /**
     * Fetch lyrics for the tracks that have none - the policy's first case, and it happens
     * without anyone asking, so it is quiet: what is already on the device is skipped, what was
     * already answered is skipped, and the fetcher's own rules space and cap the rest.
     *
     * Returns what it did, for a diagnostic line that names no songs.
     */
    suspend fun fetchMissingLyrics(tracks: List<Track>): BatchReport = withContext(Dispatchers.IO) {
        val recorded = LyricsTestHooks.source
        if (recorded == null && isUnderTest()) {
            // An instrumented run with no recorded source does not fetch at all: CI must not
            // spend someone else's service on every push, and a test must not depend on a live
            // third party for its result.
            return@withContext BatchReport(emptyList())
        }
        val fetcher = if (recorded == null) {
            lyricsFetcher
        } else {
            AutoLyricsFetcher(
                source = recorded,
                cache = lyricsCache,
                now = { System.currentTimeMillis() },
                pause = { ms -> delay(ms) },
                policy = FetchPolicy(),
            )
        }
        val songs = tracks.mapNotNull { track ->
            if (lyrics(track) is LyricsResult.Available) return@mapNotNull null
            SongForLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.duration.value,
            )
        }
        val report = fetcher.fetchAll(songs)
        recountLyrics()
        report
    }

    /**
     * Whether this process is being driven by an instrumented test.
     *
     * The test APK is installed beside the app only where tests are installed, so its presence is
     * the signal: no test package on a person's phone, and the app fetches as the policy says.
     */
    private fun isUnderTest(): Boolean = try {
        context.packageManager.getPackageInfo(context.packageName + ".test", 0)
        true
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        false
    }

    /**
     * The person's playlists.
     *
     * A file, for the same two reasons the queue session is one: this app cannot package the
     * Android SQLite driver, and `playlist_track` references `track(id)`, which needs a library
     * write path that does not exist yet. [PlaylistStore] is the seam: when that write path
     * lands, playlists move into the schema and nothing above this line changes.
     */
    /**
     * Which tracks are favourites.
     *
     * A file for the same two reasons the playlists are one: no SQLite driver in this build, and
     * no library write path to hang a column on. [com.venx.player.data.FavouritesStore] is the
     * seam for when there is.
     */
    val favourites: FavouritesBook = FavouritesBook(
        store = FileFavouritesStore(File(context.filesDir, "favourites.txt")),
    )

    /**
     * The person's two choices about how the app looks and speaks.
     *
     * Read before the first composition - the palette is chosen above it - so it is restored in
     * [start] with the rest of the app's state rather than when a screen asks.
     */
    /** The last scan's rows, so the next scan can say what has gone rather than forgetting it. */
    val librarySnapshot: FileLibrarySnapshotStore = FileLibrarySnapshotStore(
        File(context.filesDir, "library-snapshot.tsv"),
    )

    /**
     * The rows taken out of the library. A file is never deleted, so "remove" here means the
     * library stops listing it and the audio stays where it is.
     */
    val hiddenTracks: HiddenTracksBook = HiddenTracksBook(
        FileHiddenTracksStore(File(context.filesDir, "hidden-tracks.txt")),
    )

    val settings: SettingsBook = SettingsBook(
        store = FileSettingsStore(File(context.filesDir, "settings.txt")),
    )

    val playlists: PlaylistBook = PlaylistBook(
        store = FilePlaylistStore(File(context.filesDir, "playlists.txt")),
        now = { System.currentTimeMillis() },
    )

    /**
     * The accent each album's cover suggested. Kept on disk because the extraction is a read of
     * every pixel of the picture, and the same cover comes back every time the album plays.
     */
    val accents: AccentBook = AccentBook(
        store = FileAccentStore(File(context.filesDir, "accents.txt")),
    )

    /** Making a song the phone's ringtone: a copy into Ringtones, then a system setting. */
    val ringtone = RingtoneSetter(context)

    /**
     * The bytes behind a row, opened the way the engine opens them.
     *
     * Null rather than throwing when the file has gone: the row can outlive its file between
     * scans, and "the file is not there" is an answer a screen can show.
     */
    fun openTrack(track: com.venx.player.model.Track): java.io.InputStream? = try {
        context.contentResolver.openInputStream(android.net.Uri.parse(track.relPath))
    } catch (e: Exception) {
        null
    }

    /**
     * How many times each row has been played, and when it last was. Kept beside the favourites
     * for the same reason: no library write path yet, so the counts live in their own file and
     * the interface stays the seam the SQL store will implement later.
     */
    val playStats: PlayStatsBook = PlayStatsBook(
        store = FilePlayStatsStore(File(context.filesDir, "playstats.txt")),
    )

    suspend fun start() {
        controller.start()
        controller.restore(store.load() ?: QueueMachine.emptySession())
        persister.start()
        // Read before the first screen asks: a playlist screen that opened on an empty list and
        // filled a moment later would look like the playlists had been lost and found.
        playlists.restore()
        favourites.restore()
        hiddenTracks.restore()
        playStats.restore()
        accents.restore()
        settings.restore()
    }

    fun stop() {
        persister.stop()
        controller.stop()
        engine.release()
    }
}
