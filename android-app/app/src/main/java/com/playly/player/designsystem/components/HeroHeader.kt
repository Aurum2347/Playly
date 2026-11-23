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
import androidx.compose.ui.platform.LocalContext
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
 * The top of an album, artist, folder or playlist page, in the spirit of big streaming apps:
 * a large centred cover with a soft shadow on a wash of the cover's colour, the name, a meta
 * line, and an action row ending in a big round "Play". [art] draws the cover at the size given.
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
) {
    val colors = PlaylyTheme.colors
    val tint = rememberArtworkTint(tintFrom)
    val wash by animateColorAsState(tint ?: fallbackTint ?: colors.element, PlaylyTheme.motion.fade(), label = "heroWash")
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(Brush.verticalGradient(0f to wash.copy(alpha = WASH_ALPHA), 1f to Color.Transparent))
            },
    ) {
        val cover = (maxWidth * COVER_FRACTION).coerceIn(MIN_COVER, MAX_COVER)
        Column(Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page)) {
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(cover)
                    .shadow(COVER_ELEVATION, PlaylyTheme.shapes.medium, ambientColor = colors.shadow, spotColor = colors.shadow),
            ) { art(cover) }
            Spacer(Modifier.height(PlaylyTheme.spacing.lg))
            Text(
                title,
                style = PlaylyTheme.typography.pageTitle,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(PlaylyTheme.spacing.xxs))
                Text(subtitle, style = PlaylyTheme.typography.title, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!meta.isNullOrBlank()) {
                Spacer(Modifier.height(PlaylyTheme.spacing.xxs))
                Text(meta, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(PlaylyTheme.spacing.sm))
                Text(description, style = PlaylyTheme.typography.body, color = colors.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(PlaylyTheme.spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs)) {
                actions()
                Spacer(Modifier.weight(1f))
                if (onPlay != null) {
                    PlaylyPlayButton(showPlay = true, onClick = onPlay, size = PLAY_SIZE, contentDescription = playLabel)
                } else {
                    Spacer(Modifier.width(PLAY_SIZE).height(PLAY_SIZE))
                }
            }
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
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

private const val WASH_ALPHA = 0.55f
private const val COVER_FRACTION = 0.58f
private val MIN_COVER = 160.dp
private val MAX_COVER = 260.dp
private val COVER_ELEVATION = 18.dp
private val PLAY_SIZE = 56.dp
private const val TINT_DECODE = 96
private const val TINT_SAMPLE = 16
