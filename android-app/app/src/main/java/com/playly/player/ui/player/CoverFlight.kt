package com.playly.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import coil3.SingletonImageLoader
import coil3.compose.asPainter
import com.playly.player.data.artwork.Artwork
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.TrackArtwork
import kotlin.math.roundToInt

/**
 * Stage 8 batch C: the cover "flies" between the mini-player and the full player. Both covers
 * report where they are; while the player opens or closes, a copy of the cover is drawn above
 * everything, moving from one to the other (the player's cover is followed while it slides, so
 * the copy lands exactly on it), and the two real covers are hidden. Off with reduced motion.
 * Taps and drags never reach the copy: it only draws.
 */
@Stable
class CoverFlight {
    internal var mini by mutableStateOf<Rect?>(null)
    internal var player by mutableStateOf<Rect?>(null)
    /** The player's decode size, so the copy finds the same bitmap in the memory cache. */
    internal var playerPx by mutableIntStateOf(0)
    /** 0 = on the mini-player, 1 = on the player. */
    internal val progress = Animatable(0f)
    var active by mutableStateOf(false)
        internal set

    internal fun reportMini(bounds: Rect?) {
        mini = bounds
    }

    internal fun reportPlayer(bounds: Rect, px: Int) {
        player = bounds
        playerPx = px
    }
}

/** The mini-player's cover: reports its place and hides while the copy flies. */
internal fun Modifier.miniFlightSource(flight: CoverFlight): Modifier = this
    .onGloballyPositioned { flight.reportMini(it.boundsInRoot()) }
    .graphicsLayer { alpha = if (flight.active) 0f else 1f }

/** The player's cover. */
internal fun Modifier.playerFlightTarget(flight: CoverFlight, px: Int): Modifier = this
    .onGloballyPositioned { flight.reportPlayer(it.boundsInRoot(), px) }
    .graphicsLayer { alpha = if (flight.active) 0f else 1f }

/** Where the copy is at [t] between [from] and [to]; pure, for tests. */
internal object FlightMath {
    fun lerp(from: Rect, to: Rect, t: Float): Rect = Rect(
        from.left + (to.left - from.left) * t,
        from.top + (to.top - from.top) * t,
        from.right + (to.right - from.right) * t,
        from.bottom + (to.bottom - from.bottom) * t,
    )

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}

/**
 * Draws the flying copy. [open] is "the player is showing"; a change of it starts a flight,
 * the first composition (or a rotation) does not.
 */
@Composable
internal fun CoverFlightLayer(flight: CoverFlight, open: Boolean, artwork: Artwork?, miniVisible: Boolean) {
    val motion = PlaylyTheme.motion
    var previous by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        val changed = previous != open
        previous = open
        if (!changed || motion.reduced || !miniVisible || flight.mini == null) {
            flight.progress.snapTo(if (open) 1f else 0f)
            flight.active = false
            return@LaunchedEffect
        }
        flight.progress.snapTo(if (open) 0f else 1f)
        flight.active = true
        try {
            flight.progress.animateTo(if (open) 1f else 0f, if (open) motion.expand() else motion.exit())
        } finally {
            flight.active = false
        }
    }
    if (!flight.active) return
    val from = flight.mini ?: return
    val to = flight.player ?: from
    val t = flight.progress.value
    val now = FlightMath.lerp(from, to, t)
    val density = LocalDensity.current
    // Drawn at the player's size and scaled down, so the bitmap is decoded once.
    val full = if (to.width > 0f) to else now
    val scale = if (full.width > 0f) now.width / full.width else 1f
    val miniRadius = with(density) { PlaylyTheme.shapes.small.topStart.toPx(from.size, this) }
    val playerRadius = with(density) { PlaylyTheme.shapes.large.topStart.toPx(to.size, this) }
    val radiusPx = FlightMath.lerp(miniRadius, playerRadius, t) / scale.coerceAtLeast(0.01f)
    val sizeDp: Dp = with(density) { full.width.toDp() }
    val shape = RoundedCornerShape(with(density) { radiusPx.toDp() })
    val context = LocalContext.current
    val image = remember(artwork, flight.playerPx) {
        artwork?.let { art -> flight.playerPx.takeIf { it > 0 }?.let { cachedPlayerImage(SingletonImageLoader.get(context), art, it) } }
    }
    Box(
        Modifier
            .offset { IntOffset(now.left.roundToInt(), now.top.roundToInt()) }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
            .size(sizeDp)
            .clip(shape)
            .background(PlaylyTheme.colors.surfaceRaised),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                painter = remember(image) { image.asPainter(context) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            TrackArtwork(artwork = artwork, size = sizeDp, shape = shape, iconSize = (sizeDp * 0.25f).coerceAtMost(64.dp))
        }
    }
}
