package com.playly.player.ui.screens.playlists

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import com.playly.player.designsystem.listItemMotion
import com.playly.player.designsystem.popIn
import com.playly.player.ui.screens.library.SelectionCheck
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.playly.player.R
import com.playly.player.core.formatClock
import com.playly.player.data.artwork.artwork
import com.playly.player.data.db.PlaylistTrackRow
import com.playly.player.data.playlists.PlaylistRules
import com.playly.player.data.playlists.PlaylistSort
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.MediaRow
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.ReorderableListState
import com.playly.player.designsystem.components.RowReorder
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.dragHandle
import com.playly.player.designsystem.components.rememberReorderableListState
import com.playly.player.designsystem.components.reorderable
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.PlaylistEntryRef
import com.playly.player.ui.actions.TrackSelection
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import com.playly.player.ui.screens.library.revealHeader
import com.playly.player.ui.screens.library.trackSubtitle

/**
 * Header and the playlist's tracks. Normally a row plays on tap. Hold and let go (or the pencil
 * in the top bar) starts selecting: every row gets a check box, a tap or another hold toggles it,
 * and in the user's own order a drag handle shows too. Hold and move drags a row in either mode
 * (own order only); the new order is saved when the finger lifts. TalkBack gets "move up / down"
 * instead of dragging and hears each row as a check box while selecting.
 * Unavailable files stay in place, dimmed.
 */
@Composable
internal fun PlaylistTracks(
    page: PlaylistPage,
    nowPlayingId: Long?,
    viewModel: PlaylistViewModel,
    onAddTracks: () -> Unit,
    selection: TrackSelection,
    listState: LazyListState = rememberLazyListState(),
) {
    val editing = selection.isActive
    val selectLabel = stringResource(R.string.action_select)
    val toggleLabel = stringResource(R.string.selection_hold_label)
    val motion = PlaylyTheme.motion
    val origins = rememberListOrigin(listState)
    val launcher = LocalPlayerLauncher.current
    val actions = LocalTrackActions.current
    val scope = rememberCoroutineScope()
    val manual = page.sort == PlaylistSort.Manual
    val name = page.card.name
    val banner by viewModel.banner.collectAsStateWithLifecycle()

    // While dragging, the list shows this local order; it gives way to the saved one afterwards.
    var dragOrder by remember { mutableStateOf<List<PlaylistTrackRow>?>(null) }
    val rows = dragOrder ?: page.rows
    val reorder = rememberReorderableListState(
        listState = listState,
        onMove = { from, to ->
            val list = dragOrder ?: page.rows
            val a = list.indexOfFirst { rowKey(it) == from }
            val b = list.indexOfFirst { rowKey(it) == to }
            if (a >= 0 && b >= 0) dragOrder = PlaylistRules.moved(list, a, b)
        },
        onDrop = { key ->
            val list = dragOrder
            val at = list?.indexOfFirst { rowKey(it) == key } ?: -1
            if (list != null && at >= 0) viewModel.move(list[at].entryId, at)
        },
        canMoveOver = { it is String && it.startsWith(ROW_PREFIX) },
    )
    LaunchedEffect(page.rows) { if (reorder.draggingKey == null) dragOrder = null }
    // Holding a row and moving it in another order: offer the user's own order instead.
    var askManual by remember { mutableStateOf(false) }
    if (askManual) {
        ConfirmDialog(
            title = stringResource(R.string.reorder_need_manual_title),
            message = stringResource(R.string.reorder_need_manual_message, stringResource(R.string.sort_manual)),
            confirmLabel = stringResource(R.string.reorder_switch_to_manual),
            onConfirm = {
                askManual = false
                scope.revealHeader(listState, headerIndex = 0)
                viewModel.setSort(PlaylistSort.Manual)
            },
            onDismiss = { askManual = false },
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().then(origins.modifier),
        contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md),
    ) {
        item(key = HEADER, contentType = "header") {
            PlaylistHeader(
                page = page,
                banner = banner?.let { it to viewModel.bannerFile(it) },
                onPlay = { shuffle -> viewModel.commands.play(page.card.id, name, shuffle) { launcher.trackStarted(origins.of(HEADER)) } },
                onAddTracks = onAddTracks,
                listState = listState,
                onSort = { sort ->
                    scope.revealHeader(listState, headerIndex = 0)
                    viewModel.setSort(sort)
                },
            )
        }
        if (editing && !manual && rows.isNotEmpty()) {
            item(key = "sort-hint", contentType = "hint") {
                Text(
                    stringResource(R.string.playlist_edit_sort_hint, stringResource(R.string.sort_manual)),
                    style = PlaylyTheme.typography.caption,
                    color = PlaylyTheme.colors.textMuted,
                    modifier = Modifier
                        .animateItem(fadeInSpec = motion.fade(), placementSpec = null, fadeOutSpec = motion.fade())
                        .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xxs),
                )
            }
        }
        if (rows.isEmpty()) item(key = "empty", contentType = "empty") { PlaylistEmptyNote(onAddTracks) }
        itemsIndexed(rows, key = { _, row -> rowKey(row) }, contentType = { _, _ -> "track" }) { index, row ->
            val key = rowKey(row)
            val subtitle = trackSubtitle(row.track)
            val artwork = remember(row.track) { row.track.artwork() }
            val checked = editing && selection.isSelected(row.entryId)
            MediaRow(
                title = row.track.title,
                subtitle = subtitle,
                trailingText = if (row.track.durationMs > 0) formatClock(row.track.durationMs) else null,
                artwork = artwork,
                isActive = row.isAvailable && row.track.id == nowPlayingId,
                dimmed = !row.isAvailable,
                onClick = {
                    if (editing) {
                        selection.toggle(row.entryId)
                    } else {
                        viewModel.play(rows, row, name)
                        if (row.isAvailable) launcher.trackStarted(origins.of(key))
                    }
                },
                onMore = if (editing) null else actions?.let { a ->
                    {
                        a.open(
                            TrackTarget(
                                row.track.id, row.track.title, subtitle, artwork,
                                playlistEntry = PlaylistEntryRef(page.card.id, name, row.entryId),
                            ),
                        )
                    }
                },
                // Hold and let go: start selecting with this row ticked, or toggle it while selecting.
                onLongClick = { selection.hold(row.entryId) },
                longClickLabel = if (editing) toggleLabel else selectLabel,
                selected = if (editing) checked else null,
                leading = if (editing) {
                    { Box(Modifier.popIn(motion)) { SelectionCheck(checked) } }
                } else {
                    null
                },
                trailing = if (editing && manual) {
                    { Box(Modifier.popIn(motion)) { DragHandle(reorder, key) } }
                } else {
                    null
                },
                reorder = RowReorder(reorder, key, canMove = manual, onBlocked = { askManual = true }),
                accessibilityActions = if (manual) moveActions(index, rows.size) { to -> viewModel.move(row.entryId, to) } else emptyList(),
                modifier = if (reorder.isMoving(key)) Modifier.reorderable(reorder, key) else listItemMotion(),
            )
        }
    }
}

@Composable
private fun DragHandle(state: ReorderableListState, key: Any) {
    Box(Modifier.size(PlaylyTheme.spacing.minTouch).dragHandle(state, key), contentAlignment = Alignment.Center) {
        PlaylyIcon(R.drawable.ic_drag_handle, contentDescription = null, tint = PlaylyTheme.colors.textMuted)
    }
}

/** TalkBack cannot drag: "Move up" / "Move down" do the same one step at a time. */
@Composable
internal fun moveActions(index: Int, size: Int, move: (Int) -> Unit): List<CustomAccessibilityAction> {
    val up = stringResource(R.string.action_move_up)
    val down = stringResource(R.string.action_move_down)
    return buildList {
        if (index > 0) add(CustomAccessibilityAction(up) { move(index - 1); true })
        if (index in 0 until size - 1) add(CustomAccessibilityAction(down) { move(index + 1); true })
    }
}

private const val HEADER = "playlist-header"
private const val ROW_PREFIX = "e"
private fun rowKey(row: PlaylistTrackRow): Any = "$ROW_PREFIX${row.entryId}"
