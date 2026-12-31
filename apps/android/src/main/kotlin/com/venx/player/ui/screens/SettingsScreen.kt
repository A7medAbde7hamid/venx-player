package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Slider
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.venx.player.android.R
import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import androidx.compose.material3.TextButton
import com.venx.player.ui.components.VenxPrimaryButton
import com.venx.player.model.AccentChoice
import com.venx.player.model.SeekStyle
import com.venx.player.model.ThemeChoice
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.PlayerSeekSurface
import com.venx.player.ui.components.SeekRing
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxRadius
import com.venx.player.ui.theme.VenxSize

/**
 * The two choices that change every other screen.
 *
 * Appearance picks a palette; language picks the words. Both are stored the moment they are
 * tapped rather than behind a Save button, because a settings screen with a Save button is a
 * settings screen where a person can walk away from a change they thought they had made.
 *
 * The language rows are here before the Arabic translation is: a choice that is remembered and
 * applied when the strings arrive is a choice the rest of the app can already read.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    languages: List<LanguageChoice>,
    onTheme: (ThemeChoice) -> Unit = {},
    onLanguage: (LanguageChoice) -> Unit = {},
    onReduceMotion: (Boolean) -> Unit = {},
    onShareDiagnostics: () -> Unit = {},
    volume: Float = 1f,
    onVolume: (Float) -> Unit = {},
    accent: AccentChoice = AccentChoice.THEME,
    onAccent: (AccentChoice) -> Unit = {},
    seekStyle: SeekStyle = SeekStyle.Bar,
    onSeekStyle: (SeekStyle) -> Unit = {},
    onOpenListening: () -> Unit = {},
    onBackup: () -> Unit = {},
    onPickRestore: () -> Unit = {},
    onPickOldBackup: () -> Unit = {},
    /** The line a restore would print, when a backup has been read and not yet applied. */
    restoreSummary: String? = null,
    onConfirmRestore: () -> Unit = {},
    onCancelRestore: () -> Unit = {},
    /** What the last backup or restore said it did. */
    dataMessage: String? = null,
    onBack: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(Venx.colors.bg)) {
        ScreenHeader(
            title = stringResource(R.string.settings_title),
            trailing = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back),
                        tint = Venx.colors.textMuted,
                    )
                }
            },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.settings_appearance))
            ChoiceRow(
                label = stringResource(R.string.settings_theme_system),
                selected = settings.theme == ThemeChoice.SYSTEM,
                onClick = { onTheme(ThemeChoice.SYSTEM) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_theme_ink),
                selected = settings.theme == ThemeChoice.INK,
                onClick = { onTheme(ThemeChoice.INK) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_theme_porcelain),
                selected = settings.theme == ThemeChoice.PORCELAIN,
                onClick = { onTheme(ThemeChoice.PORCELAIN) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_theme_amoled),
                selected = settings.theme == ThemeChoice.AMOLED,
                onClick = { onTheme(ThemeChoice.AMOLED) },
            )

            Spacer(Modifier.height(18.dp))
            // The accent's source sits with the theme, because that is what it is: the palette's
            // own accent, or one taken from the cover of what is playing. Choosing the second is
            // visible on this very screen - the ticks and the section labels change colour on the
            // next frame - so there is no separate preview to keep in step with it.
            Section(stringResource(R.string.settings_accent))
            for (choice in AccentChoice.entries) {
                ChoiceRow(
                    label = stringResource(
                        when (choice) {
                            AccentChoice.THEME -> R.string.settings_accent_theme
                            AccentChoice.ARTWORK -> R.string.settings_accent_artwork
                        },
                    ),
                    selected = choice == accent,
                    onClick = { onAccent(choice) },
                )
            }

            Spacer(Modifier.height(18.dp))
            Section(stringResource(R.string.settings_motion))
            ChoiceRow(
                label = stringResource(R.string.settings_motion_full),
                selected = !settings.reduceMotion,
                onClick = { onReduceMotion(false) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_motion_reduced),
                selected = settings.reduceMotion,
                onClick = { onReduceMotion(true) },
            )

            Spacer(Modifier.height(18.dp))
            // Only the languages this build can actually show. A tick beside a language with no
            // strings is a screen that stays English while claiming otherwise.
            Section(stringResource(R.string.settings_language))
            for (language in languages) {
                ChoiceRow(
                    label = stringResource(
                        when (language) {
                            LanguageChoice.SYSTEM -> R.string.settings_language_system
                            LanguageChoice.ENGLISH -> R.string.settings_language_english
                            LanguageChoice.ARABIC -> R.string.settings_language_arabic
                        },
                    ),
                    selected = settings.language == language,
                    onClick = { onLanguage(language) },
                )
            }
            Spacer(Modifier.height(18.dp))
            // Volume is not a choice either: it is a level, and a level wants a slider that
            // shows where it is rather than a row that opens something else.
            Section(stringResource(R.string.settings_playback))
            VolumeRow(level = volume, onLevel = onVolume)
            // The seek styles, with the one in force drawn above the list. A shape is easier to
            // pick from than to read about, and the preview is the same component the player
            // uses rather than a picture of it.
            SeekStyleRow(chosen = seekStyle, onChoose = onSeekStyle)
            Spacer(Modifier.height(18.dp))
            // Data: the things this app knows that the phone's own backup does not - which rows
            // are favourites, what the playlists are, how often each song was played, the
            // settings. The library itself is the person's files and goes with the phone.
            Section(stringResource(R.string.settings_data))
            ActionRow(
                label = stringResource(R.string.settings_backup),
                note = stringResource(R.string.settings_backup_note),
                onClick = onBackup,
            )
            ActionRow(
                label = stringResource(R.string.settings_restore),
                note = stringResource(R.string.settings_restore_note),
                onClick = onPickRestore,
            )
            // The browser build's own file. A separate row because it is a different promise: it
            // brings playlists and favourites and leaves the rest of that file behind, and a row
            // that claimed to restore everything would be lying about what it read.
            ActionRow(
                label = stringResource(R.string.settings_import_old),
                note = stringResource(R.string.settings_import_old_note),
                onClick = onPickOldBackup,
            )
            if (restoreSummary != null) {
                // Nothing is written until this is answered, and the sentence says the one thing
                // that matters about a restore: it only adds.
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(
                        text = restoreSummary,
                        style = Venx.type.body,
                        color = Venx.colors.text,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VenxPrimaryButton(
                            text = stringResource(R.string.settings_restore_confirm),
                            onClick = onConfirmRestore,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        TextButton(onClick = onCancelRestore) {
                            Text(
                                text = stringResource(R.string.settings_restore_cancel),
                                color = Venx.colors.textMuted,
                            )
                        }
                    }
                }
            }
            if (dataMessage != null) {
                Text(
                    text = dataMessage,
                    style = Venx.type.caption,
                    color = Venx.colors.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            // Not a choice, so no tick: this row does something and says what it will hand over
            // before it does it. The sentence is the promise - nothing leaves the phone until
            // he picks where - and it is on the screen rather than in a permission dialog.
            Section(stringResource(R.string.settings_listening))
            ActionRow(
                label = stringResource(R.string.settings_listening_row),
                note = stringResource(R.string.settings_listening_note),
                onClick = onOpenListening,
            )
            Spacer(Modifier.height(18.dp))
            Section(stringResource(R.string.settings_diagnostics))
            ActionRow(
                label = stringResource(R.string.settings_share_diagnostics),
                note = stringResource(R.string.settings_share_diagnostics_note),
                onClick = onShareDiagnostics,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** A row that does a thing: a name, a sentence saying what the thing does, and no tick. */
@Composable
private fun ActionRow(label: String, note: String, onClick: () -> Unit) {
    val c = Venx.colors
    Column {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                text = label,
                style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                color = c.text,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = note,
                style = Venx.type.caption,
                color = c.textMuted,
            )
        }
        Hairline()
    }
}

@Composable
private fun Section(title: String) {
    Text(
        text = title,
        style = Venx.type.caption,
        color = Venx.colors.textMuted,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
    )
}

/** One choice: its name, and a tick when it is the one in force. */
@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Venx.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(VenxSize.rowHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                color = if (selected) c.accent else c.text,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.settings_selected),
                    tint = c.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
        }
        Hairline()
    }
}

/**
 * The volume slider, over the phone's own media stream.
 *
 * It shows the percentage as a number as well as by position: a slider alone is a state carried by
 * position and nothing else, and a person who has just walked into a quiet room wants to know
 * whether it is at 40 or 60 before pressing play.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun VolumeRow(level: Float, onLevel: (Float) -> Unit) {
    val c = Venx.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_volume),
                style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                color = c.text,
            )
            Text(
                text = "${(level * 100).roundToInt()}%",
                style = Venx.type.caption,
                color = c.textMuted,
            )
        }
        // The thumb and the track are the app's own, not Material's: a 13dp round thumb on a 3dp
        // line, the same pair the seek bar draws, so the two sliders in this app read as one
        // family rather than as one of ours and one of somebody else's.
        Slider(
            value = level,
            onValueChange = onLevel,
            thumb = {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(c.accent),
                )
            },
            track = { state ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(VenxRadius.pill))
                        .background(c.lineStrong),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(state.value.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(c.accent),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = volumeDescription
            },
        )
    }
    Hairline()
}

/** The slider's name for a screen reader and for a test, which both need one that does not move. */
private const val volumeDescription = "Playback volume"

/**
 * The seek styles: the chosen shape drawn at a fixed point in a track, then the list of shapes.
 *
 * The preview is drawn by the player's own seek surface, so what a person picks here is what they
 * will see there. A drawn picture of a style would be a second implementation to keep in step.
 */
@Composable
private fun SeekStyleRow(chosen: SeekStyle, onChoose: (SeekStyle) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Text(
            text = stringResource(R.string.settings_seek_style),
            style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
            color = Venx.colors.text,
        )
        Spacer(Modifier.height(10.dp))
        PlayerSeekSurface(
            style = chosen,
            progress = 0.4f,
            elapsed = "1:24",
            total = "3:35",
        )
        if (chosen == SeekStyle.Ring) {
            // The ring lives on the play button, so the preview has to show it there or the
            // preview would be a picture of a different control than the one being chosen.
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                SeekRing(progress = 0.4f, diameter = VenxSize.play + 20.dp) {
                    Box(
                        Modifier
                            .size(VenxSize.play)
                            .clip(CircleShape)
                            .background(Venx.colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Venx.colors.onAccent,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    for (style in SeekStyle.entries) {
        ChoiceRow(
            label = style.label,
            selected = style == chosen,
            onClick = { onChoose(style) },
        )
    }
}
