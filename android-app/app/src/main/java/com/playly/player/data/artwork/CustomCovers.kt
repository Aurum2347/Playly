package com.playly.player.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Covers the user took from other tracks. The picture is copied into the app's own folder, so
 * it stays when the source track goes away; audio files are never changed. Track covers are
 * looked up by track uri when an [Artwork] is keyed and fetched, so lists, the player and the
 * media notification all pick them up.
 */
object TrackCovers {
    /** Track uri -> copied JPEG; a snapshot map, so rows showing a track redraw when it changes. */
    private val paths = mutableStateMapOf<String, String>()

    fun pathFor(trackUri: String): String? = paths[trackUri]

    internal fun replaceAll(all: Map<String, String>) = Snapshot.withMutableSnapshot {
        paths.clear()
        paths.putAll(all)
    }

    internal fun set(trackUri: String, path: String?) = Snapshot.withMutableSnapshot {
        if (path == null) paths.remove(trackUri) else paths[trackUri] = path
    }

    internal fun snapshot(): Map<String, String> = paths.toMap()
}

class CoverStore(private val context: Context) {
    private val dir get() = context.filesDir.resolve(DIR)
    private val index get() = dir.resolve(INDEX)

    /** Reads the saved track covers; call once at start, off the main thread. */
    suspend fun load() = withContext(Dispatchers.IO) {
        val saved = runCatching { Json.decodeFromString<Map<String, String>>(index.readText()) }.getOrNull().orEmpty()
        TrackCovers.replaceAll(saved.filterValues { File(it).isFile })
    }

    /** Gives [trackUri] the cover of [from]; false when [from] has no picture. */
    suspend fun setTrackCover(trackUri: String, from: Any): Boolean = withContext(Dispatchers.IO) {
        val file = copy(from, "track") ?: return@withContext false
        if (record(trackUri, file.path)) true else {
            file.delete()
            false
        }
    }

    /** Back to the track's own cover. */
    suspend fun resetTrackCover(trackUri: String) = withContext(Dispatchers.IO) {
        record(trackUri, null)
    }

    /** A copy of [from]'s cover for a playlist, as a file uri; null when it has no picture. */
    suspend fun copyForPlaylist(from: Artwork): String? = withContext(Dispatchers.IO) {
        copy(from, "playlist")?.let { Uri.fromFile(it).toString() }
    }

    private suspend fun copy(from: Any, prefix: String): File? {
        val request = ImageRequest.Builder(context).data(from).size(EDGE).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        val bitmap = result.image.asDrawable(context.resources).toBitmap()
        dir.mkdirs()
        val file = dir.resolve("$prefix-${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}.jpg")
        return try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            file
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    @Synchronized
    private fun record(key: String, path: String?): Boolean {
        val old = TrackCovers.pathFor(key)
        val next = TrackCovers.snapshot().toMutableMap()
        if (path == null) next.remove(key) else next[key] = path
        val tmp = dir.resolve("$INDEX.tmp")
        return try {
            dir.mkdirs()
            tmp.writeText(Json.encodeToString(next))
            java.nio.file.Files.move(tmp.toPath(), index.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            TrackCovers.set(key, path)
            old?.let { File(it).delete() }
            true
        } catch (_: java.io.IOException) {
            tmp.delete()
            false
        }
    }

    companion object {
        private const val DIR = "covers"
        private const val INDEX = "tracks.json"
        private const val EDGE = 1024
        private const val JPEG_QUALITY = 90

        /** True for a picture this store made (a playlist cover to delete, not a grant to release). */
        fun isOwned(uri: String): Boolean = uri.startsWith("file:") && uri.contains("/$DIR/")
    }
}
