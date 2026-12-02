package com.playly.player.ui.backdrop

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.gradientBrush
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Whether this device can blur the background (RenderEffect, Android 12+). */
val BackdropBlurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The background picture, decoded once (Coil keeps it in memory under a fixed key, so the root
 * and the editor share one bitmap). Null while loading or when the file is gone.
 */
@Composable
fun rememberWallpaperBitmap(file: File?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, file?.path) {
        value = file?.let { loadBitmap(context, it, "backdrop#${it.path}", WALLPAPER_PX) }
    }
    return bitmap
}

/** The cover of [artwork], small (it is blurred or dimmed anyway); null without a cover. */
@Composable
fun rememberCoverBitmap(artwork: Artwork?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, artwork) {
        value = artwork?.let { loadBitmap(context, it, "backdrop-cover#${it.uri}#${it.version}#${it.sizeBytes}", COVER_PX) }
    }
    return bitmap
}

private suspend fun loadBitmap(context: android.content.Context, data: Any, key: String, px: Int): ImageBitmap? = try {
    val request = ImageRequest.Builder(context).data(data).size(px).memoryCacheKey(key).allowHardware(true).build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
} catch (e: Exception) {
    null
}

/**
 * The whole background: the picture / cover / gradient / colour with brightness and saturation
 * (one colour matrix), blur on Android 12+, the dim and the vignette. A cover that changes fades
 * over the old one (instantly with reduced motion). Without a picture only the theme
 * background, dim and vignette are drawn.
 */
@Composable
fun BackdropLayers(style: BackdropStyle, picture: ImageBitmap?, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val matrix = remember(style.brightness, style.saturation) { BackdropRules.colorMatrix(style.brightness, style.saturation) }
    Box(modifier.fillMaxSize().background(colors.background)) {
        when (style.kind) {
            BackdropKind.None -> Unit
            BackdropKind.Image -> if (picture != null) Picture(picture, style, matrix, placed = true)
            BackdropKind.Cover -> Crossfade(picture, animationSpec = PlaylyTheme.motion.fade(COVER_FADE_MS), label = "backdropCover") { shown ->
                if (shown != null) Picture(shown, style, matrix, placed = false)
            }
            BackdropKind.Gradient -> {
                val stops = remember(style.gradient, matrix) {
                    style.gradientValue.colors.map { Color(BackdropRules.applyMatrix(it, matrix)) }
                }
                val angle = style.gradientValue.angle
                Canvas(Modifier.fillMaxSize()) { drawRect(gradientBrush(stops, angle, size)) }
            }
            BackdropKind.Solid -> Box(Modifier.fillMaxSize().background(Color(BackdropRules.applyMatrix(style.solidColor, matrix))))
        }
        if (style.kind != BackdropKind.None && style.dim > 0f) {
            Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = style.dim)))
        }
        val vignette = if (style.kind == BackdropKind.None) null else BackdropRules.vignette(style.vignette, style.vignetteSize, style.vignetteSoftness)
        if (vignette != null) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = hypot(size.width, size.height) / 2f * vignette.end
                if (radius <= 0f) return@Canvas
                val black = Color.Black
                drawRect(
                    Brush.radialGradient(
                        0f to black.copy(alpha = 0f),
                        (vignette.start / vignette.end) to black.copy(alpha = 0f),
                        1f to black.copy(alpha = vignette.alpha),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = radius,
                    ),
                )
            }
        }
        ParticlesLayer(style)
    }
}

@Composable
private fun Picture(bitmap: ImageBitmap, style: BackdropStyle, matrix: FloatArray?, placed: Boolean) {
    val filter = remember(matrix) { matrix?.let { ColorFilter.colorMatrix(ColorMatrix(it)) } }
    val blur = if (BackdropBlurSupported) BackdropRules.blurDp(style.blur) else 0f
    Canvas(
        Modifier
            .fillMaxSize()
            .then(if (blur > 0f) Modifier.blur(blur.dp, BlurredEdgeTreatment.Rectangle) else Modifier),
    ) {
        val p = if (placed) {
            BackdropRules.place(bitmap.width.toFloat(), bitmap.height.toFloat(), size.width, size.height, style.scale, style.offsetX, style.offsetY)
        } else {
            BackdropRules.place(bitmap.width.toFloat(), bitmap.height.toFloat(), size.width, size.height, 1f, 0f, 0f)
        }
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(p.left.roundToInt(), p.top.roundToInt()),
            dstSize = IntSize(p.width.roundToInt(), p.height.roundToInt()),
            colorFilter = filter,
            filterQuality = FilterQuality.Medium,
        )
    }
}

private const val WALLPAPER_PX = 1600
private const val COVER_PX = 720
private const val COVER_FADE_MS = 400
