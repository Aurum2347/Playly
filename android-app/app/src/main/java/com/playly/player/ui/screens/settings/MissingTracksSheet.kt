package com.playly.player.ui.screens.settings

import com.playly.player.designsystem.listItemMotion
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.db.TrackEntity
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.SettingsRow
import com.playly.player.designsystem.components.SheetAction
import com.playly.player.ui.rememberOpenDocument

/**
 * Tracks whose files are gone (desktop "Найти файл"): each can get its file back from a scanned
 * folder, keeping playlists, favourite and history; or all of them can be forgotten.
 */
@Composable
internal fun MissingTracksSheet(
    tracks: List<TrackEntity>,
    onLocate: (id: Long, file: Uri) -> Unit,
    onForgetAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The last one found closes the sheet by itself.
    var hadTracks by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tracks.isEmpty()) {
        if (tracks.isNotEmpty()) hadTracks = true else if (hadTracks) onDismiss()
    }
    var picking by rememberSaveable { mutableStateOf<Long?>(null) }
    val pick = rememberOpenDocument(arrayOf("audio/*")) { uri -> picking?.let { onLocate(it, uri) } }
    val spacing = PlaylyTheme.spacing
    PlaylySheet(onDismiss) { close ->
        Text(
            stringResource(R.string.missing_tracks_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = spacing.page, vertical = spacing.xs),
        )
        Text(
            stringResource(R.string.missing_tracks_hint),
            style = PlaylyTheme.typography.caption,
            color = PlaylyTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = spacing.page).padding(bottom = spacing.sm),
        )
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(tracks, key = { it.id }) { track ->
                SettingsRow(
                    title = track.title,
                    subtitle = track.fileName,
                    modifier = listItemMotion(),
                    trailing = {
                        PlaylyButton(
                            text = stringResource(R.string.missing_tracks_find),
                            onClick = {
                                picking = track.id
                                pick()
                            },
                            style = PlaylyButtonStyle.Text,
                        )
                    },
                )
            }
        }
        SheetAction(R.drawable.ic_delete, stringResource(R.string.settings_forget_unavailable_title), onClick = {
            close { onForgetAll() }
        })
    }
}
