package com.playly.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import com.playly.player.R
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.launch
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.data.artwork.Artwork
import com.playly.player.playback.QueueEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Pure rules of the cover pager, kept apart for unit tests. */
internal object CoverPagerRules {
    /** Pull past this share of the cover, or fling, to change the track. */
    const val SKIP_FRACTION = 0.28f

    /** px/s; a fling counts only in the direction the finger moved. */
    const val FLING_VELOCITY = 1800f

    /** Where nothing follows, the cover gives only this share of the drag. */
    const val RESISTANCE = 0.25f

    /** The covers either side rest this much smaller and come up to full size as they slide in. */
    const val NEIGHBOR_SCALE = 0.9f

    /** Commit on release? Needs somewhere to go: [allowed] for the drag's direction. */
    fun commits(dragPx: Float, velocityPx: Float, widthPx: Float, allowed: Boolean): Boolean {
        if (!allowed || dragPx == 0f) return false
        val flung = abs(velocityPx) > FLING_VELOCITY && (velocityPx > 0) == (dragPx > 0)
        return abs(dragPx) > widthPx * SKIP_FRACTION || flung
    }

    /** 0 at rest, 1 when a neighbour is centred ([pagePx] = cover width plus the gap). */
    fun progress(dragPx: Float, pagePx: Float): Float = (abs(dragPx) / pagePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
}

/**
 * The player cover as a pager: pull it sideways and the previous / next covers slide in beside
 * it (resisting where there is nothing to skip to); let go past the threshold and the neighbour
 * settles in the centre while the track changes, otherwise everything springs back. Double-tap
 * likes the track (a heart bursts over the cover).
 *
 * [content] gets `swipedIn`: true while the track changes because of this swipe, so the big cover
 * swaps without its own cross-fade (the neighbour already slid into place).
 */
@Composable
internal fun ArtworkGestures(
    artSize: Dp,
    previous: QueueEntry?,
    next: QueueEntry?,
    currentTrackId: Long,
    preload: List<Artwork> = emptyList(),
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onLike: () -> Unit,
    modifier: Modifier = Modifier,
    clip: Boolean = false,
    content: @Composable (swipedIn: () -> Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val motion = PlaylyTheme.motion
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val like = PlaylyTheme.colors.like
    val heart = painterResource(R.drawable.ic_favorite)
    val gapPx = with(LocalDensity.current) { PAGE_GAP.toPx() }
    val trackId by rememberUpdatedState(currentTrackId)
    val goNext by rememberUpdatedState(onNext)
    val goPrevious by rememberUpdatedState(onPrevious)
    val liked by rememberUpdatedState(onLike)
    var width by remember { mutableFloatStateOf(1f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }
    var swiped by remember { mutableStateOf(false) }
    val burst = remember { Animatable(0f) }
    // Frozen while a swipe settles: the queue may already report the new neighbours mid-slide.
    val frozen = remember { Neighbours() }
    if (!settling) {
        frozen.previous = previous
        frozen.next = next
    }
    val shownPrevious = frozen.previous
    val shownNext = frozen.next
    // The covers after the neighbours decode ahead too; the neighbours load their own.
    PreloadPlayerArtwork(preload.filter { it != shownPrevious?.artwork && it != shownNext?.artwork }, artSize)

    // Towards the start of the line = next track (like turning a page), as in the mini-player.
    fun isNext(x: Float) = if (rtl) x > 0 else x < 0
    fun allowed(x: Float) = if (isNext(x)) frozen.next != null else frozen.previous != null
    fun page() = width + gapPx

    val state = rememberDraggableState { delta ->
        if (settling) return@rememberDraggableState
        val before = drag
        drag = (before + if (allowed(before + delta)) delta else delta * CoverPagerRules.RESISTANCE).coerceIn(-page(), page())
        val threshold = width * CoverPagerRules.SKIP_FRACTION
        if (abs(before) < threshold && abs(drag) >= threshold && allowed(drag)) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }
    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .then(if (clip) Modifier.clipToBounds() else Modifier)
            .draggable(
                state = state,
                orientation = Orientation.Horizontal,
                enabled = !settling,
                onDragStopped = { velocity ->
                    val x = drag
                    if (CoverPagerRules.commits(x, velocity, width, allowed(x))) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val toNext = isNext(x)
                        val from = trackId
                        settling = true
                        scope.launch {
                            try {
                                val target = if (x < 0) -page() else page()
                                if (motion.reduced) drag = target else animate(drag, target, velocity, motion.expand()) { v, _ -> drag = v }
                                swiped = true
                                if (toNext) goNext() else goPrevious()
                                // Hold the neighbour in the centre until the player reports the new track.
                                withTimeoutOrNull(SWAP_WAIT_MS) { snapshotFlow { trackId }.first { it != from } }
                                drag = 0f
                                withFrameNanos { }
                            } finally {
                                drag = 0f
                                swiped = false
                                settling = false
                            }
                        }
                    } else {
                        scope.launch { animate(drag, 0f, velocity, motion.gesture()) { v, _ -> drag = v } }
                    }
                },
            )
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    liked()
                    scope.launch {
                        burst.snapTo(0f)
                        burst.animateTo(1f, tween(BURST_MS, easing = PlaylyMotion.CubicOut))
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        // The neighbours sit one page away on either side and stay composed, so their covers are
        // decoded before the first drag; at rest they are not drawn.
        val left = if (rtl) shownNext else shownPrevious
        val right = if (rtl) shownPrevious else shownNext
        listOf(left to -1f, right to 1f).forEach { (entry, side) ->
            if (entry != null) {
                key(entry.uid, entry.trackId, side) {
                    NeighborArtwork(
                        entry.artwork,
                        artSize,
                        Modifier.graphicsLayer {
                            val p = page()
                            translationX = drag + side * p
                            // Only the one the drag pulls in is shown.
                            val t = if (drag * side < 0) CoverPagerRules.progress(drag, p) else 0f
                            alpha = if (t <= 0f) 0f else 0.55f + 0.45f * t
                            val s = if (motion.reduced) 1f else CoverPagerRules.NEIGHBOR_SCALE + (1 - CoverPagerRules.NEIGHBOR_SCALE) * t
                            scaleX = s
                            scaleY = s
                        },
                    )
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationX = drag
                    val t = CoverPagerRules.progress(drag, page())
                    val s = if (motion.reduced) 1f else 1f - (1 - CoverPagerRules.NEIGHBOR_SCALE) * t
                    scaleX = s
                    scaleY = s
                    alpha = 1f - 0.45f * t
                }
                .drawWithContent {
                    drawContent()
                    val t = burst.value
                    if (t <= 0f || t >= 1f) return@drawWithContent
                    // Pops up past full size, settles, then fades.
                    val grow = if (t < 0.3f) t / 0.3f * 1.15f else 1.15f - (t - 0.3f) / 0.7f * 0.15f
                    val alpha = if (t < 0.6f) 1f else 1f - (t - 0.6f) / 0.4f
                    val s = size.minDimension * 0.32f
                    translate((size.width - s) / 2, (size.height - s) / 2) {
                        scale(grow, pivot = androidx.compose.ui.geometry.Offset(s / 2, s / 2)) {
                            with(heart) { draw(Size(s, s), alpha = alpha * 0.95f, colorFilter = ColorFilter.tint(like)) }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { content { swiped } }
    }
}

private class Neighbours {
    var previous: QueueEntry? = null
    var next: QueueEntry? = null
}

private val PAGE_GAP = 24.dp
private const val SWAP_WAIT_MS = 800L
private const val BURST_MS = 700
