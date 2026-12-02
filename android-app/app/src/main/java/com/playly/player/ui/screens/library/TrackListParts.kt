package com.playly.player.ui.screens.library

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.components.HeaderAction
import com.playly.player.designsystem.components.HeaderActions
import com.playly.player.core.formatClock
import com.playly.player.data.artwork.artwork
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.library.LibraryContent
import com.playly.player.data.library.TrackSort
import com.playly.player.data.library.scan.ScanProgress
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.listItemMotion
import com.playly.player.designsystem.components.BackgroundTaskIndicator
import com.playly.player.designsystem.components.MediaRow
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackSelection
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.ui.tracksSummaryLabel

/**
 * Top of the track list (under the filter field): count and total length, a quiet indicator while
 * a rescan runs, then "Play", "Shuffle" and the sort. The page title already says "All tracks";
 * selecting starts with a long press on a row.
 */
@Composable
fun TrackListHeader(
    content: LibraryContent.Tracks,
    progress: ScanProgress?,
    sort: TrackSort?,
    onSort: (TrackSort) -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
    /** Replaces "N tracks · length", e.g. while a filter is on. */
    summary: String? = null,
    /** 2.2 S2c: "Add" (folder / files / pack) after Shuffle; its label drops first when room is short. */
    onAdd: (() -> Unit)? = null,
) {
    val motion = PlaylyTheme.motion
    Column(modifier.fillMaxWidth().padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.xs)) {
        Text(
            summary ?: tracksSummaryLabel(content.count, content.totalDurationMs),
            style = PlaylyTheme.typography.subtitle,
            color = PlaylyTheme.colors.textMuted,
        )
        AnimatedVisibility(
            visible = progress != null,
            enter = fadeIn(motion.standard()) + expandVertically(motion.standard()),
            exit = fadeOut(motion.exit()) + shrinkVertically(motion.exit()),
        ) {
            BackgroundTaskIndicator(
                label = stringResource(R.string.state_scanning_found, progress?.found ?: 0),
                modifier = Modifier.padding(top = PlaylyTheme.spacing.xs),
            )
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            PlaylyButton(stringResource(R.string.action_play_all), onPlayAll, icon = R.drawable.ic_play)
            PlaylyButton(
                stringResource(R.string.action_shuffle_all),
                onShuffleAll,
                style = PlaylyButtonStyle.Secondary,
                icon = R.drawable.ic_shuffle,
            )
            if (onAdd != null) {
                HeaderActions(listOf(HeaderAction(R.drawable.ic_add, stringResource(R.string.action_add), onAdd))) {
                    if (sort != null) SortButton(sort, onSort)
                }
            } else if (sort != null) {
                Spacer(Modifier.weight(1f))
                SortButton(sort, onSort)
            }
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
    }
}

@Composable
private fun SortButton(sort: TrackSort, onSort: (TrackSort) -> Unit) =
    SortButton(TrackSort.entries, sort, { it.label }, onSort)

/** Current order as a small label; the menu marks the chosen one with a check and for TalkBack. */
@Composable
fun <T> SortButton(options: List<T>, sort: T, labelOf: (T) -> Int, onSort: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(labelOf(sort))
    val description = stringResource(R.string.sort_current, label)
    Box(modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = PlaylyTheme.spacing.minTouch)
                .clip(PlaylyTheme.shapes.pill)
                .clickable(interaction, LocalIndication.current, role = Role.Button) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = PlaylyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The arrows also slide when the order changes.
            PlaylyIcon(R.drawable.ic_sort, contentDescription = null, tint = colors.textSecondary, size = 20.dp, interaction = interaction, playOn = sort)
            Spacer(Modifier.width(PlaylyTheme.spacing.xxs))
            Text(label, style = PlaylyTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.surfaceOverlay,
            shape = PlaylyTheme.shapes.medium,
        ) {
            options.forEach { option ->
                val chosen = option == sort
                DropdownMenuItem(
                    text = { Text(stringResource(labelOf(option)), style = PlaylyTheme.typography.body, color = colors.textPrimary) },
                    onClick = {
                        open = false
                        if (!chosen) onSort(option)
                    },
                    trailingIcon = if (chosen) {
                        { PlaylyIcon(R.drawable.ic_check, contentDescription = null, size = 20.dp) }
                    } else {
                        null
                    },
                    modifier = Modifier.semantics { selected = chosen },
                )
            }
        }
    }
}

val TrackSort.label: Int
    get() = when (this) {
        TrackSort.Title -> R.string.sort_title
        TrackSort.Artist -> R.string.sort_artist
        TrackSort.Album -> R.string.sort_album
        TrackSort.DateAdded -> R.string.sort_date_added
        TrackSort.Oldest -> R.string.sort_date_oldest
        TrackSort.Duration -> R.string.sort_duration
    }

/** Labels every track row shares; resolved once per list instead of once per row. */
@Immutable
class TrackRowLabels(val select: String)

@Composable
fun rememberTrackRowLabels(): TrackRowLabels {
    val select = stringResource(R.string.action_select)
    return remember(select) { TrackRowLabels(select) }
}

/**
 * Virtualised track rows keyed by track id: rows are recycled, covers load lazily at row size,
 * and the list keeps its place when tracks are added or re-sorted. [onPlay] gets the index and
 * the row's key (to anchor the player animation); "⋮" and a long press open the track menu.
 */
fun LazyListScope.trackItems(
    tracks: List<TrackListItem>,
    nowPlayingId: Long?,
    selection: TrackSelection? = null,
    /** Shared row labels from [rememberTrackRowLabels]; without them each row resolves its own. */
    labels: TrackRowLabels? = null,
    onPlay: (index: Int, key: Any) -> Unit,
) {
    itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
        val actions = LocalTrackActions.current
        val text = labels ?: rememberTrackRowLabels()
        val subtitle = trackSubtitle(track)
        val artwork = remember(track) { track.artwork() }
        val selected = selection?.ids?.let { track.id in it }
        MediaRow(
            title = track.title,
            subtitle = subtitle,
            trailingText = if (track.durationMs > 0) formatClock(track.durationMs) else null,
            artwork = artwork,
            isActive = track.id == nowPlayingId,
            onClick = { if (selected != null) selection?.toggle(track.id) else onPlay(index, track.id) },
            onMore = if (selected != null) null else actions?.let { a -> { a.open(TrackTarget(track.id, track.title, subtitle, artwork)) } },
            // Where the list can select, a long press starts selecting with this track ticked
            // (and toggles it while selecting); the "⋮" still opens the menu.
            onLongClick = selection?.let { s -> { s.hold(track.id) } },
            longClickLabel = text.select,
            trailing = if (selected != null) { { SelectionCheck(selected) } } else null,
            selected = selected,
            modifier = listItemMotion(),
        )
    }
}

/**
 * Check box at the end of a row while selecting; the row itself is the touch target. Ticking
 * cross-fades the box and gives it a small pop (both still under "reduce motion").
 */
@Composable
fun SelectionCheck(checked: Boolean) {
    val motion = PlaylyTheme.motion
    val scale by animateFloatAsState(if (checked) 1f else CHECK_REST_SCALE, motion.pop(), label = "checkPop")
    Crossfade(checked, Modifier.padding(horizontal = PlaylyTheme.spacing.sm).graphicsLayer {
        scaleX = scale
        scaleY = scale
    }, animationSpec = motion.fade(), label = "check") { on ->
        PlaylyIcon(
            if (on) R.drawable.ic_checkbox_on else R.drawable.ic_checkbox_off,
            contentDescription = null,
            tint = if (on) PlaylyTheme.colors.accent else PlaylyTheme.colors.textMuted,
        )
    }
}

private const val CHECK_REST_SCALE = 0.92f

@Composable
fun trackSubtitle(track: TrackListItem): String {
    val parts = listOfNotNull(track.artist, track.album).filter { it.isNotBlank() }
    return if (parts.isEmpty()) stringResource(R.string.unknown_artist) else parts.joinToString(" · ")
}
