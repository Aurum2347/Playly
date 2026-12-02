package com.playly.player.ui.player

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.artwork.TrackCovers
import com.playly.player.data.db.TrackEntity
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.appear
import com.playly.player.designsystem.components.TrackArtwork
import com.playly.player.designsystem.popIn

/**
 * Top of the track details card (2.1 stage 5): the cover over a blurred copy of itself, then the
 * title, the artist and the album line. Android 12+ blurs with RenderEffect; older versions
 * stretch a tiny decoded cover, which reads as a soft blur. A track without a cover gets an
 * accent wash instead.
 */
@Composable
internal fun DetailsHero(track: TrackEntity, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val shapes = PlaylyTheme.shapes
    val motion = PlaylyTheme.motion
    val artwork = remember(track) { Artwork(track.uri, track.mediaStoreId, track.albumId, track.dateModified, track.sizeBytes) }
    val albumLine = listOfNotNull(
        track.album?.takeIf { it.isNotBlank() },
        track.year?.takeIf { it > 0 }?.toString(),
        track.genre?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Box(modifier.clip(shapes.xl).border(1.dp, colors.borderSoft, shapes.xl)) {
        HeroBackdrop(artwork, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TrackArtwork(
                artwork,
                size = HERO_COVER,
                shape = shapes.large,
                iconSize = 44.dp,
                modifier = Modifier.popIn(motion, from = HERO_POP_FROM),
            )
            Spacer(Modifier.height(spacing.md))
            Column(Modifier.appear(motion, delayMs = HERO_TEXT_DELAY_MS), horizontalAlignment = Alignment.CenterHorizontally) {
                SelectionContainer {
                    Text(
                        track.title,
                        style = PlaylyTheme.typography.display,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                track.artist?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(spacing.xxs))
                    Text(it, style = PlaylyTheme.typography.title, color = colors.accent, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (albumLine.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.xxs))
                    Text(albumLine, style = PlaylyTheme.typography.caption, color = colors.textMuted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HeroBackdrop(artwork: Artwork, modifier: Modifier) {
    val context = LocalContext.current
    val colors = PlaylyTheme.colors
    val reduced = PlaylyTheme.motion.reduced
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val custom = TrackCovers.pathFor(artwork.uri)
    val wash = Brush.linearGradient(listOf(lerp(colors.surfaceRaised, colors.accent, ACCENT_WASH), colors.surfaceRaised))
    Box(modifier.background(wash)) {
        val request = remember(artwork, custom, reduced, blurSupported) {
            ImageRequest.Builder(context)
                .data(artwork)
                .size(if (blurSupported) BLUR_PX else TINY_PX)
                .crossfade(if (reduced) 0 else PlaylyMotion.DURATION_LONG)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = ZOOM
                    scaleY = ZOOM
                }
                .then(if (blurSupported) Modifier.blur(HERO_BLUR, BlurredEdgeTreatment.Rectangle) else Modifier),
        )
        // Keeps the title readable over any cover: light at the top, nearly the sheet at the bottom.
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to colors.surfaceOverlay.copy(alpha = SCRIM_TOP), 1f to colors.surfaceOverlay.copy(alpha = SCRIM_BOTTOM)),
            ),
        )
    }
}

private val HERO_COVER = 136.dp
private val HERO_BLUR = 40.dp
private const val HERO_POP_FROM = 0.88f
private const val HERO_TEXT_DELAY_MS = 60
private const val BLUR_PX = 128

/** Decoded this small and stretched, a cover is already a blur (Android 9–11). */
private const val TINY_PX = 12
private const val ZOOM = 1.3f
private const val ACCENT_WASH = 0.3f
private const val SCRIM_TOP = 0.35f
private const val SCRIM_BOTTOM = 0.9f
