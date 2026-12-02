package com.playly.player.ui.actions

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.playly.player.R
import com.playly.player.data.db.TrackListItem
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.ui.transfer.rememberTransferTracks

/** Pure rules of multi-select, kept apart for tests. A null set means "not selecting". */
object SelectionRules {
    fun toggle(current: Set<Long>, id: Long): Set<Long> = if (id in current) current - id else current + id

    /** Selected ids in the order the user sees them ([order] may hold an id more than once only by mistake). */
    fun pick(current: Set<Long>, order: List<Long>): List<Long> = order.filter { it in current }.distinct()

    fun allSelected(current: Set<Long>, order: List<Long>): Boolean =
        order.isNotEmpty() && order.all { it in current }

    /** "Select all" / "Clear": all of [order] when not everything is ticked yet, otherwise none. */
    fun toggleAll(current: Set<Long>, order: List<Long>): Set<Long> =
        if (allSelected(current, order)) emptySet() else order.toCollection(LinkedHashSet())

    /** Ids that left the list (deleted, removed elsewhere) leave the selection too. */
    fun retain(current: Set<Long>, present: Set<Long>): Set<Long> =
        if (current.all { it in present }) current else current.filterTo(LinkedHashSet()) { it in present }

    /**
     * Hold and let go on a row: starts selecting with it ticked, or toggles it while selecting.
     */
    fun hold(current: Set<Long>?, id: Long): Set<Long> = if (current == null) setOf(id) else toggle(current, id)

    /**
     * The screen's back stack entry paused. When the activity itself stays resumed, another tab or
     * screen is taking over and the selection ends; when the whole activity pauses (rotation,
     * Home, a system picker) it stays.
     */
    fun endsOnPause(hostResumed: Boolean): Boolean = hostResumed
}

/**
 * Multi-select of tracks (or playlist entries). Off until the user holds a row (or taps
 * "Select"); while on, a row tap toggles the row and the top bar offers bulk actions. Survives
 * rotation, but ends when the user goes to another tab or screen (2.1 fix 3.1).
 */
@Stable
class TrackSelection internal constructor(initial: Set<Long>?) {
    /** Null while not selecting. */
    var ids: Set<Long>? by mutableStateOf(initial)
        private set

    val isActive: Boolean get() = ids != null

    fun start() {
        ids = emptySet()
    }

    fun close() {
        ids = null
    }

    /** Long press on a row: selection starts with that track already ticked. */
    fun startWith(id: Long) {
        ids = setOf(id)
    }

    fun toggle(id: Long) {
        val current = ids ?: return
        ids = SelectionRules.toggle(current, id)
    }

    /** Hold and let go: [startWith] when not selecting, otherwise [toggle]. */
    fun hold(id: Long) {
        ids = SelectionRules.hold(ids, id)
    }

    fun isSelected(id: Long): Boolean = ids?.contains(id) == true

    fun setAll(tracks: List<TrackListItem>, selected: Boolean) {
        if (ids == null) return
        ids = if (selected) tracks.mapTo(LinkedHashSet()) { it.id } else emptySet()
    }

    /** "Select all" when something is missing, otherwise "Clear", over ids in screen order. */
    fun toggleAll(order: List<Long>) {
        val current = ids ?: return
        ids = SelectionRules.toggleAll(current, order)
    }

    fun retain(present: Set<Long>) {
        val current = ids ?: return
        ids = SelectionRules.retain(current, present)
    }

    /** Selected tracks in the order of [tracks] (the order the user sees). */
    fun pick(tracks: List<TrackListItem>): List<Long> = pickIds(tracks.map { it.id })

    fun pickIds(order: List<Long>): List<Long> = ids?.let { SelectionRules.pick(it, order) } ?: emptyList()

    companion object {
        /** First element 1 = selecting, then the ids. */
        val Saver = Saver<TrackSelection, LongArray>(
            save = { s -> s.ids?.let { longArrayOf(1L) + it.toLongArray() } ?: longArrayOf(0L) },
            restore = { a -> TrackSelection(if (a.firstOrNull() == 1L) a.drop(1).toCollection(LinkedHashSet()) else null) },
        )
    }
}

/**
 * Selection state of a screen: saved across rotation, ended when the screen's back stack entry
 * pauses while the activity stays resumed (the user switched tab or opened another screen).
 */
@Composable
fun rememberTrackSelection(): TrackSelection {
    val selection = rememberSaveable(saver = TrackSelection.Saver) { TrackSelection(null) }
    val owner = LocalLifecycleOwner.current
    val host = LocalActivity.current as? LifecycleOwner
    DisposableEffect(owner, host) {
        val observer = LifecycleEventObserver { _, event ->
            // Pause, not stop: it comes as the leaving transition starts, before the screen's
            // state is saved for the back stack. The host's state has already moved down when
            // its own pause reaches this entry.
            if (event == Lifecycle.Event.ON_PAUSE && selection.isActive && host != null && host !== owner) {
                val hostResumed = host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                if (SelectionRules.endsOnPause(hostResumed)) selection.close()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return selection
}

/**
 * Top bar while selecting: "Done", count, select all / clear, and the bulk actions
 * ("Play next", "Add to queue", "Add to playlist", "Transfer"). Back ends the selection.
 */
@Composable
fun SelectionTopBar(selection: TrackSelection, tracks: List<TrackListItem>) {
    val picked = selection.pick(tracks)
    SelectionTopBar(
        selection = selection,
        order = tracks.map { it.id },
        trackIds = { picked },
    )
}

/**
 * The same bar over any list: [order] are the selectable ids in screen order (track ids or
 * playlist entry ids); [trackIds] turns the ticked ones into the tracks the actions get.
 */
@Composable
fun SelectionTopBar(selection: TrackSelection, order: List<Long>, trackIds: () -> List<Long>) {
    val actions = LocalTrackActions.current
    val transfer = rememberTransferTracks()
    BackHandler(enabled = selection.isActive) { selection.close() }
    val count = selection.pickIds(order).size
    val allSelected = selection.ids?.let { SelectionRules.allSelected(it, order) } == true
    PlaylyTopBar(
        title = if (count == 0) stringResource(R.string.selection_nothing) else stringResource(R.string.selection_count, count),
        leading = { PlaylyIconButton(R.drawable.ic_close, stringResource(R.string.selection_close), selection::close) },
        // Up to six icons share the bar with the title: a smaller one that wraps instead of "Отметь…".
        compactTitle = true,
        actions = {
            PlaylyIconButton(
                if (allSelected) R.drawable.ic_checkbox_off else R.drawable.ic_select_all,
                stringResource(if (allSelected) R.string.selection_none else R.string.selection_all),
                { selection.toggleAll(order) },
            )
            val pick = { trackIds().distinct() }
            SelectionBulkActions(
                enabled = count > 0 && actions != null,
                actions = listOf(
                    BulkAction(R.drawable.ic_play_next, stringResource(R.string.track_menu_play_next)) {
                        actions?.queue(trackIds(), next = true)
                        selection.close()
                    },
                    BulkAction(R.drawable.ic_queue_music, stringResource(R.string.track_menu_add_to_queue)) {
                        actions?.queue(trackIds(), next = false)
                        selection.close()
                    },
                    BulkAction(R.drawable.ic_playlist_add, stringResource(R.string.track_menu_add_to_playlist), pinned = true) {
                        actions?.openAddToPlaylist(pick())
                        selection.close()
                    },
                    // 2.2: the ticked tracks into a ".playly" pack (send or save).
                    BulkAction(R.drawable.ic_share, stringResource(R.string.transfer_action)) {
                        transfer(pick())
                        selection.close()
                    },
                ),
            )
        },
    )
}
