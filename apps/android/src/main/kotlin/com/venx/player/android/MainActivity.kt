package com.venx.player.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.playback.QueueOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The one screen P1-C7 needs: permission, library, tap to play.
 *
 * Nothing here decides what plays or what is prepared - the controller owns both. The
 * screen asks for the audio permission, lists what the scan found, and hands a row to
 * the controller.
 */
class MainActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var graph: AppGraph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        graph = AppGraph(applicationContext, scope)
        setContent {
            MaterialTheme {
                // The launch order lives in AppGraph.start(): subscribe, restore, persist.
                LaunchedEffect(Unit) { graph.start() }
                LibraryScreen(graph)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        graph.stop()
        scope.cancel()
    }
}

/** Which permission this Android version needs for the media database. */
private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private fun hasAudioPermission(context: Context): Boolean =
    context.checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED

@Composable
private fun LibraryScreen(graph: AppGraph) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by graph.state.collectAsState()
    val position by graph.controller.position.collectAsState()

    var granted by remember { mutableStateOf(hasAudioPermission(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    // Three states, because "empty" and "still scanning" are not the same screen: a
    // 10,000-file library takes a moment and a blank list looks like a failure.
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var scanToken by remember { mutableStateOf(0) }

    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        askedOnce = true
    }

    LaunchedEffect(granted, scanToken) {
        if (granted) {
            scanning = true
            val found = MediaStoreLibrary.scan(context)
            tracks = found
            graph.remember(found)
            scanned = true
            scanning = false
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Venx Player", style = MaterialTheme.typography.headlineSmall)

        when {
            !granted && !askedOnce -> {
                Text("Venx needs permission to read the audio on this device. It does not copy or upload anything.")
                Button(onClick = { request.launch(audioPermission()) }) { Text("Allow access to audio") }
            }

            !granted && askedOnce -> {
                // Android stops showing the dialog after a refusal; the app's own settings
                // page is the only way back, so the button has to lead there.
                Text("Access was not granted. Without it Venx cannot see any music.")
                Button(onClick = { request.launch(audioPermission()) }) { Text("Ask again") }
                Button(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("Open app settings") }
            }

            scanning -> Text("Reading your library…")

            tracks.isEmpty() && scanned -> {
                Text("No music found on this device yet.")
                Button(onClick = { scanToken++ }) { Text("Scan again") }
            }

            else -> {
                Text(
                    if (tracks.size == 1) "1 track" else tracks.size.toString() + " tracks",
                    style = MaterialTheme.typography.labelMedium,
                )
                Button(onClick = { scanToken++ }) { Text("Rescan") }
                // The machine holds an id; the library holds the name. A raw id on screen is
                // the difference between an app and a debug slice, so the row is resolved
                // through the graph and nothing at all is shown until something is current.
                val current = state.current?.let { graph.track(it) }
                Text(
                    current?.let { listOfNotNull(it.title, it.artist).joinToString(" · ") }
                        ?: "Nothing playing",
                )
                if (current != null) {
                    Text("${position.value / 1000}s")
                }
                Button(onClick = {
                    scope.launch { if (state.playing) graph.controller.pause() else graph.controller.play() }
                }) { Text(if (state.playing) "Pause" else "Play") }

                LazyColumn(Modifier.fillMaxWidth()) {
                    itemsIndexed(tracks) { index, track ->
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                scope.launch {
                                    graph.controller.set(tracks, QueueIndex(index), QueueOrigin.App)
                                    graph.controller.play()
                                }
                            }.padding(vertical = 12.dp),
                        ) {
                            Text(track.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(track.artist, track.album).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
