package com.playly.player.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme

/** Whether audio is advancing right now; read by the "now playing" bars of the current row. */
val LocalPlaybackActive = compositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * Three bouncing bars over the current row's cover (desktop "now playing"). They move only while
 * audio plays and rest low on pause; with reduced motion they stand still. Drawn only, no layout.
 */
@Composable
fun NowPlayingBars(size: Dp, modifier: Modifier = Modifier) {
    val playing = LocalPlaybackActive.current.value && !PlaylyTheme.motion.reduced
    val accent = PlaylyTheme.colors.accent
    val heights = if (playing) {
        val transition = rememberInfiniteTransition(label = "nowPlayingBars")
        BAR_PERIODS.map { period ->
            transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(period, easing = PlaylyMotion.SineInOut), RepeatMode.Reverse),
                label = "bar",
            )
        }
    } else {
        null
    }
    Box(
        modifier
            .size(size)
            .clip(PlaylyTheme.shapes.xs)
            .drawBehind {
                drawRect(SCRIM)
                val bar = this.size.width * 0.12f
                val gap = bar * 0.8f
                val total = bar * 3 + gap * 2
                val left = (this.size.width - total) / 2
                val maxHeight = this.size.height * 0.5f
                val bottom = (this.size.height + maxHeight) / 2
                for (i in 0 until 3) {
                    val f = heights?.get(i)?.value ?: RESTING[i]
                    val h = maxHeight * f
                    drawRoundRect(
                        accent,
                        topLeft = Offset(left + i * (bar + gap), bottom - h),
                        size = Size(bar, h),
                        cornerRadius = CornerRadius(bar / 2),
                    )
                }
            },
    )
}

private val SCRIM = Color.Black.copy(alpha = 0.45f)
private val BAR_PERIODS = listOf(420, 560, 360)
private val RESTING = listOf(0.35f, 0.6f, 0.45f)
