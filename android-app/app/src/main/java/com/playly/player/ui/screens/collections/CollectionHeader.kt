package com.playly.player.ui.screens.collections

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.artwork.artwork
import com.playly.player.data.library.browse.CollectionKind
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.HeroHeader
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.TrackArtwork
import com.playly.player.ui.tracksSummaryLabel

/**
 * Big cover on the cover's colour, name, "artist · year" (album) or the folder path,
 * "N tracks · length", then shuffle / select and a round "Play". An artist page shows the
 * cover of their first album.
 */
@Composable
internal fun CollectionHeader(
    page: CollectionPage,
    title: String,
    subtitle: String?,
    onPlay: (shuffle: Boolean) -> Unit,
    onSelect: (() -> Unit)?,
) {
    val colors = PlaylyTheme.colors
    val cover = when (page.kind) {
        CollectionKind.Album -> page.group?.cover?.artwork()
        CollectionKind.Artist -> (page.albums.firstOrNull()?.cover ?: page.group?.cover)?.artwork()
        else -> null
    }
    val playable = page.queue.isNotEmpty()
    HeroHeader(
        title = title,
        tintFrom = cover,
        art = { size -> TrackArtwork(cover, size = size, placeholderIcon = page.kind.icon, shape = PlaylyTheme.shapes.medium, iconSize = 56.dp) },
        onPlay = if (playable) ({ onPlay(false) }) else null,
        playLabel = stringResource(R.string.action_play_all),
        subtitle = subtitle,
        meta = tracksSummaryLabel(page.queue.size, page.totalDurationMs),
        actions = {
            if (playable) {
                PlaylyIconButton(R.drawable.ic_shuffle, stringResource(R.string.action_shuffle_all), { onPlay(true) }, tint = colors.textSecondary)
            }
            if (onSelect != null) {
                PlaylyIconButton(R.drawable.ic_select, stringResource(R.string.action_select), onSelect, tint = colors.textSecondary)
            }
        },
    )
}
