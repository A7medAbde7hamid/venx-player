package com.venx.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.android.R
import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.theme.Venx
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
            // Not a choice, so no tick: this row does something and says what it will hand over
            // before it does it. The sentence is the promise - nothing leaves the phone until
            // he picks where - and it is on the screen rather than in a permission dialog.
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
