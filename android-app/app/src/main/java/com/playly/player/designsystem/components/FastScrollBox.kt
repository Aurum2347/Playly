package com.playly.player.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A list with a fast-scroll handle on its end edge (long lists only). The handle shows while the
 * list moves and fades a moment later; dragging it jumps through the list and a bubble shows the
 * letter (or other [label]) of the place under the finger, with a tick on each new letter.
 * Positions are read in the layout phase, so scrolling recomposes nothing. Hidden from TalkBack:
 * its users scroll by other means.
 */
@Composable
fun FastScrollBox(
    state: LazyListState,
    modifier: Modifier = Modifier,
    minItems: Int = 60,
    label: (index: Int) -> String? = { null },
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        content()
        // Derived, so a scroll frame does not recompose this box.
        val long by remember(state, minItems) { derivedStateOf { state.layoutInfo.totalItemsCount >= minItems } }
        if (!long) return@BoxWithConstraints
        val density = LocalDensity.current
        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val labelOf by rememberUpdatedState(label)
        val trackPx = with(density) { (maxHeight - EDGE * 2).toPx() }
        val thumbPx = with(density) { THUMB_HEIGHT.toPx() }
        val range = (trackPx - thumbPx).coerceAtLeast(1f)

        var dragging by remember { mutableStateOf(false) }
        var dragTop by remember { mutableFloatStateOf(0f) }
        var target by remember { mutableIntStateOf(0) }
        var shown by remember { mutableStateOf(false) }
        val scrolling = state.isScrollInProgress
        LaunchedEffect(scrolling, dragging) {
            if (scrolling || dragging) shown = true else { delay(HIDE_DELAY_MS); shown = false }
        }

        fun listTop(): Float {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo.size.coerceAtLeast(1)
            val last = (info.totalItemsCount - visible).coerceAtLeast(1)
            return (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f) * range
        }

        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(PlaylyTheme.motion.fade()),
            exit = fadeOut(PlaylyTheme.motion.fade(PlaylyMotion.DURATION_MEDIUM)),
            modifier = Modifier.align(Alignment.TopEnd).fillMaxHeight().padding(vertical = EDGE).clearAndSetSemantics { },
        ) {
            Box(Modifier.fillMaxHeight()) {
                Row(
                    Modifier
                        .offset { IntOffset(0, (if (dragging) dragTop else listTop()).roundToInt()) }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragTop = listTop()
                                    dragging = true
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dy ->
                                change.consume()
                                dragTop = (dragTop + dy).coerceIn(0f, range)
                                val count = state.layoutInfo.totalItemsCount
                                val index = ((dragTop / range) * (count - 1)).roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))
                                if (index != target) {
                                    val before = labelOf(target)
                                    target = index
                                    if (labelOf(index) != before) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    scope.launch { state.scrollToItem(index) }
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val bubble = if (dragging) labelOf(target) else null
                    if (bubble != null) {
                        Box(
                            Modifier
                                .size(BUBBLE)
                                .background(PlaylyTheme.colors.accent, RoundedCornerShape(50, 50, 8, 50)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(bubble, color = PlaylyTheme.colors.onAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    // Wide touch area, narrow visible pill.
                    Box(Modifier.size(TOUCH_WIDTH, THUMB_HEIGHT), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(if (dragging) 8.dp else 5.dp, THUMB_HEIGHT)
                                .background(if (dragging) PlaylyTheme.colors.accent else PlaylyTheme.colors.textMuted.copy(alpha = 0.6f), CircleShape),
                        )
                    }
                }
            }
        }
    }
}

/** First letter of [text] in upper case, "#" for digits and signs, null for nothing. */
fun initialOf(text: String?): String? {
    val c = text?.trim()?.firstOrNull() ?: return null
    return if (c.isLetter()) c.uppercaseChar().let { if (it == 'Ё') "Е" else it.toString() } else "#"
}

private val EDGE = 8.dp
private val THUMB_HEIGHT = 44.dp
private val TOUCH_WIDTH = 28.dp
private val BUBBLE = 56.dp
private const val HIDE_DELAY_MS = 1200L
