package com.playly.player.data.settings

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** 2.1 stage 4: the pictures of the user's themes, one file per theme, apart from the wallpaper. */
class ThemeImageStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = dirIn(appContext)

    fun file(name: String?): File? = fileIn(appContext, name)

    companion object {
        private fun dirIn(context: Context) = File(context.filesDir, "theme-images")

        /** The picture of a theme, or null when it has none or the file is gone. */
        fun fileIn(context: Context, name: String?): File? =
            name?.takeIf(ThemeImages::isSafeName)?.let { File(dirIn(context), it) }?.takeIf { it.isFile }
    }

    /** A copy of [source] named [name]; null when it could not be written whole. */
    suspend fun copyIn(source: File, name: String): String? = withContext(Dispatchers.IO) {
        if (!ThemeImages.isSafeName(name) || !source.isFile) return@withContext null
        dir.mkdirs()
        val target = File(dir, name)
        val ok = runCatching { source.copyTo(target, overwrite = true).length() == source.length() }.getOrDefault(false)
        if (ok) name else { target.delete(); null }
    }

    suspend fun delete(names: Collection<String>) = withContext(Dispatchers.IO) {
        names.filter(ThemeImages::isSafeName).forEach { File(dir, it).delete() }
    }
}

/**
 * 2.1 stage 4: applying, saving and deleting themes with their pictures, and the appearance
 * reset. One lock, so two taps never interleave their file and settings writes.
 */
class ThemeLibrary(
    private val settings: SettingsRepository,
    private val wallpaper: WallpaperStore,
    private val images: ThemeImageStore,
) {
    private val lock = Mutex()

    /** Themes saved before 2.1 stage 4 get their own copy of the wallpaper they showed. */
    suspend fun migrateLegacy() = lock.withLock { migrateLocked() }

    suspend fun apply(theme: ThemePreset) = lock.withLock {
        migrateLocked()
        val app = settings.settings.first()
        val backdrop = ThemePresets.backdropFor(theme, app.backdrop)
        val image = theme.image
        val source = images.file(image)
        if (theme.backdrop.kind == BackdropKind.Image && image != null && source != null &&
            ThemeImages.sourceOf(app.wallpaperFile) != image
        ) {
            val name = wallpaper.adopt(source, ThemeImages.wallpaperNameFrom(image, System.currentTimeMillis()))
            if (name != null) {
                settings.applyTheme(theme, backdrop, name)
                wallpaper.prune(name)
                return@withLock
            }
        }
        settings.applyTheme(theme, backdrop)
    }

    /** Saves the look in use as a theme named [name]; a picture background is copied for it. */
    suspend fun save(name: String) = lock.withLock {
        migrateLocked()
        val app = settings.settings.first()
        val id = "user:${System.currentTimeMillis()}"
        val picture = if (app.backdrop.kind == BackdropKind.Image) wallpaper.file(app.wallpaperFile) else null
        val image = picture?.let { images.copyIn(it, ThemeImages.imageNameFor(id)) }
        val theme = ThemePresets.fromCurrent(id, name, app.accentColor ?: app.accent.argb.toInt(), app.accentGradient, app.backdrop, image)
        if (theme.name.isBlank()) {
            image?.let { images.delete(listOf(it)) }
            return@withLock
        }
        val after = ThemePresets.add(app.userThemes, theme)
        settings.setUserThemes(after)
        images.delete(ThemePresets.orphanImages(app.userThemes + theme, after))
    }

    suspend fun delete(id: String) = lock.withLock {
        val before = settings.settings.first().userThemes
        val after = ThemePresets.remove(before, id)
        settings.setUserThemes(after)
        images.delete(ThemePresets.orphanImages(before, after))
    }

    /**
     * Accent, gradient, background (with particles) and visualizer back to defaults. Saved
     * themes stay (with their pictures); the wallpaper file goes, nothing else uses it.
     */
    suspend fun resetAppearance() = lock.withLock {
        migrateLocked()
        settings.resetAppearance()
        wallpaper.remove()
    }

    private suspend fun migrateLocked() {
        val app = settings.settings.first()
        if (app.userThemes.none(ThemePresets::needsOwnImage)) return
        val picture = wallpaper.file(app.wallpaperFile) ?: return
        val updated = app.userThemes.map { theme ->
            if (!ThemePresets.needsOwnImage(theme)) theme
            else images.copyIn(picture, ThemeImages.imageNameFor(theme.id))?.let { theme.copy(image = it) } ?: theme
        }
        if (updated != app.userThemes) settings.setUserThemes(updated)
    }
}
