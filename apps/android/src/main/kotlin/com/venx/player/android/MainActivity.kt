package com.venx.player.android

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.rememberCoroutineScope
import com.venx.player.data.RestorePlan
import com.venx.player.model.BackupRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.venx.player.ui.components.NavDestination
import com.venx.player.ui.components.VenxBottomNav
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.venx.player.android.session.VenxSessionService
import com.venx.player.ui.screens.DuplicatesScreen
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.screens.ListeningScreen
import com.venx.player.ui.state.LibraryTab
import com.venx.player.ui.state.QueueUiState
import com.venx.player.ui.state.LyricsLookupRun
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.screens.PermissionScreen
import com.venx.player.ui.screens.PlayerScreen
import com.venx.player.ui.screens.PlaylistsScreen
import com.venx.player.ui.screens.SettingsScreen
import com.venx.player.ui.settings.offeredLanguages
import com.venx.player.ui.screens.LyricsScreen
import com.venx.player.ui.screens.QueueScreen
import com.venx.player.ui.state.PermissionUiState
import com.venx.player.ui.state.PlaylistUiState
import com.venx.player.ui.theme.VenxTheme
import com.venx.player.ui.theme.VenxThemeMode
import com.venx.player.ui.theme.venxPaletteFor
import com.venx.player.ui.theme.withAccent
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice

/**
 * The app: Abdelfattah's screens, the real player behind them.
 *
 * The host owns the two jobs the composables must not - asking for the audio permission, and
 * opening this app's settings page when it was denied - and it owns the one thing the standalone
 * module could not: the rows come from the device's media database through
 * [MediaStoreLibrary], and every action goes through [PlayerSession] into the app's own
 * controller. Nothing here is a mock.
 */
class MainActivity : ComponentActivity() {

    /**
     * The one session the screens read and act through.
     *
     * `internal` rather than `private` for one reason: an instrumented test has to drive the same
     * object the app uses. A second `PlayerSession` built inside a test is not the app's - its
     * library list stays empty until something scans into it - so a bulk action through it finds
     * no rows, does nothing, and the test measures its own construction instead of the app.
     */
    internal lateinit var session: PlayerSession

    /**
     * A controller on this app's own session, held for as long as the Activity is.
     *
     * It does two jobs and neither is obvious. It is what *starts* the service: a
     * MediaSessionService runs because something connects to it, and without this the session
     * would only exist once the system woke it for a media button - so the notification for a
     * track started from the library would never appear. And it is the app's own controller in
     * SR-22's sense: the caller whose uid is this app's, which is allowed the commands a
     * stranger is refused.
     *
     * The Activity does not drive playback through it. Playback goes through [PlayerSession]
     * into the queue machine directly; this controller exists so the session exists.
     */
    private var sessionController: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The graph is the process's, not this screen's: a media session service can be created
        // in a process that has never had an Activity, so the first thing that needs the player
        // creates it and everything after that shares it. See VenxApplication.
        val app = application as VenxApplication
        val graph = app.graph
        session = PlayerSession(graph, app.scope)

        // One face for the whole app. familiar.css sets --f-display to the UI face, so the old
        // app's familiar pass draws its headings in Inter Tight like everything else; keeping the
        // serif here was overriding the theme's own default and leaving the title as the one
        // element that still looked like a different app.
        val bodyFont = FontFamily(
            Font(R.font.inter_tight_regular, FontWeight.Normal),
            Font(R.font.inter_tight_semibold, FontWeight.SemiBold),
        )
        val displayFont = bodyFont

        sessionController = MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, VenxSessionService::class.java)),
        ).buildAsync()

        setContent {
            // The palette comes from the person's choice, and follows the phone until they make
            // one. It is read here, above the first composition, because a theme is what every
            // screen below draws from.
            val chosen by session.settings.collectAsState()
            val mode = when (chosen.theme) {
                ThemeChoice.INK -> VenxThemeMode.Ink
                ThemeChoice.PORCELAIN -> VenxThemeMode.Porcelain
                ThemeChoice.AMOLED -> VenxThemeMode.Amoled
                // The phone's own light or dark setting does not choose the palette. The app
                // has one look, and a phone in light mode was handing back the gold theme that
                // was rejected by name. An explicit Porcelain or Amoled choice in Settings still
                // works; what is gone is the system setting deciding it.
                ThemeChoice.SYSTEM -> VenxThemeMode.Ink
            }
            // The accent follows the cover of what is playing, when that is what the person
            // asked for. Null is the ordinary case: the palette's own accent, and no cover read.
            val coverAccent by session.accent.collectAsState()
            // With no cover to take a colour from, the app draws in one neutral accent - a
            // slate blue - rather than the palette's pink. Pink is the duotone's state colour,
            // and a coverless track was painting every state on the screen in the exact colour
            // Ahmed opened tonight by rejecting.
            val palette = venxPaletteFor(mode).withAccent(coverAccent ?: NEUTRAL_ACCENT)
            VenxTheme(
                palette = palette,
                displayFont = displayFont,
                bodyFont = bodyFont,
            ) {
                VenxApp(session, chosen)
            }
        }
    }

    override fun onDestroy() {
        sessionController?.let { MediaController.releaseFuture(it) }
        sessionController = null
        super.onDestroy()
        // Nothing is stopped here. The graph belongs to the process: the activity going away is
        // not the player going away, and when the process dies the engine dies with it.
    }
}

/** Which permission this Android version needs for the media database. */
private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

/** What the permission screen asks for: the library, and the card that shows what is playing. */
private fun permissionsToAskFor(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(audioPermission(), Manifest.permission.POST_NOTIFICATIONS)
    } else {
        arrayOf(audioPermission())
    }

private fun hasAudioPermission(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

/** The accent the app draws in when there is no cover to take one from: a slate blue, not pink. */
private const val NEUTRAL_ACCENT = 0xFF6E86C8.toInt()

@Composable
private fun VenxApp(session: PlayerSession, settings: com.venx.player.model.AppSettings) {
    val context = LocalContext.current

    var granted by remember { mutableStateOf(hasAudioPermission(context)) }
    var asked by remember { mutableStateOf(false) }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showPlaylists by remember { mutableStateOf(false) }
    // Which of the four destinations the shell is showing. Settings is one of them now rather
    // than a screen drawn over the library, so the bottom bar and the mini bar stay put while a
    // person is in it - the old app never hides them.
    var nav by remember { mutableStateOf(NavDestination.LIBRARY) }
    var showDuplicates by remember { mutableStateOf(false) }
    // Opened from Settings, so the way back is the screen it came from rather than the library.
    var showListening by remember { mutableStateOf(false) }

    // Both permissions are asked for at the same moment and from the same action, because they
    // are the same request from the person's side: let the app show my music, and let it show me
    // what is playing. Asking for the notification one from a LaunchedEffect instead - which is
    // what this did first - put a system dialog over the app the instant the library permission
    // was held, and every screenshot test that pre-granted audio then found a dialog where the
    // app should have been.
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result[audioPermission()] == true
        asked = true
    }

    // The folder the person picks for lyrics. The system dialog is the only way an app may read a
    // folder beside the music on Android 11 and later, and the permission it returns is taken for
    // good here: that is what makes the grant survive the next launch.
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            session.onLyricsFolderChosen(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // The backup and its restore. A backup is written where the person says - a folder, a drive,
    // the downloads - through the system's own save dialog, and a restore is read back the same
    // way. Both are the person's own file, which is why neither goes through a server.
    val scope = rememberCoroutineScope()

    // The old app's backup file: JSON, read through the system's picker like the playlist.
    val oldBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                val name = runCatching { uri.lastPathSegment }.getOrNull() ?: "backup.json"
                session.importOldBackup(name, text)
            }
        }
    }

    // A .m3u playlist, read through the system's own picker. Any type is offered because a
    // playlist has no reliable MIME type on Android: some file managers say audio/x-mpegurl,
    // some say text/plain, and some say nothing at all. The extension is checked after the
    // pick, not before, so a file the picker cannot describe is still importable.
    val playlistLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                val name = runCatching { uri.lastPathSegment }.getOrNull() ?: "playlist.m3u"
                session.importPlaylist(name, text)
            }
        }
    }
    var restorePlan by remember { mutableStateOf<RestorePlan?>(null) }
    var dataMessage by remember { mutableStateOf<String?>(null) }

    val saveBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val written = runCatching {
                val text = session.backupText()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.encodeToByteArray()) }
                        ?: error("the place chosen could not be written")
                }
            }.isSuccess
            dataMessage = context.getString(
                if (written) R.string.settings_backup_saved else R.string.settings_backup_failed,
            )
        }
    }

    val pickRestore = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            when (val read = BackupWork.read(context, uri)) {
                is BackupRead.Read -> {
                    restorePlan = session.restorePlan(read.backup)
                    dataMessage = null
                }
                is BackupRead.NotABackup -> {
                    restorePlan = null
                    dataMessage = read.reason
                }
            }
        }
    }

    // The scan runs when the permission is first held, and again when the screen asks for it.
    var scanToken by remember { mutableStateOf(0) }
    LaunchedEffect(granted, scanToken) {
        if (!granted) return@LaunchedEffect
        session.onScanStarted()
        session.onLibraryScanned(MediaStoreLibrary.scan(context))
    }

    if (!granted) {
        PermissionScreen(
            state = if (asked) PermissionUiState.Denied else PermissionUiState.Request,
            onRequestAccess = { launcher.launch(permissionsToAskFor()) },
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                )
            },
            // The way back from a refusal: a person who grants the permission in Android's
            // settings returns to a screen that re-reads it, rather than to one that still says no.
            onCheckAgain = { granted = hasAudioPermission(context) },
            onNotNow = { asked = true },
        )
        return
    }

    val library by session.library.collectAsState()
    val sleepLabel by session.sleep.collectAsState()
    val volumeLevel by session.volume.collectAsState()
    val listening by session.listening.collectAsState()
    val notice by session.notice.collectAsState()
    val removedTitle by session.removedTitle.collectAsState()
    val playlistUndo by session.playlistUndo.collectAsState()
    val groupings by session.groupings.collectAsState()
    var tab by remember { mutableStateOf(LibraryTab.SONGS) }
    val queue by session.queue.collectAsState()
    val lyrics by session.lyrics.collectAsState()
    val lyricsLookup by session.lyricsLookup.collectAsState()
    val lyricsFolder by session.lyricsFolder.collectAsState()
    val lyricsOffset by session.lyricsOffset.collectAsState()
    val playhead by session.position.collectAsState()
    val bar by session.playerBar.collectAsState()
    val player by session.playerScreen.collectAsState()
    val playlists by session.playlists.collectAsState()
    val favourites by session.favourites.collectAsState()
    val favouritesOnly by session.showingFavourites.collectAsState()
    val favouriteCount by session.favouriteCount.collectAsState()
    val selection by session.selected.collectAsState()

    // The phone's own back gesture, on every screen.
    //
    // Every screen here is a flag drawn over the library, and none of them answered the back
    // gesture: pressing it on the lyrics, the player, settings or the queue took the person out
    // of the app instead of back to the screen they came from. The order below is the order the
    // screens are stacked in this function, top first, so one press closes one screen and a
    // person walking in three deep walks out three presses.
    val anyScreenOpen = showLyrics || showListening || showDuplicates ||
        showPlaylists || showQueue || showPlayer || nav != NavDestination.LIBRARY
    BackHandler(enabled = anyScreenOpen) {
        when {
            showLyrics -> showLyrics = false
            showListening -> showListening = false
            showDuplicates -> showDuplicates = false
            // Inside a playlist the first press returns to the list of them, the second to the
            // library: the same two steps its own arrow takes.
            showPlaylists -> if (playlists is PlaylistUiState.Open) session.onClosePlaylist() else showPlaylists = false
            showQueue -> showQueue = false
            showPlayer -> showPlayer = false
            // The last press inside the shell returns to the library before it leaves the app.
            nav != NavDestination.LIBRARY -> nav = NavDestination.LIBRARY
        }
    }

    // Lyrics sit above the player, opened from it: closing them goes back to it.
    if (showLyrics) {
        LyricsScreen(
            state = lyrics,
            positionMs = playhead.value,
            folderLost = lyricsFolder is LyricsFolder.Grant.Lost,
            offsetMs = lyricsOffset,
            reduceMotion = settings.reduceMotion,
            lookUpInFlight = lyricsLookup is LyricsLookupRun.Looking,
            onSeek = session::seekTo,
            onLookUp = session::lookUpLyrics,
            onChooseFolder = { folderLauncher.launch(null) },
            onNudgeTiming = session::nudgeLyricsTiming,
            onResetTiming = session::resetLyricsTiming,
            onPasteLyrics = session::pasteLyrics,
            onBack = { showLyrics = false },
        )
        return
    }

    // The language choice, applied where the platform allows it: per-app locales exist from
    // Android 13. Below that the choice is kept and every word stays in English until the
    // translation lands, which is a limit of the platform rather than of the choice.
    LaunchedEffect(settings.language) {
        if (Build.VERSION.SDK_INT >= 33) {
            val manager = context.getSystemService(android.app.LocaleManager::class.java)
            val tags = when (settings.language) {
                LanguageChoice.SYSTEM -> android.os.LocaleList.getEmptyLocaleList()
                LanguageChoice.ENGLISH -> android.os.LocaleList.forLanguageTags("en")
                LanguageChoice.ARABIC -> android.os.LocaleList.forLanguageTags("ar")
            }
            if (manager.applicationLocales != tags) manager.applicationLocales = tags
        }
    }

    if (showListening) {
        ListeningScreen(
            state = listening,
            onBack = { showListening = false },
        )
        return
    }

    if (showDuplicates) {
        val groups by session.duplicates.collectAsState()
        DuplicatesScreen(
            groups = groups,
            onRemove = { id -> session.removeFromLibrary(id) },
            onBack = { showDuplicates = false },
        )
        return
    }

    // Playlists sit above the library and below the player: opened from the library's header,
    // closed back to it, and a song started from one opens the player like any other song.
    if (showPlaylists) {
        PlaylistsScreen(
            state = playlists,
            undoLabel = playlistUndo,
            onUndo = session::undoPlaylistChange,
            onOpen = session::onOpenPlaylist,
            onBack = {
                // Inside a playlist the back arrow returns to the list of them; from the list it
                // returns to the library. One button, two steps, in the order a person walked in.
                if (playlists is PlaylistUiState.Open) session.onClosePlaylist() else showPlaylists = false
            },
            onCreate = session::onCreatePlaylist,
            onRename = session::onRenamePlaylist,
            onDelete = session::onDeletePlaylist,
            onPlayPlaylist = session::onPlayPlaylist,
            onPlayTrack = { track -> session.play(track); showPlayer = true },
            onMove = { from, to ->
                (playlists as? PlaylistUiState.Open)?.let { session.onMoveInPlaylist(it.id, from, to) }
            },
            onRemove = { index ->
                (playlists as? PlaylistUiState.Open)?.let { session.onRemoveFromPlaylist(it.id, index) }
            },
            onAddSongs = { showPlaylists = false },
            onImport = { playlistLauncher.launch(arrayOf("*/*")) },
        )
        return
    }

    // The queue sits above the player: it is opened from there, and closing it goes back to it.
    if (showQueue) {
        QueueScreen(
            state = queue,
            onRemove = session::removeAt,
            onPlay = session::playAt,
            onMove = session::moveQueueRow,
            onShuffle = session::setShuffle,
            onRepeat = session::cycleRepeat,
            onUndo = session::undoRemove,
            onBack = { showQueue = false },
        )
        return
    }

    val playerState = player
    if (showPlayer && playerState != null) {
        PlayerScreen(
            state = playerState,
            sleepLabel = sleepLabel,
            seekStyle = settings.seekStyle,
            onSleep = session::onSetSleep,
            onSleepCancel = session::onCancelSleep,
            onSpeed = session::onSetSpeed,
            onPlayPause = session::togglePlay,
            onPrevious = session::previous,
            onNext = session::next,
            onSeek = session::seekTo,
            onErrorAction = {
                session.dismissError()
                session.next()
            },
            shuffle = (queue as? QueueUiState.Rows)?.shuffle ?: false,
            repeat = (queue as? QueueUiState.Rows)?.repeat ?: com.venx.player.model.RepeatMode.OFF,
            onShuffle = { session.setShuffle(!((queue as? QueueUiState.Rows)?.shuffle ?: false)) },
            onRepeat = session::cycleRepeat,
            onQueue = { showQueue = true },
            onLyrics = { showLyrics = true },
            onBack = { showPlayer = false },
        )
        return
    }

    // The shell: a destination above, the bottom bar below, and the mini bar floating over the
    // bottom of the content. Everything a person lives in sits inside this, so the bar never
    // disappears on them - which is what the old app does and this one did not.
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (nav) {
                NavDestination.SETTINGS ->
            SettingsScreen(
                    settings = settings,
                    // Derived from what this build can actually show, so a language without strings is
                    // not offered at all rather than offered and ignored.
                    languages = offeredLanguages(context),
                    onTheme = session::onSetTheme,
                    onLanguage = session::onSetLanguage,
                    onReduceMotion = session::onSetReduceMotion,
                    volume = volumeLevel,
                    seekStyle = settings.seekStyle,
                    onSeekStyle = session::onSetSeekStyle,
                    accent = settings.accent,
                    onAccent = session::onSetAccent,
                    onVolume = session::onSetVolume,
                    onShareDiagnostics = {
                        // Counts come from what the screen is holding rather than from a fresh scan: a
                        // report that quietly started a library scan would be a report that changes the
                        // thing it is describing.
                        val state = library
                        val tracks = if (state is LibraryUiState.Populated) state.librarySize else 0
                        DiagnosticsExport.share(
                            context,
                            DiagnosticsExport.facts(
                                context = context,
                                settings = settings,
                                libraryTracks = tracks,
                                libraryMissing = 0,
                                lastErrorCode = session.lastErrorCode(),
                                lyrics = session.lyricsTallyLine(),
                            ),
                        )
                    },
                    onOpenListening = { showListening = true },
                    onBackup = { saveBackup.launch("venx-backup.txt") },
                    onPickRestore = { pickRestore.launch(arrayOf("text/plain", "application/octet-stream")) },
                    restoreSummary = restorePlan?.summary(),
                    onConfirmRestore = {
                        val plan = restorePlan
                        restorePlan = null
                        if (plan != null) {
                            scope.launch {
                                session.applyRestore(plan)
                                dataMessage = context.getString(R.string.settings_restore_done)
                            }
                        }
                    },
                    onCancelRestore = { restorePlan = null },
                    dataMessage = dataMessage,
                    onOpenDuplicates = { showDuplicates = true },
                    onImportOldBackup = { oldBackupLauncher.launch(arrayOf("*/*")) },
                    onBack = { nav = NavDestination.LIBRARY },
                )
                else -> LibraryScreen(
                    state = library,
                    focusSearch = nav == NavDestination.SEARCH,
        groupings = groupings,
        tab = tab,
        onTabChange = { tab = it },
        playerBar = bar,
        onPlay = { track ->
            session.play(track)
        },
        onPlayNext = session::playNext,
        onAddToQueue = session::addToQueue,
        selection = selection,
        onStartSelection = session::startSelection,
        onToggleSelection = session::toggleSelection,
        onClearSelection = session::clearSelection,
        onBulkPlayNext = session::onBulkPlayNext,
        onBulkAddToQueue = session::onBulkAddToQueue,
        onBulkFavourite = session::onBulkFavourite,
        onBulkAddToPlaylist = session::onBulkAddToPlaylist,
        playlistChoices = (playlists as? PlaylistUiState.Rows)
            ?.playlists
            ?.map { it.id to it.name }
            .orEmpty(),
        selectionAllFavourite = selection.isNotEmpty() &&
            selection.all { raw -> favourites.any { it.value == raw } },
        sort = settings.librarySort,
        onSort = session::onSetLibrarySort,
        reduceMotion = settings.reduceMotion,
        onPlayPause = session::togglePlay,
        onNext = session::next,
        onScanAgain = { scanToken++ },
        onQueryChange = session::onQueryChange,
        onOpenPlayer = { showPlayer = true },
        onOpenPlaylists = { showPlaylists = true },
        onOpenSettings = { nav = NavDestination.SETTINGS },
        favourites = favourites.mapTo(HashSet()) { it.value },
        favouritesOnly = favouritesOnly,
        favouriteCount = favouriteCount,
        onToggleFavourites = session::onToggleFavouritesFilter,
        onToggleFavourite = session::onToggleFavourite,
        onRemoveFromLibrary = { track -> session.removeFromLibrary(track.id.value) },
        removedTitle = removedTitle,
        onUndoRemove = session::undoLastRemoval,
        onSetGroupFavourite = session::onSetGroupFavourite,
        onSetRingtone = { track -> session.onSetRingtone(track) { context.startActivity(session.ringtonePermissionIntent()) } },
        notice = notice,
                )
            }
        }
        VenxBottomNav(
            selected = nav,
            onSelect = { chosen ->
                // The favourites filter follows the destination rather than being a separate
                // switch that can disagree with it: choosing Favourites narrows the list, leaving
                // it widens the list again.
                if (chosen == NavDestination.FAVOURITES && !favouritesOnly) session.onToggleFavouritesFilter()
                if (chosen == NavDestination.LIBRARY && favouritesOnly) session.onToggleFavouritesFilter()
                nav = chosen
            },
        )
    }
}
