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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venx.player.data.Duplicates
import com.venx.player.ui.components.EmptyState
import com.venx.player.ui.components.Hairline
import com.venx.player.ui.components.ScreenHeader
import com.venx.player.ui.theme.Venx
import com.venx.player.ui.theme.VenxSize

/**
 * The same song twice, and what to do about it.
 *
 * The screen is a review, not a cleaner: each group shows the copy the app would keep and why, and
 * every other copy can be taken out of the library one at a time. Nothing here deletes a file, and
 * every removal is offered back by the library's own undo bar, which is what makes this safe to
 * put in front of a person.
 *
 * The reason travels with the group so it can be disagreed with. A silent choice - "we kept this
 * one" - is the kind of thing a person cannot argue with, and this is their library.
 */
@Composable
fun DuplicatesScreen(
    groups: List<Duplicates.Group>,
    onRemove: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val c = Venx.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(
            title = "Duplicates",
            subtitle = when (groups.size) {
                0 -> "No song appears twice"
                1 -> "1 song appears twice"
                else -> "${groups.size} songs appear twice"
            },
            trailing = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = c.textMuted)
                }
            },
        )
        if (groups.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.ArrowBack,
                headline = "Nothing twice",
                sentence = "Every song in the library is here once. If two copies arrive later, " +
                    "they show up here with the one to keep already chosen.",
                actionLabel = "Back",
                onAction = onBack,
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(groups, key = { it.keep.id.raw }) { group ->
                Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(
                        text = group.keep.title,
                        style = Venx.type.title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                        color = c.text,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = "${group.keep.artist ?: "Unknown artist"} · ${group.reason}",
                        style = Venx.type.caption,
                        color = c.textMuted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    )
                    CopyRow(
                        title = "Keep this one",
                        detail = group.keep.relPath,
                        action = null,
                        onAction = {},
                    )
                    for (copy in group.others) {
                        CopyRow(
                            title = "Remove from the library",
                            detail = copy.relPath,
                            action = "Remove",
                            onAction = { onRemove(copy.id.raw) },
                        )
                    }
                    Hairline()
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun CopyRow(
    title: String,
    detail: String,
    action: String?,
    onAction: () -> Unit,
) {
    val c = Venx.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(VenxSize.rowHeight)
            .then(if (action != null) Modifier.clickable(onClick = onAction) else Modifier)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Venx.type.caption.copy(fontWeight = FontWeight.Medium), color = c.text)
            Text(detail, style = Venx.type.caption, color = c.textFaint, maxLines = 1)
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            Text(action, style = Venx.type.caption, color = c.accent)
        }
    }
}
