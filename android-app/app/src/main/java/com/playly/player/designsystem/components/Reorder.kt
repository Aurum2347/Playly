package com.playly.player.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Drag-to-reorder for a LazyColumn whose rows have stable keys (spec §11: neighbours slide
 * smoothly, the list scrolls when the row nears an edge). The caller keeps its own list:
 * [onMove] swaps two keys in it while the finger moves, [onDrop] commits once it lifts.
 * Rows that must not move (headers, the current track) are excluded by [canMoveOver].
 * The picked row rises (shadow, a little larger) and, when let go, glides into its slot.
 */
@Stable
class ReorderableListState internal constructor(
    val listState: LazyListState,
    private val scope: CoroutineScope,
) {
    internal var onMove: (from: Any, to: Any) -> Unit = { _, _ -> }
    internal var onDrop: (key: Any) -> Unit = {}
    internal var canMoveOver: (key: Any) -> Boolean = { true }
    internal var reduced = false

    /** Key of the row under the finger, or null. */
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    /** The row that was just let go and is still gliding into its slot. */
    var settlingKey by mutableStateOf<Any?>(null)
        private set
    private var dragged by mutableFloatStateOf(0f)
    private var startOffset = 0
    private var autoScroll: Job? = null
    private var settleJob: Job? = null
    private val settle = Animatable(0f)

    /** 0 = resting, 1 = fully lifted (scale and shadow follow it). */
    internal val lift = Animatable(0f)

    /** True while [key] is lifted or settling: it is drawn by [reorderable] instead of animateItem. */
    fun isMoving(key: Any): Boolean = draggingKey == key || settlingKey == key

    /** How far the dragged row is drawn from its laid-out place. */
    val displacement: Float
        get() = draggingInfo()?.let { startOffset + dragged - it.offset } ?: 0f

    internal fun offsetOf(key: Any): Float = when (key) {
        draggingKey -> displacement
        settlingKey -> settle.value
        else -> 0f
    }

    internal fun start(key: Any): Boolean {
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
        settleJob?.cancel()
        settlingKey = null
        draggingKey = key
        startOffset = info.offset
        dragged = 0f
        autoScroll?.cancel()
        autoScroll = scope.launch {
            while (isActive) {
                withFrameNanos { }
                val speed = edgeSpeed()
                if (speed != 0f) {
                    listState.scrollBy(speed)
                    swapIfNeeded()
                }
            }
        }
        scope.launch {
            if (reduced) lift.snapTo(1f) else lift.animateTo(1f, PlaylyMotion().softSpring())
        }
        return true
    }

    internal fun drag(deltaY: Float) {
        if (draggingKey == null) return
        dragged += deltaY
        swapIfNeeded()
    }

    /** Let go: the order is committed with [onDrop] and the row glides into its slot. */
    internal fun end() {
        val key = draggingKey
        val from = displacement
        stop()
        if (key == null) return
        onDrop(key)
        land(key, from)
    }

    /** Let go without moving (a plain long press): nothing is committed. */
    internal fun cancel() {
        val key = draggingKey ?: return
        val from = displacement
        stop()
        land(key, from)
    }

    private fun land(key: Any, from: Float) {
        settlingKey = key
        settleJob?.cancel()
        settleJob = scope.launch {
            settle.snapTo(from)
            val down = launch { if (reduced) lift.snapTo(0f) else lift.animateTo(0f, tween(PlaylyMotion.DURATION_MEDIUM, easing = PlaylyMotion.Smooth)) }
            if (!reduced) settle.animateTo(0f, PlaylyMotion().softSpring()) else settle.snapTo(0f)
            down.join()
            if (settlingKey == key) settlingKey = null
        }
    }

    internal fun stop() {
        autoScroll?.cancel()
        autoScroll = null
        draggingKey = null
        dragged = 0f
    }

    private fun draggingInfo(): LazyListItemInfo? {
        val key = draggingKey ?: return null
        return listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    }

    private fun swapIfNeeded() {
        val info = draggingInfo() ?: return
        val top = info.offset + displacement
        val middle = top + info.size / 2f
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.key != info.key && middle >= item.offset && middle <= item.offset + item.size
        } ?: return
        if (!canMoveOver(target.key)) return
        // Keep the viewport still when the first visible row takes part in the swap.
        if (info.index == listState.firstVisibleItemIndex || target.index == listState.firstVisibleItemIndex) {
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        onMove(info.key, target.key)
    }

    /** Pixels per frame to scroll while the dragged row sits past an edge of the list. */
    private fun edgeSpeed(): Float {
        val info = draggingInfo() ?: return 0f
        val layout = listState.layoutInfo
        val top = info.offset + displacement
        return ReorderRules.edgeSpeed(top, info.size, layout.viewportStartOffset, layout.viewportEndOffset, dragged)
    }
}

/** Pure maths of reordering, kept apart for tests. */
object ReorderRules {
    const val MAX_SCROLL_PX = 24f

    /** What a held row does once the finger moves past the touch slop. */
    enum class HoldMove { Drag, Blocked, Ignore }

    /**
     * [canMove] false (another sort order): offer the user's own order. [canMove] true but the
     * row could not be lifted (it was not laid out at that moment): just let the touch go; the
     * own order is already on, so "switch to it?" would be wrong.
     */
    fun holdMove(canMove: Boolean, lifted: Boolean): HoldMove = when {
        lifted -> HoldMove.Drag
        canMove -> HoldMove.Ignore
        else -> HoldMove.Blocked
    }

    /** Faster the deeper the row reaches into the band (60 % of a row) at either edge. */
    fun edgeSpeed(top: Float, size: Int, viewportStart: Int, viewportEnd: Int, dragged: Float): Float {
        val zone = size * 0.6f
        val start = viewportStart + zone
        val end = viewportEnd - zone
        val bottom = top + size
        return when {
            bottom > end && dragged > 0 -> ((bottom - end) / zone).coerceIn(0f, 1f) * MAX_SCROLL_PX
            top < start && dragged < 0 -> -((start - top) / zone).coerceIn(0f, 1f) * MAX_SCROLL_PX
            else -> 0f
        }
    }
}

@Composable
fun rememberReorderableListState(
    listState: LazyListState,
    onMove: (from: Any, to: Any) -> Unit,
    onDrop: (key: Any) -> Unit,
    canMoveOver: (key: Any) -> Boolean = { true },
): ReorderableListState {
    val scope = rememberCoroutineScope()
    val state = remember(listState, scope) { ReorderableListState(listState, scope) }
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val can by rememberUpdatedState(canMoveOver)
    state.onMove = { a, b -> move(a, b) }
    state.onDrop = { drop(it) }
    state.canMoveOver = { can(it) }
    state.reduced = PlaylyTheme.motion.reduced
    return state
}

/**
 * Put on the row [key]: while it is lifted it follows the finger above its neighbours, with a
 * shadow and a slight zoom; let go, it glides into its slot.
 */
@Composable
fun Modifier.reorderable(state: ReorderableListState, key: Any): Modifier {
    if (!state.isMoving(key)) return this
    val shape = PlaylyTheme.shapes.small
    val raised = PlaylyTheme.colors.surfaceRaised
    return zIndex(1f)
        .graphicsLayer {
            val l = state.lift.value
            translationY = state.offsetOf(key)
            scaleX = 1f + (LIFT_SCALE - 1f) * l
            scaleY = 1f + (LIFT_SCALE - 1f) * l
            shadowElevation = LIFT_ELEVATION.toPx() * l.coerceIn(0f, 1f)
            this.shape = shape
            clip = true
        }
        .drawBehind { drawRect(raised.copy(alpha = state.lift.value.coerceIn(0f, 1f))) }
}

private const val LIFT_SCALE = 1.03f
private val LIFT_ELEVATION = 10.dp

/**
 * How a row takes part in reordering by holding it: hold and move = drag it (when [canMove]),
 * hold and let go = the row's usual long press. With [canMove] false a hold and move calls
 * [onBlocked] instead (e.g. "switch to your own order?").
 */
class RowReorder(
    val state: ReorderableListState,
    val key: Any,
    val canMove: Boolean = true,
    val onBlocked: (() -> Unit)? = null,
)

/**
 * The hold gesture of [RowReorder]. Put it inside the row's clickable (later in the chain) so it
 * sees the pointer first: once the hold fires, it takes every move and the lift of the finger,
 * so neither a tap nor the list's own scrolling follows.
 */
@Composable
fun Modifier.holdToReorder(reorder: RowReorder, onHoldRelease: (() -> Unit)?): Modifier {
    val haptics = LocalHapticFeedback.current
    val release by rememberUpdatedState(onHoldRelease)
    val latest by rememberUpdatedState(reorder)
    return pointerInput(reorder.state, reorder.key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val r = latest
            var lifted = r.canMove && r.state.start(r.key)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            var moved = false
            var total = Offset.Zero
            var finished = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == held.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    val delta = change.positionChange()
                    change.consume()
                    total += delta
                    if (!moved && total.getDistance() > viewConfiguration.touchSlop) {
                        moved = true
                        // The lift may have missed the row's layout at the hold; one more try.
                        if (!lifted && r.canMove) lifted = r.state.start(r.key)
                        when (ReorderRules.holdMove(r.canMove, lifted)) {
                            ReorderRules.HoldMove.Drag -> r.state.drag(total.y)
                            ReorderRules.HoldMove.Blocked -> {
                                r.onBlocked?.invoke()
                                break
                            }
                            ReorderRules.HoldMove.Ignore -> break
                        }
                    } else if (moved && lifted) {
                        r.state.drag(delta.y)
                    }
                }
                finished = true
            } finally {
                when {
                    lifted && moved -> {
                        if (finished) haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        r.state.end()
                    }
                    lifted -> r.state.cancel()
                }
            }
            if (!moved) release?.invoke()
            // A blocked (or failed) drag: swallow the rest of this touch.
            if (moved && !lifted) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
            }
        }
    }
}

/** Put on the drag handle: dragging it moves the row [key]. */
@Composable
fun Modifier.dragHandle(state: ReorderableListState, key: Any): Modifier {
    val haptics = LocalHapticFeedback.current
    return pointerInput(state, key) {
        detectDragGestures(
            onDragStart = { if (state.start(key)) haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            onDrag = { change, amount ->
                change.consume()
                state.drag(amount.y)
            },
            onDragEnd = {
                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                state.end()
            },
            onDragCancel = { state.end() },
        )
    }
}
