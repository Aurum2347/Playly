package com.playly.player.data.settings

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Before 2.1: the three-step wallpaper dim; now only read to migrate (BackdropRules.migrate). */
enum class WallpaperDim(val alpha: Float) {
    Light(0.55f),
    Medium(0.7f),
    Strong(0.82f);

    companion object {
        fun fromName(name: String?): WallpaperDim = entries.firstOrNull { it.name == name } ?: Medium
    }
}

/**
 * The app wallpaper: one picture from the user's files, scaled to about screen size and copied
 * into private storage under a new name each time (no cache can show the old one). The music
 * folder and the original picture are never touched.
 */
class WallpaperStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir: File get() = dirIn(appContext)

    /** The new file name, or null when [uri] is not a picture. */
    suspend fun import(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(appContext).data(uri).size(MAX_EDGE).allowHardware(false).build()
            val result = SingletonImageLoader.get(appContext).execute(request) as? SuccessResult ?: return@withContext null
            val bitmap = result.image.asDrawable(appContext.resources).toBitmap()
            dir.mkdirs()
            val name = "wallpaper-${System.currentTimeMillis()}.jpg"
            val file = File(dir, name)
            val written = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            if (!written) {
                file.delete()
                return@withContext null
            }
            name
        } catch (e: Exception) {
            null
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) { removeAllExcept(null) }

    /** 2.1 stage 4: the file the settings name, or null when it is gone. */
    fun file(fileName: String?): File? = fileIn(appContext, fileName)

    /** 2.1 stage 4: a copy of [source] as the wallpaper file [name]; null when it could not be written. */
    suspend fun adopt(source: File, name: String): String? = withContext(Dispatchers.IO) {
        if ('/' in name || !source.isFile) return@withContext null
        dir.mkdirs()
        val target = File(dir, name)
        runCatching { source.copyTo(target, overwrite = true) }.getOrNull()?.takeIf { it.length() == source.length() }?.let { name }
            ?: run { target.delete(); null }
    }

    /**
     * Stage 7: the background editor imports into a draft; on Save (or when the draft is thrown
     * away) every file but the one the settings name goes.
     */
    suspend fun prune(keep: String?) = withContext(Dispatchers.IO) { removeAllExcept(keep) }

    private fun removeAllExcept(keep: String?) {
        dir.listFiles()?.forEach { if (it.name != keep) it.delete() }
    }

    companion object {
        /** Long edge: sharp on a phone, small enough to decode fast at every start. */
        private const val MAX_EDGE = 1600
        private const val JPEG_QUALITY = 88

        private fun dirIn(context: Context): File = File(context.filesDir, "wallpaper")

        /** The wallpaper file the settings name, or null when it is gone. */
        fun fileIn(context: Context, fileName: String?): File? =
            fileName?.takeIf { it.isNotBlank() && '/' !in it }?.let { File(dirIn(context), it) }?.takeIf { it.isFile }
    }
}
