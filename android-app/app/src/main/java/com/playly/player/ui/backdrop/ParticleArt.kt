package com.playly.player.ui.backdrop

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import com.playly.player.data.settings.ParticleImageStore
import com.playly.player.data.settings.ParticleKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * What soft or own particles are drawn from, built once per setting change (never per frame).
 * [sprite]: a blurred white dot / ring whose half size is [spriteExtent] times a particle's radius.
 * [images]: own pictures (blurred and padded when blur is on); one source pixel is drawn
 * [imageScale] times a particle's radius in px.
 */
class ParticleArt(
    val sprite: ImageBitmap?,
    val spriteExtent: Float,
    val images: List<ImageBitmap>,
    val imageScale: FloatArray,
)

/**
 * The [ParticleArt] for [kind] with particles of about [radiusPx] blurred by [sigmaPx]; null while
 * it is being made and when plain circles do (no blur). Rounded keys keep slider drags cheap.
 */
@Composable
fun rememberParticleArt(kind: ParticleKind, radiusPx: Float, sigmaPx: Float, ringPx: Float, images: List<String>): State<ParticleArt?> {
    val context = LocalContext.current.applicationContext
    val r = (radiusPx * 2f).roundToInt() / 2f
    val sigma = (sigmaPx * 2f).roundToInt() / 2f
    return produceState<ParticleArt?>(null, kind, r, sigma, ringPx, images) {
        value = withContext(Dispatchers.Default) { buildArt(context, kind, r, sigma, ringPx, images) }
    }
}

private fun buildArt(context: Context, kind: ParticleKind, r: Float, sigma: Float, ring: Float, names: List<String>): ParticleArt? {
    if (kind == ParticleKind.None || r <= 0f) return null
    if (kind != ParticleKind.Custom) {
        if (sigma <= 0f) return null
        val px = ParticleSprites.soft(r, sigma, ring)
        val size = 2 * ParticleSprites.HALF
        val bitmap = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
        return ParticleArt(bitmap, ParticleSprites.extent(r + ring / 2f, sigma) / r, emptyList(), FloatArray(0))
    }
    val images = ArrayList<ImageBitmap>(names.size)
    val scales = ArrayList<Float>(names.size)
    for (name in names) {
        val source = ParticleImageStore.load(context, name) ?: continue
        val made = soften(source, r, sigma) ?: continue
        images += made.first
        scales += made.second
    }
    if (images.isEmpty()) return null
    return ParticleArt(null, 1f, images, scales.toFloatArray())
}

/** [source] drawn with a long edge of 2 * [r] px and blurred by [sigma] px: the picture and its scale. */
private fun soften(source: Bitmap, r: Float, sigma: Float): Pair<ImageBitmap, Float>? = runCatching {
    val edge = maxOf(source.width, source.height).toFloat()
    if (sigma <= 0f) return@runCatching source.asImageBitmap() to 2f / edge
    // Blur in source pixels; a strong one is made on a smaller copy (same look, far less work).
    val sigmaSrc = sigma * edge / (2f * r)
    val f = minOf(1f, MAX_WORK_SIGMA / sigmaSrc)
    val w = (source.width * f).roundToInt().coerceAtLeast(1)
    val h = (source.height * f).roundToInt().coerceAtLeast(1)
    val work = if (f < 1f) source.scale(w, h) else source
    val s = sigmaSrc * f
    val pad = ParticleSprites.padFor(s)
    val px = IntArray(w * h).also { work.getPixels(it, 0, w, 0, 0, w, h) }
    val out = ParticleSprites.blur(ParticleSprites.pad(px, w, h, pad), w + 2 * pad, h + 2 * pad, ParticleSprites.boxRadius(s))
    Bitmap.createBitmap(out, w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888).asImageBitmap() to 2f / maxOf(w, h)
}.getOrNull()

private const val MAX_WORK_SIGMA = 6f
