package com.playly.player.ui.player

import com.playly.player.designsystem.pressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentPaint
import androidx.compose.ui.graphics.drawscope.clipRect
import com.playly.player.designsystem.components.TrackArtwork
import com.playly.player.playback.PlaybackErrorKind
import com.playly.player.playback.PlaybackPosition
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Pure rules of the mini-player, kept apart for unit tests (spec §9). */
object MiniPlayerRules {
    /** Card height without the progress line (spec §9: about 64dp with the margins). */
    val HEIGHT = 60.dp

    /** Title (20sp line) plus artist (18sp line) still fit the card up to this font scale. */
    const val MAX_FONT_SCALE = 1.4f

    /** The progress line on the bottom edge of the card. */
    val PROGRESS = 2.dp

    /** Space around the floating card. */
    val MARGIN = 8.dp

    /** Everything the bar takes above the bottom navigation (snackbars sit above it). */
    val TOTAL_HEIGHT = HEIGHT + PROGRESS + MARGIN * 1.5f

    /** Swipe up this far, or fling up this fast, to open the full-screen player. */
    val OPEN_DISTANCE = 48.dp
    const val OPEN_VELOCITY_DP = 600f

    /** Swipe sideways this far, or fling this fast, to change the track. */
    val SKIP_DISTANCE = 72.dp
    const val SKIP_VELOCITY_DP = 900f

    /** Share of the track already played, 0..1; 0 while the duration is unknown. */
    fun progress(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** Drag deltas are negative upwards: a long enough or fast enough swipe up opens the player. */
    fun opensOnRelease(dragPx: Float, velocityPx: Float, distancePx: Float, velocityThresholdPx: Float): Boolean =
        dragPx <= -distancePx || (velocityPx <= -velocityThresholdPx && dragPx < 0f)

    /**
     * Sideways swipe on release: +1 = next track (swiped towards the start, like turning a page),
     * -1 = previous, 0 = stay. A fling only counts in the direction the finger actually moved.
     */
    fun skipOnRelease(dragPx: Float, velocityPx: Float, distancePx: Float, velocityThresholdPx: Float): Int = when {
        dragPx <= -distancePx || (velocityPx <= -velocityThresholdPx && dragPx < 0f) -> 1
        dragPx >= distancePx || (velocityPx >= velocityThresholdPx && dragPx > 0f) -> -1
        else -> 0
    }

    fun issueText(kind: PlaybackErrorKind): Int = when (kind) {
        PlaybackErrorKind.Missing -> R.string.mini_issue_missing
        PlaybackErrorKind.NoAccess -> R.string.mini_issue_no_access
        PlaybackErrorKind.Unsupported -> R.string.mini_issue_unsupported
        PlaybackErrorKind.Damaged -> R.string.mini_issue_damaged
        PlaybackErrorKind.Other -> R.string.mini_issue_other
    }
}

/**
 * The floating card above the bottom navigation while a track is current (spec §9): cover,
 * title and artist, previous / play-pause / next and a thin progress line. A tap outside the
 * buttons or a swipe up opens the full-screen player; a swipe sideways changes the track, the
 * text following the finger. Collects the playback state itself, so a track change recomposes
 * only the bar.
 */
@Composable
fun MiniPlayer(viewModel: PlayerViewModel, launcher: PlayerLauncher, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Keep the last track while the bar animates away.
    val last = remember { ShownTrack() }
    state.nowPlaying?.let { last.value = it }
    val track = last.value ?: return
    val colors = PlaylyTheme.colors
    val shapes = PlaylyTheme.shapes
    val motion = PlaylyTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val distancePx = with(density) { MiniPlayerRules.OPEN_DISTANCE.toPx() }
    val velocityPx = with(density) { MiniPlayerRules.OPEN_VELOCITY_DP.dp.toPx() }
    val skipPx = with(density) { MiniPlayerRules.SKIP_DISTANCE.toPx() }
    val skipVelocityPx = with(density) { MiniPlayerRules.SKIP_VELOCITY_DP.dp.toPx() }
    val drag = remember { DragTotal() }
    // The card rises a little with the finger on a swipe up (and resists), then settles back.
    var lift by remember { mutableFloatStateOf(0f) }
    val liftMax = with(density) { LIFT_MAX.toPx() }
    val dragState = rememberDraggableState {
        drag.value += it
        if (!motion.reduced) lift = (drag.value * LIFT_FOLLOW).coerceIn(-liftMax, liftMax * 0.25f)
    }
    val interaction = remember { MutableInteractionSource() }
    var swipe by remember { mutableFloatStateOf(0f) }
    // Tracks slide in from the side the user swiped to (or from the end by default).
    var direction by remember { mutableFloatStateOf(1f) }
    val swipeState = rememberDraggableState { delta ->
        // Resist a little where there is nothing to skip to.
        val blocked = (delta < 0 && !state.hasNext) || (delta > 0 && !state.hasPrevious)
        swipe += if (blocked) delta * 0.25f else delta
    }
    val issueText = state.issue?.let { stringResource(MiniPlayerRules.issueText(it)) }
    val description = if (track.artist.isNullOrBlank()) {
        stringResource(R.string.now_playing_open_no_artist, track.title)
    } else {
        stringResource(R.string.now_playing_open, track.title, track.artist)
    }
    // The card keeps its height at any font size: text grows only as far as two lines still fit.
    val clamped = remember(density) {
        Density(density.density, density.fontScale.coerceAtMost(MiniPlayerRules.MAX_FONT_SCALE))
    }
    CompositionLocalProvider(LocalDensity provides clamped) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = MiniPlayerRules.MARGIN, end = MiniPlayerRules.MARGIN, top = MiniPlayerRules.MARGIN / 2, bottom = MiniPlayerRules.MARGIN)
            .onGloballyPositioned { launcher.reportButton(it.boundsInRoot().center) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .pressScale(interaction)
                .graphicsLayer { translationY = lift }
                .shadow(CARD_ELEVATION, shapes.card, clip = true, ambientColor = colors.shadow, spotColor = colors.shadow)
                .background(colors.surfaceOverlay)
                .border(1.dp, colors.border, shapes.card),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // A fixed height: the column above measures this bar before the pages, so an
                    // unbounded height here (fillMaxHeight below) would take the whole screen.
                    .height(MiniPlayerRules.HEIGHT)
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStarted = { drag.value = 0f },
                        onDragStopped = { velocity ->
                            if (MiniPlayerRules.opensOnRelease(drag.value, velocity, distancePx, velocityPx)) launcher.open()
                            drag.value = 0f
                            scope.launch { animate(lift, 0f, animationSpec = motion.gesture()) { value, _ -> lift = value } }
                        },
                    )
                    .draggable(
                        state = swipeState,
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            when (MiniPlayerRules.skipOnRelease(swipe, velocity, skipPx, skipVelocityPx)) {
                                1 -> if (state.hasNext) { direction = 1f; viewModel.next() }
                                -1 -> if (state.hasPrevious) { direction = -1f; viewModel.previous() }
                            }
                            scope.launch {
                                if (motion.reduced) swipe = 0f else animate(swipe, 0f, animationSpec = motion.gesture()) { value, _ -> swipe = value }
                            }
                        },
                    )
                    .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = { launcher.open() })
                    .semantics {
                        contentDescription = description
                        // The visible error line is cleared below; TalkBack hears it here.
                        if (issueText != null) stateDescription = issueText
                    }
                    .padding(start = PlaylyTheme.spacing.xs, end = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it.trackId },
                    transitionSpec = {
                        if (motion.reduced) {
                            fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                        } else {
                            val dir = direction
                            (slideInHorizontally(motion.enter()) { (it / 6 * dir).toInt() } + fadeIn(motion.fade(250))) togetherWith
                                (slideOutHorizontally(motion.exit()) { (-it / 6 * dir).toInt() } + fadeOut(motion.fade()))
                        }
                    },
                    label = "miniTrack",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // A soft bump when the track changes, however it changed.
                        .popOnChange(track.trackId, from = TRACK_POP_FROM)
                        .graphicsLayer {
                            translationX = swipe
                            alpha = 1f - (abs(swipe) / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.6f)
                        }
                        .clearAndSetSemantics { },
                ) { shown ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(
                            artwork = shown.artwork, size = ART, shape = shapes.small, iconSize = 22.dp,
                            modifier = Modifier.miniFlightSource(launcher.flight),
                        )
                        Spacer(Modifier.width(PlaylyTheme.spacing.sm))
                        Column(Modifier.weight(1f)) {
                            Text(
                                shown.title,
                                style = PlaylyTheme.typography.title.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val second = issueText ?: shown.artist
                            if (!second.isNullOrBlank()) {
                                Text(
                                    second,
                                    style = PlaylyTheme.typography.subtitle,
                                    color = if (issueText != null) colors.danger else colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                // RTL: transport stays prev / play / next from left to right (Spotify, YouTube Music).
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NudgeIconButton(
                        R.drawable.ic_skip_previous,
                        stringResource(R.string.player_previous),
                        { direction = -1f; viewModel.previous() },
                        direction = -1f,
                        enabled = state.hasPrevious,
                        iconSize = 20.dp,
                        tint = colors.textSecondary,
                    )
                    MiniPlayPause(showPlay = state.showPlayButton, onClick = viewModel::togglePlayPause)
                    NudgeIconButton(
                        R.drawable.ic_skip_next,
                        stringResource(R.string.player_next),
                        { direction = 1f; viewModel.next() },
                        direction = 1f,
                        enabled = state.hasNext,
                        iconSize = 20.dp,
                        tint = colors.textSecondary,
                    )
                }
                }
            }
            MiniProgress(state.position)
        }
    }
    }
}

/** Play / pause as a small accent circle (desktop player bar), 48dp touch target. */
@Composable
private fun MiniPlayPause(showPlay: Boolean, onClick: () -> Unit) {
    Box(Modifier.width(PlaylyTheme.spacing.minTouch), contentAlignment = Alignment.Center) {
        // After a failed track "play" retries it, as in the full player.
        com.playly.player.designsystem.components.PlaylyPlayButton(showPlay = showPlay, onClick = onClick, size = 40.dp, iconSize = 18.dp)
    }
}

/** The thin line on the bottom edge; the clock is read only while drawing, so ticks only redraw it. */
@Composable
private fun MiniProgress(position: PlaybackPosition) {
    val live = rememberLiveClock(position)
    val colors = PlaylyTheme.colors
    // 2.1: the accent gradient (like the seek bar) spans the whole line; the played part reveals it.
    val paint = colors.accentPaint
    Box(
        Modifier
            .fillMaxWidth()
            .height(MiniPlayerRules.PROGRESS)
            .drawBehind {
                val fraction = MiniPlayerRules.progress(live.value, position.durationMs)
                drawRect(colors.borderSoft)
                clipRect(right = size.width * fraction) { drawRect(paint) }
            },
    )
}

private val ART = 44.dp
private val CARD_ELEVATION = 12.dp
private val LIFT_MAX = 14.dp
private const val LIFT_FOLLOW = 0.35f
private const val TRACK_POP_FROM = 0.96f

private class ShownTrack {
    var value: com.playly.player.playback.NowPlaying? = null
}

private class DragTotal {
    var value = 0f
}
