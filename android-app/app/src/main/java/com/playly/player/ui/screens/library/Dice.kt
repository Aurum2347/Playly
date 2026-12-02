package com.playly.player.ui.screens.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 2.3 S3: the dice in the Home header. A tap plays a random track ([onRoll]) and throws the dice:
 * two turns with a hop while the faces flicker, it lands on a random face, holds it, then shrinks
 * back to its resting five. One [Animatable] drives it all (0 rest, 0..1 throw, 1..2 return); a
 * new tap cancels the running throw and starts over from rest, so rapid taps never stick.
 * Reduced motion: no turn or hop, the landed face just shows for a moment. No tracks: no throw
 * (the screen shows a friendly toast instead).
 */
@Composable
internal fun DiceButton(hasTracks: Boolean, onRoll: () -> Unit, modifier: Modifier = Modifier) {
    val reduced = PlaylyTheme.motion.reduced
    val roll = remember { Animatable(0f) }
    var target by remember { mutableIntStateOf(DiceFaces.REST) }
    var spin by remember { mutableStateOf(IntArray(0)) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !reduced) PRESS_SCALE else 1f, PlaylyTheme.motion.press(), label = "dicePress")
    val label = stringResource(R.string.dice_random_track)
    val color = if (hasTracks) PlaylyTheme.colors.textPrimary else PlaylyTheme.colors.textFaint
    Box(
        modifier = modifier
            .size(PlaylyTheme.spacing.minTouch)
            .graphicsLayer { scaleX = press; scaleY = press }
            .clip(PlaylyTheme.shapes.pill)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClickLabel = label) {
                onRoll()
                if (!hasTracks) return@clickable
                job?.cancel()
                job = scope.launch {
                    target = Random.nextInt(1, 7)
                    spin = IntArray(SPIN_STEPS) { Random.nextInt(1, 7) }
                    roll.snapTo(0f)
                    if (reduced) {
                        roll.snapTo(1f)
                        delay(REDUCED_HOLD_MS)
                    } else {
                        roll.animateTo(1f, tween(ROLL_MS, easing = PlaylyMotion.Smooth))
                        delay(HOLD_MS)
                        roll.animateTo(2f, tween(RETURN_MS, easing = PlaylyMotion.Standard))
                    }
                    // Snap-to-rest guard: whatever happened above, the dice ends exactly at rest.
                    roll.snapTo(0f)
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .size(DICE_SIZE)
                .graphicsLayer {
                    val t = roll.value
                    if (reduced) return@graphicsLayer
                    if (t <= 1f) {
                        rotationZ = t * ROLL_DEGREES
                        val hop = 1f + HOP * 4f * t * (1f - t)
                        scaleX = hop
                        scaleY = hop
                    } else {
                        val dip = 1f - DIP * sin(PI.toFloat() * (t - 1f))
                        scaleX = dip
                        scaleY = dip
                    }
                },
        ) { drawDice(DiceFaces.faceAt(roll.value, spin, target), color) }
    }
}

/** Which face the dice shows at a point of its throw (see [DiceButton]); unit-tested. */
internal object DiceFaces {
    const val REST = 5

    /** The flickering part of the throw; the landed face shows from here to the return's middle. */
    private const val SPIN_END = 0.8f

    fun faceAt(t: Float, spin: IntArray, target: Int): Int = when {
        t <= 0f || t >= 1.5f -> REST
        t < SPIN_END && spin.isNotEmpty() -> spin[((t / SPIN_END) * spin.size).toInt().coerceIn(0, spin.lastIndex)]
        else -> target
    }

    /** Pip centres of [face] (1..6) on a 24 x 24 grid, Lucide "dice" style. */
    fun pips(face: Int): List<Pair<Float, Float>> = when (face) {
        1 -> listOf(C to C)
        2 -> listOf(L to L, H to H)
        3 -> listOf(L to L, C to C, H to H)
        4 -> listOf(L to L, H to L, L to H, H to H)
        6 -> listOf(L to L, H to L, L to C, H to C, L to H, H to H)
        else -> listOf(L to L, H to L, C to C, L to H, H to H)
    }

    private const val L = 8f
    private const val C = 12f
    private const val H = 16f
}

private fun DrawScope.drawDice(face: Int, color: Color) {
    val u = size.minDimension / 24f
    drawRoundRect(
        color = color,
        topLeft = Offset(4f * u, 4f * u),
        size = Size(16f * u, 16f * u),
        cornerRadius = CornerRadius(3f * u),
        style = Stroke(width = 2f * u),
    )
    DiceFaces.pips(face).forEach { (x, y) -> drawCircle(color, radius = PIP_RADIUS * u, center = Offset(x * u, y * u)) }
}

private val DICE_SIZE = 24.dp
private const val PRESS_SCALE = 0.88f
private const val ROLL_MS = 700
private const val HOLD_MS = 450L
private const val RETURN_MS = 300
private const val REDUCED_HOLD_MS = 700L
private const val ROLL_DEGREES = 720f
private const val HOP = 0.25f
private const val DIP = 0.3f
private const val SPIN_STEPS = 7
private const val PIP_RADIUS = 1.4f
