package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.state.ListeningUiState
import com.venx.player.ui.theme.Venx

/**
 * Listening statistics: the totals, the songs played most, the artists played most.
 *
 * The screen is deliberately quiet about what a play is. The rule is decision 7, it is applied
 * where the counting happens, and a screen that explained it would be a screen apologising for
 * its own numbers. What it does say is how many songs the counts cover, because "12 plays" means
 * something different across three songs and across three hundred.
 */
@Composable
fun ListeningScreen(
    state: ListeningUiState,
    onBack: () -> Unit = {},
) {
    val c = Venx.colors
    val t = Venx.type
    Column(Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(
            title = "Listening",
            trailing = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Back to settings",
                        tint = c.textMuted,
                    )
                }
            },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (state.empty) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp)) {
                    Text("Nothing played yet", style = t.title, color = c.text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "A song counts once it has played for thirty seconds, or half of a short one. " +
                            "Play something and this page fills in.",
                        style = t.caption,
                        color = c.textMuted,
                    )
                }
                return@Column
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Total(label = "Plays", value = state.totalPlays.toString())
                Total(label = "Songs", value = state.playedTracks.toString())
                Total(label = "Artists", value = state.artists.size.toString())
            }
            Hairline()

            SectionTitle("Most played songs")
            for (row in state.tracks) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.title,
                            style = t.body,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (row.artist != null) {
                            Text(
                                row.artist,
                                style = t.caption,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // The count is a number, not a bar: a bar would be a comparison against a
                    // maximum nobody asked for, and with one play each every bar would be full.
                    Text("${row.plays}", style = t.caption, color = c.accent)
                }
            }
            if (state.tracks.isEmpty()) EmptyLine("No song has been played yet.")

            SectionTitle("Most played artists")
            for (row in state.artists) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.artist,
                            style = t.body,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (row.tracks == 1) "1 song" else "${row.tracks} songs",
                            style = t.caption,
                            color = c.textMuted,
                        )
                    }
                    Text("${row.plays}", style = t.caption, color = c.accent)
                }
            }
            if (state.artists.isEmpty()) EmptyLine("No artist tag on anything played yet.")
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun Total(label: String, value: String) {
    Column {
        Text(value, style = Venx.type.title.copy(fontSize = 22.sp, lineHeight = 26.sp), color = Venx.colors.text)
        Text(label, style = Venx.type.caption, color = Venx.colors.textMuted)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = Venx.type.caption,
        color = Venx.colors.textMuted,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyLine(text: String) {
    Text(
        text,
        style = Venx.type.caption,
        color = Venx.colors.textFaint,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
    )
}
