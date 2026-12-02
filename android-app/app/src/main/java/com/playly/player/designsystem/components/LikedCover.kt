package com.playly.player.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme

/**
 * The one cover of "Liked songs": a white heart on a gradient of the like colour. The same
 * picture wherever the collection shows (header, Home tile, Playlists tab), at any size.
 */
@Composable
fun LikedCover(modifier: Modifier = Modifier, shape: Shape = PlaylyTheme.shapes.xs) {
    val colors = PlaylyTheme.colors
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.like, colors.like.copy(alpha = 0.45f), colors.element)))
            .border(1.dp, colors.borderFaint, shape),
        contentAlignment = Alignment.Center,
    ) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        Box(Modifier.size(side * ICON_FRACTION), contentAlignment = Alignment.Center) {
            PlaylyIcon(R.drawable.ic_favorite, contentDescription = null, tint = Color.White, size = side * ICON_FRACTION)
        }
    }
}

private const val ICON_FRACTION = 0.42f
