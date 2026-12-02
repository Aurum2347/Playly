package com.playly.player.data.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The user's own particle pictures (2.2): small PNGs (long edge [ParticleRules.IMAGE_EDGE]) in
 * filesDir/particles, named <uuid>.png. Device only, like the wallpaper: a restored backup that
 * names missing files simply shows none of them.
 */
class ParticleImageStore(context: Context) {
    private val appContext = context.applicationContext

    /** The names of the pictures made from [uris] (at most [room]); ones that are not pictures are skipped. */
    suspend fun import(uris: List<Uri>, room: Int): List<String> = withContext(Dispatchers.IO) {
        uris.take(room.coerceAtLeast(0)).mapNotNull { importOne(it) }
    }

    private suspend fun importOne(uri: Uri): String? = try {
        val edge = ParticleRules.IMAGE_EDGE
        val request = ImageRequest.Builder(appContext).data(uri).size(edge).allowHardware(false).build()
        val result = SingletonImageLoader.get(appContext).execute(request) as? SuccessResult
        val bitmap = result?.image?.asDrawable(appContext.resources)?.toBitmap()
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) null else {
            val k = edge.toFloat() / maxOf(bitmap.width, bitmap.height)
            val small = if (k < 1f) bitmap.scale((bitmap.width * k).toInt().coerceAtLeast(1), (bitmap.height * k).toInt().coerceAtLeast(1)) else bitmap
            val dir = dirIn(appContext).apply { mkdirs() }
            val name = "${UUID.randomUUID()}.png"
            val file = File(dir, name)
            val written = file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (written) name else { file.delete(); null }
        }
    } catch (e: Exception) {
        null
    }

    /** Deletes every picture not named in [keep]. */
    suspend fun prune(keep: Set<String>) = withContext(Dispatchers.IO) {
        dirIn(appContext).listFiles()?.forEach { file ->
            if (file.name !in keep) {
                file.delete()
                cache.remove(file.name)
            }
        }
    }

    companion object {
        private fun dirIn(context: Context) = File(context.filesDir, "particles")

        /** Decoded pictures by name; a name is never reused, so an entry never goes stale. */
        private val cache = ConcurrentHashMap<String, Bitmap>()

        fun fileIn(context: Context, name: String): File? =
            name.takeIf(ParticleRules::isImageName)?.let { File(dirIn(context), it) }?.takeIf { it.isFile }

        /** The picture [name], decoded once per process; null when missing or broken. Call off the main thread. */
        fun load(context: Context, name: String): Bitmap? = cache[name] ?: fileIn(context, name)
            ?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
            ?.also { cache[name] = it }
    }
}
