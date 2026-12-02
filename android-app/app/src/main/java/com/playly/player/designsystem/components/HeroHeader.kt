package com.playly.player.designsystem.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.playly.player.core.ArtworkTint
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.artwork.TrackCovers
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The top of a playlist-like page, in the spirit of big streaming apps: a large cover with a soft
 * shadow on a wash of the cover's colour, the name, a meta line, and an action row ending in a big
 * round "Play". [art] draws the cover at the size given.
 *
 * Adaptive: the cover is sized by both the width and the visible height, so a short (landscape)
 * window never fills up with it; where the window is wider than tall, cover and text sit side by side.
 */
@Composable
fun HeroHeader(
    title: String,
    tintFrom: Artwork?,
    art: @Composable (Dp) -> Unit,
    onPlay: (() -> Unit)?,
    playLabel: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    description: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /** The wash colour when there is no cover to take it from. */
    fallbackTint: Color? = null,
    /** The list this header is the first item of; its scroll lifts, shrinks and fades the cover. */
    listState: LazyListState? = null,
) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val tint = rememberArtworkTint(tintFrom)
    val wash by animateColorAsState(tint ?: fallbackTint ?: colors.element, PlaylyTheme.motion.tint(), label = "heroWash")
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(Brush.verticalGradient(0f to wash.copy(alpha = WASH_ALPHA), 1f to Color.Transparent))
            },
    ) {
        // As a list item the height is unbounded: fall back to the window's.
        val height = if (constraints.hasBoundedHeight) maxHeight else windowHeight
        val sideBySide = maxWidth > height && maxWidth >= SIDE_BY_SIDE_MIN_WIDTH
        val texts: @Composable () -> Unit = {
            HeroTexts(title, subtitle, meta, description)
            Spacer(Modifier.height(spacing.sm))
            HeroActions(actions, onPlay, playLabel)
        }
        if (sideBySide) {
            val cover = minOf(height * SIDE_COVER_HEIGHT, maxWidth * SIDE_COVER_WIDTH).coerceIn(MIN_SIDE_COVER, MAX_COVER)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = spacing.page, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xl),
            ) {
                HeroCover(cover, listState, art)
                Column(Modifier.weight(1f)) { texts() }
            }
        } else {
            val cover = minOf(maxWidth * COVER_FRACTION, height * COVER_HEIGHT_FRACTION).coerceIn(MIN_COVER, MAX_COVER)
            Column(Modifier.fillMaxWidth().padding(horizontal = spacing.page)) {
                Spacer(Modifier.height(spacing.xs))
                HeroCover(cover, listState, art, Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(spacing.lg))
                texts()
                Spacer(Modifier.height(spacing.xs))
            }
        }
    }
}

@Composable
private fun HeroCover(cover: Dp, listState: LazyListState?, art: @Composable (Dp) -> Unit, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    Box(
        modifier
            .size(cover)
            .graphicsLayer {
                if (listState == null) return@graphicsLayer
                // Read here, in the draw phase: scrolling only redraws the layer.
                val offset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else size.height
                val progress = (offset / size.height).coerceIn(0f, 1f)
                translationY = offset * PARALLAX
                val s = 1f - progress * SHRINK
                scaleX = s
                scaleY = s
                alpha = 1f - progress * 0.9f
            }
            .shadow(COVER_ELEVATION, PlaylyTheme.shapes.medium, ambientColor = colors.shadow, spotColor = colors.shadow),
    ) { art(cover) }
}

@Composable
private fun HeroTexts(title: String, subtitle: String?, meta: String?, description: String?) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    Text(
        title,
        style = PlaylyTheme.typography.pageTitle,
        color = colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { heading() },
    )
    if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(spacing.xxs))
        Text(subtitle, style = PlaylyTheme.typography.title, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (!meta.isNullOrBlank()) {
        Spacer(Modifier.height(spacing.xxs))
        Text(meta, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (!description.isNullOrBlank()) {
        Spacer(Modifier.height(spacing.sm))
        Text(description, style = PlaylyTheme.typography.body, color = colors.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HeroActions(actions: @Composable RowScope.() -> Unit, onPlay: (() -> Unit)?, playLabel: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs),
    ) {
        // The actions get all the room left of Play; each takes its own width (see HeaderActions).
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs)) {
            actions()
        }
        Spacer(Modifier.width(PlaylyTheme.spacing.xs))
        if (onPlay != null) {
            PlaylyPlayButton(showPlay = true, onClick = onPlay, size = PLAY_SIZE, contentDescription = playLabel)
        } else {
            Spacer(Modifier.width(PLAY_SIZE).height(PLAY_SIZE))
        }
    }
}

/** The cover's average colour (as the player's tint), from a tiny decode; null while loading or without art. */
@Composable
fun rememberArtworkTint(artwork: Artwork?): Color? {
    val context = LocalContext.current
    val custom = artwork?.let { TrackCovers.pathFor(it.uri) }
    val tint by produceState<Color?>(null, artwork, custom) {
        if (artwork == null) {
            value = null
            return@produceState
        }
        val request = ImageRequest.Builder(context).data(artwork).size(TINT_DECODE).allowHardware(false).build()
        val bitmap = (SingletonImageLoader.get(context).execute(request).image as? BitmapImage)?.bitmap ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val small = bitmap.scale(TINT_SAMPLE, TINT_SAMPLE)
            val pixels = IntArray(TINT_SAMPLE * TINT_SAMPLE)
            small.getPixels(pixels, 0, TINT_SAMPLE, 0, 0, TINT_SAMPLE, TINT_SAMPLE)
            if (small !== bitmap && small.config != Bitmap.Config.HARDWARE) small.recycle()
            ArtworkTint.fromPixels(pixels)?.let { Color(it) }
        }
    }
    return tint
}

private const val PARALLAX = 0.4f
private const val SHRINK = 0.2f
private const val WASH_ALPHA = 0.55f
private const val COVER_FRACTION = 0.58f
/** Share of the visible height the cover may take, so short windows keep room for the list. */
private const val COVER_HEIGHT_FRACTION = 0.4f
private const val SIDE_COVER_HEIGHT = 0.45f
private const val SIDE_COVER_WIDTH = 0.32f
private val MIN_COVER = 120.dp
private val MIN_SIDE_COVER = 96.dp
private val SIDE_BY_SIDE_MIN_WIDTH = 480.dp
private val MAX_COVER = 260.dp
private val COVER_ELEVATION = 18.dp
private val PLAY_SIZE = 56.dp
private const val TINT_DECODE = 96
private const val TINT_SAMPLE = 16
