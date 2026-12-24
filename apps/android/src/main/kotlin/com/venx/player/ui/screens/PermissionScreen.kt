package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.venx.player.ui.components.FactRow
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.VenxPrimaryButton
import com.venx.player.ui.components.VenxSecondaryButton
import com.venx.player.ui.state.PermissionUiState
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius

/**
 * S8 Onboarding: the music-access request, and the denied state that replaces it.
 *
 * The denied state is a screen, not a toast: it says why access is needed and offers a button
 * that opens this app's settings page. The Android activity supplies that intent through
 * [onOpenSettings]; nothing here touches the platform.
 */
@Composable
fun PermissionScreen(
    state: PermissionUiState,
    onRequestAccess: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCheckAgain: () -> Unit = {},
    onNotNow: () -> Unit = {},
) {
    when (state) {
        PermissionUiState.Request -> PermissionRequest(onRequestAccess, onNotNow)
        PermissionUiState.Denied -> PermissionDenied(onOpenSettings, onCheckAgain)
    }
}

@Composable
private fun PermissionRequest(onRequestAccess: () -> Unit, onNotNow: () -> Unit) {
    val c = Venx.colors
    val t = Venx.type
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 24.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Box(
                Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(VenxRadius.lg))
                    .background(c.accent.copy(alpha = 0.12f))
                    .border(1.dp, c.accent.copy(alpha = 0.35f), RoundedCornerShape(VenxRadius.lg)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = c.accent, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(32.dp))
            Text("Your music,\non your phone", style = t.displayL, color = c.text)
            Spacer(Modifier.height(16.dp))
            Text(
                "Venx Player builds your library from the audio files already on this device. " +
                    "It needs access to read them.",
                style = t.body,
                color = c.textMuted,
            )
        }
        VenxPrimaryButton("Allow access to music", onRequestAccess)
        Spacer(Modifier.height(4.dp))
        VenxSecondaryButton("Not now", onNotNow)
        Spacer(Modifier.height(20.dp))
        Text(
            "No account. Nothing is uploaded. You can change this in Settings.",
            style = t.caption,
            color = c.textFaint,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun PermissionDenied(onOpenSettings: () -> Unit, onCheckAgain: () -> Unit) {
    val c = Venx.colors
    val t = Venx.type
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 24.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Box(
                Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(VenxRadius.lg))
                    .background(c.warn.copy(alpha = 0.12f))
                    .border(1.dp, c.warn.copy(alpha = 0.35f), RoundedCornerShape(VenxRadius.lg)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Lock, null, tint = c.warn, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(32.dp))
            Text("Music access\nis off", style = t.displayL, color = c.text)
            Spacer(Modifier.height(16.dp))
            Text(
                "Venx Player can't see the music on this device, so the library stays empty. " +
                    "Turn on Music and audio in Settings, then come back.",
                style = t.body,
                color = c.textMuted,
            )
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(VenxRadius.md))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(VenxRadius.md))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                FactRow(Icons.Rounded.LibraryMusic, "READS", "Audio files already on this device")
                Hairline()
                FactRow(Icons.Rounded.CloudOff, "NEVER", "Uploads, accounts or telemetry")
                Hairline()
                FactRow(Icons.Rounded.Settings, "CHANGE IT LATER", "Settings › Music and audio")
            }
        }
        VenxPrimaryButton("Open app settings", onOpenSettings)
        Spacer(Modifier.height(4.dp))
        VenxSecondaryButton("I've allowed it, check again", onCheckAgain)
        Spacer(Modifier.height(32.dp))
    }
}
