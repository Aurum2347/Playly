package com.playly.player.ui.transfer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.transfer.PackTrack
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIcon

/**
 * The pack's tracks, compact; a track the library already has is marked. Lazy and capped in
 * height (more under a large font) so ten thousand tracks or a short landscape window both fit.
 */
@Composable
internal fun PackTrackList(tracks: List<PackTrack>, present: Set<String>) {
    val colors = PlaylyTheme.colors
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val already = stringResource(R.string.pack_already_have)
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .heightIn(max = (LIST_HEIGHT * fontScale).dp)
            .clip(PlaylyTheme.shapes.medium)
            .background(colors.element)
            .border(PlaylyTheme.spacing.hairline, colors.borderSoft, PlaylyTheme.shapes.medium)
            .padding(horizontal = PlaylyTheme.spacing.sm, vertical = PlaylyTheme.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(tracks, key = { index, t -> "$index:${t.path}" }) { _, track ->
            val has = track.path in present
            val line = listOfNotNull(track.title, track.artist?.takeIf { it.isNotBlank() }).joinToString(" — ")
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = if (has) "$line, $already" else line },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
            ) {
                PlaylyIcon(
                    if (has) R.drawable.ic_check else R.drawable.ic_music_note,
                    contentDescription = null,
                    tint = if (has) colors.textFaint else colors.accent,
                    size = 16.dp,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        line,
                        style = PlaylyTheme.typography.subtitle,
                        color = if (has) colors.textMuted else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val LIST_HEIGHT = 168
