package com.playly.player.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import com.playly.player.core.AppIcons
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.playly.player.data.artwork.Artwork
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withContext

/**
 * Covers for the notification, lock screen and system media controls. Reads `playly-artwork:`
 * URIs through the app's Coil loader, so the file is opened at most once per size and the
 * result is shared with the lists. Bitmaps are software ones: they cross into the system process.
 */
@OptIn(UnstableApi::class)
class ArtworkBitmapLoader(context: Context, private val scope: CoroutineScope) : BitmapLoader {
    private val context = context.applicationContext

    override fun supportsMimeType(mimeType: String): Boolean = Util.isBitmapFactorySupportedMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future(Dispatchers.Default) {
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Undecodable artwork")
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future {
        val artwork = ArtworkUri.parse(uri) ?: throw IOException("Unsupported artwork URI")
        // 2.3 S7: no cover -> the chosen app icon instead of the system placeholder.
        loadOrNull(context, artwork) ?: iconBitmap(context)
    }

    companion object {
        /** Large enough for the expanded notification and lock screen, small enough for binder. */
        private const val EDGE_PX = 512
        private const val JPEG_QUALITY = 85

        private suspend fun loadOrNull(context: Context, artwork: Artwork): Bitmap? = try {
            load(context, artwork)
        } catch (_: IOException) {
            null
        }

        private val iconLock = Any()
        private var iconCache: Pair<String, Bitmap>? = null

        /** The current app icon ([IconArtwork.current]) as a square, full-bleed bitmap; the last one is cached. */
        suspend fun iconBitmap(context: Context): Bitmap = withContext(Dispatchers.Default) {
            val key = (IconArtwork.sourceFor(coverLoaded = false) as ArtSource.Icon).key
            synchronized(iconLock) { iconCache?.takeIf { it.first == key }?.second }
                ?: renderIcon(context.applicationContext, key).also { bitmap ->
                    synchronized(iconLock) { iconCache = key to bitmap }
                }
        }

        private fun renderIcon(context: Context, key: String): Bitmap {
            val icon = AppIcons.find(key)
            val edge = IconArtwork.EDGE_PX
            val bounds = IconArtwork.layerBounds(edge)
            val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            for (layer in intArrayOf(icon.background, icon.foreground)) {
                val drawable = runCatching { ContextCompat.getDrawable(context, layer) }.getOrNull() ?: continue
                drawable.setBounds(bounds.offset, bounds.offset, bounds.offset + bounds.size, bounds.offset + bounds.size)
                drawable.draw(canvas)
            }
            return bitmap
        }

        suspend fun load(context: Context, artwork: Artwork): Bitmap {
            val request = ImageRequest.Builder(context)
                .data(artwork)
                .size(EDGE_PX)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            return (result as? SuccessResult)?.image?.toBitmap() ?: throw IOException("No artwork")
        }

        /** Compressed cover for System UI's resumption card, which cannot read private URIs. */
        suspend fun loadBytes(context: Context, artwork: Artwork): ByteArray? {
            val cover = loadOrNull(context, artwork)
            val bitmap = cover ?: runCatching { iconBitmap(context) }.getOrNull() ?: return null
            return withContext(Dispatchers.Default) {
                ByteArrayOutputStream().use { out ->
                    // The icon keeps PNG: its layers may be transparent at the edges.
                    if (cover != null) bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    else bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.toByteArray()
                }
            }
        }
    }
}
