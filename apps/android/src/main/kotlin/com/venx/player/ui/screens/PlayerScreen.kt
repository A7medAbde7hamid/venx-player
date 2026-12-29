package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venx.player.ui.components.Artwork
import com.venx.player.ui.components.ErrorState
import com.venx.player.ui.components.PlayerSeekSurface
import com.venx.player.ui.components.SeekStyle
import com.venx.player.ui.components.TransportControls
import com.venx.player.ui.formatTime
import com.venx.player.ui.state.PlayerScreenState
import com.venx.player.ui.state.errorCodeLabel
import com.venx.player.ui.state.errorSentence
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize

/**
 * S2 Now Playing: cover art, title and artist, the seek line, transport. The same screen carries
 * the playback error state: the seek line goes quiet, the play control disables, and the error
 * card offers the one action that helps.
 *
 * The player block is centred in the space between the top bar and the pinned line, so the empty space
 * is distributed evenly instead of pooling at the bottom. On a short viewport the block keeps
 * centring and the cover shrinks first; nothing is allowed to clip.
 */
@Composable
fun PlayerScreen(
    state: PlayerScreenState,
    seekStyle: SeekStyle = SeekStyle.Line,
    onPlayPause: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onErrorAction: () -> Unit = {},
    onBack: () -> Unit = {},
    onQueue: () -> Unit = {},
    onLyrics: () -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type
    val error = state.error

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close player", tint = c.textMuted)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NOW PLAYING", style = t.micro, color = c.textFaint)
                Text(
                    "${state.queuePosition} of ${state.queueSize}",
                    style = t.caption,
                    color = c.textMuted,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onLyrics, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Lyrics, "Lyrics", tint = c.textMuted)
            }
            IconButton(onClick = onQueue, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.QueueMusic, "Queue", tint = c.textMuted)
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The block keeps centring on any height; the cover is what gives way first.
            val dense = maxHeight < 700.dp
            // The cover gives way first: smaller on a short viewport, smaller again when the
            // error card takes the space the cover would have used.
            val cover = when {
                !dense -> VenxSize.cover
                error != null -> VenxSize.cover * 0.48f
                else -> VenxSize.cover * 0.62f
            }
            Column(
                // At least the viewport tall, so the block centres; scrolls rather than clips
                // if a future state needs more room than the screen has.
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Artwork(
                        track = state.track,
                        size = cover,
                        corner = VenxRadius.lg,
                    )
                }
                Spacer(Modifier.height(if (dense) 20.dp else 36.dp))
                // Centred under the artwork, as the owner asked: the cover is the anchor and the
                // words sit under it rather than starting at the left margin.
                Text(
                    state.track.title,
                    style = t.displayL,
                    color = c.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    listOfNotNull(state.track.artist, state.track.album).joinToString(" · "),
                    style = t.body,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(if (dense) 12.dp else 24.dp))
                if (error != null) {
                    ErrorState(
                        code = errorCodeLabel(error.code),
                        sentence = errorSentence(error),
                        actionLabel = if (error.retryable) "Try again" else "Skip to next track",
                        onAction = onErrorAction,
                    )
                    Spacer(Modifier.height(if (dense) 12.dp else 20.dp))
                }
                PlayerSeekSurface(
                    style = seekStyle,
                    progress = state.progress,
                    elapsed = formatTime(state.position),
                    total = formatTime(state.duration),
                    enabled = error == null,
                    onSeek = { fraction -> onSeek((fraction * state.duration.value).toLong()) },
                )
                Spacer(Modifier.height(if (dense) 12.dp else 16.dp))
                TransportControls(
                    playing = state.playing,
                    enabled = error == null,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 28.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                when {
                    error != null -> "Playback stopped"
                    state.playing -> "Playing from your library"
                    // This line is pinned under the transport, so it has to be true of the state
                    // on screen. "Playing from your library" over a paused track is the kind of
                    // small wrongness that makes a working app read as unfinished.
                    else -> "Paused"
                },
                style = t.caption,
                color = c.textFaint,
                textAlign = TextAlign.Center,
            )
        }
    }
}
