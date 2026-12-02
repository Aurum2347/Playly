package com.playly.player.data.playlists

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 2.1 stage 8: a picture across the top of a playlist's page. [file] is a name in the app's
 * banners folder; offsets -1..1 and scale 1..4 work like the background's ([BackdropRules.place]).
 */
@Serializable
data class PlaylistBanner(
    val file: String,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
) {
    fun normalized(): PlaylistBanner = BannerRules.fromStyle(this, BannerRules.toStyle(this).normalized())
}

/** The background editor's pan / zoom maths and clamping, for a banner. */
object BannerRules {
    /** Banner height over its width on a phone in portrait; capped in [heightFor]. */
    const val HEIGHT_SHARE = 0.56f
    const val MAX_HEIGHT_DP = 260f
    const val MIN_HEIGHT_DP = 140f

    fun heightFor(widthDp: Float): Float = (widthDp * HEIGHT_SHARE).coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)

    internal fun toStyle(b: PlaylistBanner) = BackdropStyle(offsetX = b.offsetX, offsetY = b.offsetY, scale = b.scale)

    internal fun fromStyle(b: PlaylistBanner, s: BackdropStyle) = b.copy(offsetX = s.offsetX, offsetY = s.offsetY, scale = s.scale)

    fun pan(b: PlaylistBanner, dx: Float, dy: Float, imgW: Float, imgH: Float, boxW: Float, boxH: Float): PlaylistBanner =
        fromStyle(b, BackdropRules.pan(toStyle(b), dx, dy, imgW, imgH, boxW, boxH))

    fun zoom(b: PlaylistBanner, factor: Float): PlaylistBanner = fromStyle(b, BackdropRules.zoom(toStyle(b), factor))

    /** A pinch around the point between the fingers (see BackdropRules.zoomAt). */
    fun zoomAt(b: PlaylistBanner, factor: Float, fx: Float, fy: Float, imgW: Float, imgH: Float, boxW: Float, boxH: Float): PlaylistBanner =
        fromStyle(b, BackdropRules.zoomAt(toStyle(b), factor, fx, fy, imgW, imgH, boxW, boxH))

    fun nudge(b: PlaylistBanner, dx: Float, dy: Float): PlaylistBanner = fromStyle(b, BackdropRules.nudge(toStyle(b), dx, dy))

    fun decode(text: String?): Map<Long, PlaylistBanner> {
        if (text.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString(serializer, text) }.getOrNull().orEmpty()
            .mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v.normalized() } }
            .filter { it.second.file.isNotBlank() && !it.second.file.contains('/') && !it.second.file.contains('\\') }
            .toMap()
    }

    fun encode(all: Map<Long, PlaylistBanner>): String = json.encodeToString(serializer, all.mapKeys { it.key.toString() })

    private val serializer = MapSerializer(String.serializer(), PlaylistBanner.serializer())
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
}

/**
 * Banners of every playlist: pictures copied into private storage (the original is never
 * touched) and one small index file. Not in backups, like picked playlist covers: a backup is
 * JSON without pictures.
 */
class PlaylistBannerStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir: File get() = File(appContext.filesDir, DIR)
    private val index: File get() = File(dir, INDEX)
    private val state = MutableStateFlow<Map<Long, PlaylistBanner>?>(null)
    private val lock = Mutex()

    private suspend fun loaded(): Map<Long, PlaylistBanner> = state.value ?: lock.withLock {
        state.value ?: withContext(Dispatchers.IO) {
            BannerRules.decode(runCatching { index.readText() }.getOrNull()).filterValues { File(dir, it.file).isFile }
        }.also { state.value = it }
    }

    fun banner(playlistId: Long): Flow<PlaylistBanner?> = state
        .onStart { loaded() }
        .map { it?.get(playlistId) }
        .distinctUntilChanged()

    fun fileOf(banner: PlaylistBanner): File = File(dir, banner.file)

    /** Copies the picture at [uri]; the new file name, or null when it is not a picture. */
    suspend fun import(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(appContext).data(uri).size(MAX_EDGE).allowHardware(false).build()
            val result = SingletonImageLoader.get(appContext).execute(request) as? SuccessResult ?: return@withContext null
            val bitmap = result.image.asDrawable(appContext.resources).toBitmap()
            dir.mkdirs()
            val name = "banner-${System.currentTimeMillis()}-${(Math.random() * 1e6).toInt()}.jpg"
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

    /** Saves (or with null removes) the banner of [playlistId]; files no banner names go. */
    suspend fun set(playlistId: Long, banner: PlaylistBanner?) {
        val current = loaded()
        lock.withLock {
            val next = current.toMutableMap()
            if (banner == null) next.remove(playlistId) else next[playlistId] = banner.normalized()
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                val tmp = File(dir, "$INDEX.tmp")
                tmp.writeText(BannerRules.encode(next))
                if (!tmp.renameTo(index)) {
                    index.delete()
                    tmp.renameTo(index)
                }
            }
            state.value = next
        }
        prune()
    }

    suspend fun remove(playlistId: Long) {
        if (loaded().containsKey(playlistId)) set(playlistId, null)
    }

    /** Deletes pictures that no saved banner names (an import the user then cancelled). */
    suspend fun prune(keep: String? = null) = withContext(Dispatchers.IO) {
        val names = loaded().values.mapTo(HashSet()) { it.file }
        keep?.let(names::add)
        dir.listFiles()?.forEach { f -> if (f.name != INDEX && f.name.startsWith("banner-") && f.name !in names) f.delete() }
    }

    companion object {
        private const val DIR = "banners"
        private const val INDEX = "banners.json"
        private const val MAX_EDGE = 1600
        private const val JPEG_QUALITY = 88
    }
}
