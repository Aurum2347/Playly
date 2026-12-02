package com.playly.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.core.content.ContextCompat
import com.playly.player.R
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.playly.player.playback.ArtworkUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The widget cover (fix round stage 6.1): the same `playly-artwork:` key the notification uses,
 * read through the app's Coil loader (embedded art, custom covers, shared cache), at the 2x2
 * square's size (the largest cover) and never above [WidgetRules.MAX_COVER_PX] / the byte budget, as a software
 * bitmap: RemoteViews send it over binder to the launcher.
 */
internal object WidgetCovers {
    suspend fun load(context: Context, key: String): Bitmap? = try {
        val target = WidgetRules.coverTargetPx(WidgetRules.SQUARE_COVER_DP, density = context.resources.displayMetrics.density)
        val artwork = ArtworkUri.parse(Uri.parse(key)) ?: return null
        val request = ImageRequest.Builder(context).data(artwork).size(target).allowHardware(false).build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
        bitmap?.let { fit(it, target) }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    /** A copy no larger than [target] on its long edge, ARGB (a hardware bitmap cannot be parcelled). */
    private suspend fun fit(source: Bitmap, target: Int): Bitmap = withContext(Dispatchers.Default) {
        val (w, h) = WidgetRules.scaledSize(source.width, source.height, target)
        val software = source.config != Bitmap.Config.HARDWARE
        when {
            w == source.width && h == source.height && software -> source
            software -> Bitmap.createScaledBitmap(source, w, h, true)
            else -> source.copy(Bitmap.Config.ARGB_8888, false).let { if (it.width == w && it.height == h) it else Bitmap.createScaledBitmap(it, w, h, true) }
        }
    }

    private val placeholders = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    /**
     * 2.3 S6: the accent placeholder of a [coverDp] cover tile ([WidgetPlaceholder]), or with
     * [noteOnly] just the note (the 2x2 square, whose panel is the tile). Cached per accent and size.
     */
    fun placeholder(context: Context, coverDp: Int, accent: Int, noteOnly: Boolean = false): Bitmap? = try {
        val res = context.resources
        val density = res.displayMetrics.density
        val radius = if (noteOnly) 0f else res.getDimension(R.dimen.widget_inner_radius)
        val key = WidgetPlaceholder.key(coverDp, accent, density, radius) + if (noteOnly) ":note" else ""
        placeholders[key] ?: drawPlaceholder(context, coverDp, accent, density, radius, noteOnly)?.also {
            if (placeholders.size >= MAX_PLACEHOLDERS) placeholders.clear()
            placeholders[key] = it
        }
    } catch (e: Exception) {
        null
    }

    private fun drawPlaceholder(context: Context, coverDp: Int, accent: Int, density: Float, radius: Float, noteOnly: Boolean): Bitmap? {
        val g = WidgetPlaceholder.geometry(coverDp, density, radius)
        val colors = WidgetPlaceholder.colors(accent)
        val bitmap = Bitmap.createBitmap(g.sizePx, g.sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (!noteOnly) {
            val half = g.borderPx / 2f
            paint.color = colors.background
            canvas.drawRoundRect(RectF(0f, 0f, g.sizePx.toFloat(), g.sizePx.toFloat()), g.radiusPx, g.radiusPx, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = g.borderPx
            paint.color = colors.border
            val r = (g.radiusPx - half).coerceAtLeast(0f)
            canvas.drawRoundRect(RectF(half, half, g.sizePx - half, g.sizePx - half), r, r, paint)
        }
        // One opaque path (S4), so the joins never show lighter.
        val note = ContextCompat.getDrawable(context, R.drawable.ic_music_note)?.mutate() ?: return bitmap
        note.setTint(colors.note)
        val (start, edge) = if (noteOnly) 0 to g.sizePx else g.noteInsetPx to g.notePx
        note.setBounds(start, start, start + edge, start + edge)
        note.draw(canvas)
        return bitmap
    }

    private const val MAX_PLACEHOLDERS = 12
}
