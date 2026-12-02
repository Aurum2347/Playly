package com.playly.player.ui.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.withFrameNanos
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleField
import com.playly.player.data.settings.ParticleKind
import com.playly.player.data.settings.ParticleRules
import com.playly.player.designsystem.PlaylyTheme

/**
 * The particles of [style] over the background and under the UI. One frame loop, fixed arrays,
 * runs only while the app is on screen; nothing at all with reduced motion or battery saver.
 * Blur and own pictures draw pre-made sprites ([rememberParticleArt]), so a frame never blurs
 * or allocates.
 */
@Composable
fun ParticlesLayer(style: BackdropStyle, modifier: Modifier = Modifier) {
    val kind = style.particles
    if (kind == ParticleKind.None || !decorativeMotionAllowed()) return
    if (kind == ParticleKind.Custom && style.particleImages.isEmpty()) return
    val field = remember { ParticleField() }
    val count = ParticleRules.count(style.particleDensity, kind)
    remember(kind, count) { field.reset(kind, count); 0 }
    val frame = remember { mutableLongStateOf(0L) }
    val speed = ParticleRules.speedFactor(style.particleSpeed)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(field, speed, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    field.step(dt, speed)
                    frame.longValue = now
                }
            }
        }
    }
    val colors = PlaylyTheme.colors
    val accent = kind == ParticleKind.Dots || kind == ParticleKind.Bubbles || kind == ParticleKind.Custom
    val bright = ParticleRules.brightness(style.particleDim)
    val tint = (if (accent) colors.accent else colors.textPrimary).let { Color(it.red * bright, it.green * bright, it.blue * bright, it.alpha) }
    val px = LocalDensity.current.density
    val base = ParticleRules.baseRadiusDp(kind) * px * ParticleRules.sizeFactor(style.particleSize)
    val sigma = ParticleRules.blurDp(style.particleBlur) * px
    val bubbles = kind == ParticleKind.Bubbles
    val ringPx = if (bubbles) RING_DP * px else 0f
    val ring = remember(px) { Stroke(width = RING_DP * px) }
    val art by rememberParticleArt(kind, base, sigma, ringPx, style.particleImages)
    val filter = remember(tint, bright, kind, style.particleTint) {
        when {
            kind != ParticleKind.Custom -> ColorFilter.tint(tint, BlendMode.SrcIn)
            style.particleTint -> ColorFilter.tint(tint, BlendMode.Modulate)
            bright < 1f -> ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(bright, bright, bright, 1f) })
            else -> null
        }
    }
    // Soft or own particles wait for their sprites; plain ones draw at once.
    if (art == null && (kind == ParticleKind.Custom || sigma > 0f)) return
    Canvas(modifier.fillMaxSize().clearAndSetSemantics { }) {
        frame.longValue // redraw each frame, without recomposition
        val w = size.width
        val h = size.height
        val a0 = art?.takeIf { (it.sprite == null) == (kind == ParticleKind.Custom) }
        for (i in 0 until field.count) {
            val r = base * field.radius[i]
            val cx = field.drawX(i) * w
            val cy = field.y[i] * h
            val a = field.alpha(i)
            when {
                a0 == null -> if (bubbles) drawCircle(tint, r, Offset(cx, cy), alpha = a, style = ring) else drawCircle(tint, r, Offset(cx, cy), alpha = a)
                a0.sprite != null -> {
                    val half = r * a0.spriteExtent
                    val s = (2f * half).toInt().coerceAtLeast(1)
                    drawImage(
                        a0.sprite, IntOffset.Zero, IntSize(a0.sprite.width, a0.sprite.height),
                        IntOffset((cx - half).toInt(), (cy - half).toInt()), IntSize(s, s), alpha = a, colorFilter = filter,
                    )
                }
                else -> {
                    val k = ParticleRules.imageIndex(i, a0.images.size)
                    val img = a0.images[k]
                    val scale = a0.imageScale[k] * r
                    val dw = (img.width * scale).toInt().coerceAtLeast(1)
                    val dh = (img.height * scale).toInt().coerceAtLeast(1)
                    rotate(field.angle(i), Offset(cx, cy)) {
                        drawImage(
                            img, IntOffset.Zero, IntSize(img.width, img.height),
                            IntOffset((cx - dw / 2f).toInt(), (cy - dh / 2f).toInt()), IntSize(dw, dh), alpha = a, colorFilter = filter,
                        )
                    }
                }
            }
        }
    }
}

private const val RING_DP = 1.2f
