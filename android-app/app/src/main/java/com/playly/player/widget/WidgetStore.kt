package com.playly.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * The last track the widgets showed, kept across process death (fix round stage 6.4): title,
 * artist and cover key in a small preferences file, the downscaled cover as a JPEG beside it.
 * A widget refreshed in a fresh process (launcher restart, reboot) shows this paused track.
 */
class WidgetStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val coverFile get() = File(app.filesDir, COVER_FILE)

    fun read(): WidgetState? {
        val title = prefs.getString(K_TITLE, null) ?: return null
        return WidgetState(title = title, artist = prefs.getString(K_ARTIST, null), playing = false, artworkKey = prefs.getString(K_ART, null))
    }

    /** Saves the track part of [state]; play state is not kept (a new process is always paused). */
    fun write(state: WidgetState) {
        if (!state.hasTrack) return clear()
        if (state.title == prefs.getString(K_TITLE, null) && state.artist == prefs.getString(K_ARTIST, null) &&
            state.artworkKey == prefs.getString(K_ART, null)
        ) return
        prefs.edit().putString(K_TITLE, state.title).putString(K_ARTIST, state.artist).putString(K_ART, state.artworkKey).apply()
    }

    /** The accent the widgets were last drawn with, for a refresh without the service. */
    fun accent(default: Int): Int = prefs.getInt(K_ACCENT, default)

    fun writeAccent(argb: Int) {
        if (prefs.getInt(K_ACCENT, 0) != argb) prefs.edit().putInt(K_ACCENT, argb).apply()
    }

    fun clear() {
        if (prefs.contains(K_TITLE)) prefs.edit().remove(K_TITLE).remove(K_ARTIST).remove(K_ART).remove(K_COVER_KEY).apply()
        runCatching { coverFile.delete() }
    }

    /** The stored cover if it belongs to [artworkKey]. Small file, read off the main thread. */
    fun readCover(artworkKey: String?): Bitmap? {
        if (artworkKey == null || prefs.getString(K_COVER_KEY, null) != artworkKey) return null
        return runCatching { BitmapFactory.decodeFile(coverFile.path) }.getOrNull()
    }

    fun writeCover(artworkKey: String, bitmap: Bitmap?) {
        runCatching {
            if (bitmap == null) {
                coverFile.delete()
            } else {
                val tmp = File(app.filesDir, "$COVER_FILE.tmp")
                tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                if (!tmp.renameTo(coverFile)) {
                    coverFile.delete()
                    tmp.renameTo(coverFile)
                }
            }
            prefs.edit().putString(K_COVER_KEY, artworkKey).apply()
        }
    }

    private companion object {
        const val PREFS = "widget_last_track"
        const val COVER_FILE = "widget_cover.jpg"
        const val K_TITLE = "title"
        const val K_ARTIST = "artist"
        const val K_ART = "artwork"
        const val K_COVER_KEY = "cover_key"
        const val K_ACCENT = "accent"
        const val JPEG_QUALITY = 88
    }
}
