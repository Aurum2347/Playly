package com.playly.player.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.playly.player.data.favorites.FavoriteSort
import com.playly.player.data.playlists.PlaylistsOrder
import com.playly.player.data.library.TrackSort
import com.playly.player.data.library.scan.LibraryFilter
import com.playly.player.playback.audio.Equalizer
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

private fun JsonElement.primitiveOrNull(): JsonPrimitive? = this as? JsonPrimitive

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    /** User override; the system "remove animations" setting is honoured independently. */
    val reduceMotion: Boolean = false,
    /** Completion time of the last full library scan, or null if none ever finished. */
    val lastScanAt: Long? = null,
    /** Order of the "All tracks" lists (Home and Library). */
    val trackSort: TrackSort = TrackSort.Title,
    /** Stage 8.1: order of the Favourites page (newest first by default). */
    val favoriteSort: FavoriteSort = FavoriteSort.Added,
    /** 2.1: order of the Playlists tab. */
    val playlistsOrder: PlaylistsOrder = PlaylistsOrder.Recent,
    /** Spec §9: starting a track from a list also opens the full-screen player. Off by default. */
    val openPlayerOnPlay: Boolean = false,
    /** Spec §10: a very faint colour from the cover behind the full-screen player. Off by default. */
    val playerArtworkTint: Boolean = false,
    /** Stage 8.3: the 15-band equaliser, its preset (or Equalizer.CUSTOM) and the user's own bands. */
    val eqEnabled: Boolean = false,
    val eqPreset: String = Equalizer.FLAT,
    val eqCustomGains: List<Float> = Equalizer.FLAT_GAINS,
    val monoAudio: Boolean = false,
    val normalizeVolume: Boolean = false,
    val skipSilence: Boolean = false,
    /** Stage 9.1: tracks shorter than this many seconds stay out of the library (0 = keep all). */
    val minTrackSeconds: Int = 0,
    /** Stage 9.1: folder paths hidden from the library, with their subfolders. */
    val excludedFolders: Set<String> = emptySet(),
    /** Stage 9.1: a restored queue continues where it stopped; off = from the start of the track. */
    val resumePosition: Boolean = true,
    /** Stage 9.1: pause when headphones are unplugged or Bluetooth disconnects. */
    val pauseOnNoisy: Boolean = true,
    /** Stage 9.1: what happens when the last track of the queue finished. */
    val queueEnd: QueueEndAction = QueueEndAction.Stop,
    /** Stage 9.3: accent colour, list row height, covers in lists. */
    val accent: AccentChoice = AccentChoice.Neutral,
    /** 2.1: a custom accent colour (ARGB) from the accent sheet; null = [accent]. */
    val accentColor: Int? = null,
    /** 2.1: the accent gradient for filled controls; null = one colour. */
    val accentGradient: AccentGradient? = null,
    val listDensity: ListDensity = ListDensity.Comfortable,
    val listArtwork: Boolean = true,
    /** Stage 9.3: swiping Playly away from recent apps keeps the music playing (off = stop). */
    val keepPlayingOnSwipe: Boolean = true,
    /** Stage 10: seconds the end of a track overlaps the next one (0 = off). */
    val crossfadeSeconds: Int = 0,
    /** 2.1 stage 8: even out loudness between tracks (ReplayGain/R128 tags, else a measured value). */
    val levelVolume: Boolean = false,
    /** 2.1 stage 8: the spectrum under the cover in the full player. */
    val playerVisualizer: VisualizerStyle = VisualizerStyle.Off,
    /** Stage 10: the user's interface font (CustomFontStore), by name; null = system font. */
    val customFontName: String? = null,
    /** Its file in the app's fonts folder; a new name for every import. */
    val customFontFile: String? = null,
    /** The app wallpaper in the app's own folder (WallpaperStore); null = the plain background. */
    val wallpaperFile: String? = null,
    /** 2.1 stage 7: the background (picture, cover, gradient or colour) and its effects. */
    val backdrop: BackdropStyle = BackdropStyle(),
    /** Stage 8 batch C: the user's saved themes (ThemePresets). In backups. */
    val userThemes: List<ThemePreset> = emptyList(),
    /** 2.2 S3: the launcher icon (AppIcons id). Device-specific, so not in backups. */
    val appIcon: String = "standard",
) {
    val libraryFilter: LibraryFilter
        get() = LibraryFilter(minTrackSeconds * 1000L, excludedFolders)

    /** The bands the equaliser plays with (and the sliders show), whether it is on or not. */
    val eqGains: List<Float>
        get() = if (eqPreset == Equalizer.CUSTOM) eqCustomGains else Equalizer.preset(eqPreset)?.gains ?: Equalizer.FLAT_GAINS
}

/** Small, typed settings store. DataStore writes are atomic, so a crash never leaves half a file. */
class SettingsRepository(private val store: DataStore<Preferences>) {
    private object Keys {
        val onboardingCompleted = booleanPreferencesKey("onboarding_completed")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val lastScanAt = longPreferencesKey("last_scan_at")
        val trackSort = stringPreferencesKey("track_sort")
        val favoriteSort = stringPreferencesKey("favorite_sort")
        val playlistsOrder = stringPreferencesKey("playlists_order")
        val openPlayerOnPlay = booleanPreferencesKey("open_player_on_play")
        val playerArtworkTint = booleanPreferencesKey("player_artwork_tint")
        val eqEnabled = booleanPreferencesKey("eq_enabled")
        val eqPreset = stringPreferencesKey("eq_preset")
        val eqCustomGains = stringPreferencesKey("eq_custom_gains")
        val monoAudio = booleanPreferencesKey("mono_audio")
        val normalizeVolume = booleanPreferencesKey("normalize_volume")
        val skipSilence = booleanPreferencesKey("skip_silence")
        val minTrackSeconds = intPreferencesKey("min_track_seconds")
        val crossfadeSeconds = intPreferencesKey("crossfade_seconds")
        val customFontName = stringPreferencesKey("custom_font_name")
        val customFontFile = stringPreferencesKey("custom_font_file")
        val wallpaperFile = stringPreferencesKey("wallpaper_file")
        /** Before 2.1; read only when [backdrop] is unset (BackdropRules.migrate). */
        val wallpaperDim = stringPreferencesKey("wallpaper_dim")
        val backdrop = stringPreferencesKey("backdrop")
        val userThemes = stringPreferencesKey("user_themes")
        val excludedFolders = stringSetPreferencesKey("excluded_folders")
        val resumePosition = booleanPreferencesKey("resume_position")
        val pauseOnNoisy = booleanPreferencesKey("pause_on_noisy")
        val queueEnd = stringPreferencesKey("queue_end")
        val accent = stringPreferencesKey("accent")
        val accentColor = stringPreferencesKey("accent_color")
        val accentGradient = stringPreferencesKey("accent_gradient")
        val listDensity = stringPreferencesKey("list_density")
        val listArtwork = booleanPreferencesKey("list_artwork")
        val keepPlayingOnSwipe = booleanPreferencesKey("keep_playing_on_swipe")
        val levelVolume = booleanPreferencesKey("level_volume")
        val playerVisualizer = stringPreferencesKey("player_visualizer")
        val appIcon = stringPreferencesKey("app_icon")

        /** Stage 9.2: what a backup carries. Not the scan time or onboarding: those belong to the device. */
        val backupBooleans = listOf(
            reduceMotion, openPlayerOnPlay, playerArtworkTint, eqEnabled, monoAudio, normalizeVolume,
            skipSilence, resumePosition, pauseOnNoisy, listArtwork, keepPlayingOnSwipe, levelVolume,
        )
        val backupStrings = listOf(trackSort, favoriteSort, playlistsOrder, eqPreset, eqCustomGains, queueEnd, accent, accentColor, accentGradient, listDensity, wallpaperDim, backdrop, userThemes, playerVisualizer)
        val backupInts = listOf(minTrackSeconds, crossfadeSeconds)
        val backupStringSets = listOf(excludedFolders)

        /** Keys of removed features (2.1: profile name and avatar, recent accent colours). */
        val retired = listOf("profile_name", "avatar_file", "accent_recent").map(::stringPreferencesKey)
    }

    /** Stage 9.2: the user's settings for a backup file, by key name. Unset ones are left out. */
    suspend fun exportBackup(): Map<String, JsonElement> {
        val prefs = store.data.catch { emit(emptyPreferences()) }.first()
        val out = LinkedHashMap<String, JsonElement>()
        Keys.backupBooleans.forEach { key -> prefs[key]?.let { out[key.name] = JsonPrimitive(it) } }
        Keys.backupStrings.forEach { key -> prefs[key]?.let { out[key.name] = JsonPrimitive(it) } }
        Keys.backupInts.forEach { key -> prefs[key]?.let { out[key.name] = JsonPrimitive(it) } }
        Keys.backupStringSets.forEach { key -> prefs[key]?.let { set -> out[key.name] = JsonArray(set.map(::JsonPrimitive)) } }
        return out
    }

    /**
     * Puts back settings from a backup in one atomic write. Unknown keys (also those of removed
     * settings, such as the old album/artist/genre/folder sorts) and values of the wrong type are
     * skipped; wrong values of the right type fall back to defaults when read.
     */
    suspend fun importBackup(values: Map<String, JsonElement>): Int {
        var applied = 0
        store.edit { prefs ->
            Keys.backupBooleans.forEach { key -> values[key.name]?.primitiveOrNull()?.booleanOrNull?.let { prefs[key] = it; applied++ } }
            Keys.backupStrings.forEach { key ->
                values[key.name]?.primitiveOrNull()?.takeIf { it.isString }?.content?.let { prefs[key] = it; applied++ }
            }
            // 2.1: a backup's accent replaces this device's custom colour and gradient when it has none.
            if (values.containsKey(Keys.accent.name)) {
                if (!values.containsKey(Keys.accentColor.name)) prefs.remove(Keys.accentColor)
                if (!values.containsKey(Keys.accentGradient.name)) prefs.remove(Keys.accentGradient)
            }
            Keys.backupInts.forEach { key -> values[key.name]?.primitiveOrNull()?.intOrNull?.let { prefs[key] = it; applied++ } }
            Keys.backupStringSets.forEach { key ->
                (values[key.name] as? JsonArray)?.let { array ->
                    prefs[key] = array.mapNotNull { it.primitiveOrNull()?.takeIf { p -> p.isString }?.content }.toSet()
                    applied++
                }
            }
        }
        return applied
    }

    /**
     * Drops what removed features left on this device. Old backups still carry these keys;
     * [importBackup] skips them like any unknown key. Writes nothing when none is set.
     */
    suspend fun dropRetiredKeys() {
        val prefs = store.data.catch { emit(emptyPreferences()) }.first()
        if (Keys.retired.none { it in prefs }) return
        store.edit { edit -> Keys.retired.forEach { edit.remove(it) } }
    }

    val settings: Flow<AppSettings> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            AppSettings(
                onboardingCompleted = prefs[Keys.onboardingCompleted] ?: false,
                reduceMotion = prefs[Keys.reduceMotion] ?: false,
                lastScanAt = prefs[Keys.lastScanAt],
                trackSort = TrackSort.fromName(prefs[Keys.trackSort]),
                favoriteSort = FavoriteSort.fromName(prefs[Keys.favoriteSort]),
                playlistsOrder = PlaylistsOrder.fromName(prefs[Keys.playlistsOrder]),
                openPlayerOnPlay = prefs[Keys.openPlayerOnPlay] ?: false,
                playerArtworkTint = prefs[Keys.playerArtworkTint] ?: false,
                eqEnabled = prefs[Keys.eqEnabled] ?: false,
                eqPreset = eqPresetOf(prefs[Keys.eqPreset]),
                eqCustomGains = Equalizer.decode(prefs[Keys.eqCustomGains]),
                monoAudio = prefs[Keys.monoAudio] ?: false,
                normalizeVolume = prefs[Keys.normalizeVolume] ?: false,
                skipSilence = prefs[Keys.skipSilence] ?: false,
                minTrackSeconds = minSecondsOf(prefs[Keys.minTrackSeconds]),
                crossfadeSeconds = crossfadeOf(prefs[Keys.crossfadeSeconds]),
                customFontName = prefs[Keys.customFontName],
                customFontFile = prefs[Keys.customFontFile],
                wallpaperFile = prefs[Keys.wallpaperFile],
                backdrop = BackdropRules.migrate(prefs[Keys.backdrop], prefs[Keys.wallpaperFile], prefs[Keys.wallpaperDim]),
                userThemes = ThemePresets.decode(prefs[Keys.userThemes]),
                excludedFolders = prefs[Keys.excludedFolders].orEmpty(),
                resumePosition = prefs[Keys.resumePosition] ?: true,
                pauseOnNoisy = prefs[Keys.pauseOnNoisy] ?: true,
                queueEnd = QueueEndAction.fromName(prefs[Keys.queueEnd]),
                accent = AccentChoice.fromName(prefs[Keys.accent]),
                accentColor = prefs[Keys.accentColor]?.let { AccentColors.parseHex(it) },
                accentGradient = AccentGradient.decode(prefs[Keys.accentGradient]),
                listDensity = ListDensity.fromName(prefs[Keys.listDensity]),
                listArtwork = prefs[Keys.listArtwork] ?: true,
                keepPlayingOnSwipe = prefs[Keys.keepPlayingOnSwipe] ?: true,
                levelVolume = prefs[Keys.levelVolume] ?: false,
                playerVisualizer = VisualizerStyle.fromName(prefs[Keys.playerVisualizer]),
                appIcon = prefs[Keys.appIcon] ?: "standard",
            )
        }

    suspend fun setOnboardingCompleted() = store.edit { it[Keys.onboardingCompleted] = true }

    suspend fun setReduceMotion(enabled: Boolean) = store.edit { it[Keys.reduceMotion] = enabled }

    suspend fun setTrackSort(sort: TrackSort) = store.edit { it[Keys.trackSort] = sort.name }

    suspend fun setFavoriteSort(sort: FavoriteSort) = store.edit { it[Keys.favoriteSort] = sort.name }

    suspend fun setPlaylistsOrder(order: PlaylistsOrder) = store.edit { it[Keys.playlistsOrder] = order.name }

    suspend fun setOpenPlayerOnPlay(enabled: Boolean) = store.edit { it[Keys.openPlayerOnPlay] = enabled }

    suspend fun setPlayerArtworkTint(enabled: Boolean) = store.edit { it[Keys.playerArtworkTint] = enabled }

    suspend fun setLastScanAt(time: Long) = store.edit { it[Keys.lastScanAt] = time }

    suspend fun setEqEnabled(enabled: Boolean) = store.edit { it[Keys.eqEnabled] = enabled }

    /** A built-in preset, or Equalizer.CUSTOM to go back to the user's own bands. */
    suspend fun setEqPreset(id: String) = store.edit { it[Keys.eqPreset] = eqPresetOf(id) }

    /**
     * Moving a slider makes the shown bands the user's own: they start from what was playing
     * (a preset too), and the preset becomes Equalizer.CUSTOM.
     */
    suspend fun setEqBand(band: Int, gainDb: Float) = setEqBands(mapOf(band to gainDb))

    /** Several bands in one write (a finger drawn across the curve). */
    suspend fun setEqBands(bands: Map<Int, Float>) = store.edit { prefs ->
        val shown = AppSettings(
            eqPreset = eqPresetOf(prefs[Keys.eqPreset]),
            eqCustomGains = Equalizer.decode(prefs[Keys.eqCustomGains]),
        ).eqGains.toMutableList()
        bands.forEach { (band, gainDb) -> if (band in shown.indices) shown[band] = Equalizer.clampDb(gainDb) }
        prefs[Keys.eqCustomGains] = Equalizer.encode(shown)
        prefs[Keys.eqPreset] = Equalizer.CUSTOM
    }

    suspend fun setMonoAudio(enabled: Boolean) = store.edit { it[Keys.monoAudio] = enabled }

    suspend fun setNormalizeVolume(enabled: Boolean) = store.edit { it[Keys.normalizeVolume] = enabled }

    suspend fun setSkipSilence(enabled: Boolean) = store.edit { it[Keys.skipSilence] = enabled }

    suspend fun setMinTrackSeconds(seconds: Int) = store.edit { it[Keys.minTrackSeconds] = minSecondsOf(seconds) }

    suspend fun setCrossfadeSeconds(seconds: Int) = store.edit { it[Keys.crossfadeSeconds] = crossfadeOf(seconds) }

    /** A new font file is in place; nulls go back to the system font. */
    suspend fun setCustomFont(name: String?, fileName: String?) = store.edit { prefs ->
        if (name == null || fileName == null) {
            prefs.remove(Keys.customFontName)
            prefs.remove(Keys.customFontFile)
        } else {
            prefs[Keys.customFontName] = name
            prefs[Keys.customFontFile] = fileName
        }
    }

    /** A new wallpaper file is in place; null goes back to the plain background. */
    suspend fun setWallpaper(fileName: String?) = store.edit { prefs ->
        if (fileName == null) prefs.remove(Keys.wallpaperFile) else prefs[Keys.wallpaperFile] = fileName
    }

    /** Stage 7: the background editor's Save, picture file and style in one atomic write. */
    suspend fun setBackdrop(style: BackdropStyle, fileName: String?) = store.edit { prefs ->
        if (fileName == null) prefs.remove(Keys.wallpaperFile) else prefs[Keys.wallpaperFile] = fileName
        prefs[Keys.backdrop] = style.normalized().encode()
        prefs.remove(Keys.wallpaperDim)
    }

    /** True when [folderPath] was newly hidden. */
    suspend fun excludeFolder(folderPath: String): Boolean {
        val path = LibraryFilter.normalize(folderPath) ?: return false
        var added = false
        store.edit { prefs ->
            val current = prefs[Keys.excludedFolders].orEmpty()
            added = path !in current
            if (added) prefs[Keys.excludedFolders] = current + path
        }
        return added
    }

    suspend fun includeFolder(folderPath: String) = store.edit { prefs ->
        prefs[Keys.excludedFolders] = prefs[Keys.excludedFolders].orEmpty() - folderPath
    }

    suspend fun setResumePosition(enabled: Boolean) = store.edit { it[Keys.resumePosition] = enabled }

    suspend fun setPauseOnNoisy(enabled: Boolean) = store.edit { it[Keys.pauseOnNoisy] = enabled }

    suspend fun setQueueEnd(action: QueueEndAction) = store.edit { it[Keys.queueEnd] = action.name }

    suspend fun setAccent(accent: AccentChoice) = store.edit {
        it[Keys.accent] = accent.name
        it.remove(Keys.accentColor)
        it.remove(Keys.accentGradient)
    }

    /**
     * 2.1: the accent sheet's result. A colour equal to one of the classic accents is stored as
     * that choice (so older builds and backups read it), any other as HEX. Its colours go to
     * the front of the recent list.
     */
    suspend fun setAccentStyle(color: Int, gradient: AccentGradient?) = store.edit { prefs -> writeAccent(prefs, color, gradient) }

    /**
     * Stage 8 batch C: a theme's accent and background in one write. The picture file stays
     * unless [wallpaperFile] names the copy of the theme's own picture (2.1 stage 4).
     */
    suspend fun applyTheme(theme: ThemePreset, backdrop: BackdropStyle = theme.backdrop, wallpaperFile: String? = null) = store.edit { prefs ->
        writeAccent(prefs, theme.accent, theme.gradientValue)
        prefs[Keys.backdrop] = backdrop.normalized().encode()
        if (wallpaperFile != null) prefs[Keys.wallpaperFile] = wallpaperFile
        prefs.remove(Keys.wallpaperDim)
    }

    /**
     * 2.1 stage 4: accent, gradient, background (particles are part of it), its picture and the
     * player visualizer back to defaults in one write. Saved themes stay.
     */
    suspend fun resetAppearance() = store.edit { prefs ->
        listOf(Keys.accent, Keys.accentColor, Keys.accentGradient, Keys.backdrop, Keys.wallpaperDim, Keys.wallpaperFile, Keys.playerVisualizer)
            .forEach { prefs.remove(it) }
    }

    suspend fun setUserThemes(themes: List<ThemePreset>) = store.edit { prefs ->
        if (themes.isEmpty()) prefs.remove(Keys.userThemes) else prefs[Keys.userThemes] = ThemePresets.encode(themes)
    }

    private fun writeAccent(prefs: MutablePreferences, color: Int, gradient: AccentGradient?) {
        val choice = AccentChoice.entries.firstOrNull { (it.argb.toInt() and 0xFFFFFF) == (color and 0xFFFFFF) }
        if (choice != null) {
            prefs[Keys.accent] = choice.name
            prefs.remove(Keys.accentColor)
        } else {
            prefs[Keys.accentColor] = AccentColors.toHex(color).drop(1)
        }
        if (gradient != null) prefs[Keys.accentGradient] = gradient.encode() else prefs.remove(Keys.accentGradient)
    }

    suspend fun setListDensity(density: ListDensity) = store.edit { it[Keys.listDensity] = density.name }

    suspend fun setListArtwork(enabled: Boolean) = store.edit { it[Keys.listArtwork] = enabled }

    suspend fun setKeepPlayingOnSwipe(enabled: Boolean) = store.edit { it[Keys.keepPlayingOnSwipe] = enabled }
    suspend fun setLevelVolume(enabled: Boolean) = store.edit { it[Keys.levelVolume] = enabled }

    suspend fun setPlayerVisualizer(style: VisualizerStyle) = store.edit { it[Keys.playerVisualizer] = style.name }

    /** 2.2 S3: the chosen launcher icon; AppIconSwitcher applies it. */
    suspend fun setAppIcon(id: String) = store.edit { it[Keys.appIcon] = id }
}

/** Unknown or removed preset ids fall back to Flat. */
private fun eqPresetOf(raw: String?): String =
    if (raw != null && (raw == Equalizer.CUSTOM || Equalizer.preset(raw) != null)) raw else Equalizer.FLAT

/** Only the offered choices are stored; anything else keeps every track. */
private fun minSecondsOf(raw: Int?): Int = raw?.takeIf { it in LibraryFilter.MIN_DURATION_CHOICES } ?: 0

/** Crossfade lengths offered in Settings, in seconds (0 = off). */
val CROSSFADE_CHOICES = listOf(0, 2, 4, 6, 8, 10, 12)

private fun crossfadeOf(raw: Int?): Int = raw?.takeIf { it in CROSSFADE_CHOICES } ?: 0

/** Stage 9.1: after the last track of a queue that does not repeat. */
enum class QueueEndAction {
    /** Stay on the finished last track (play starts it again). */
    Stop,
    /** Go back to the first track, paused: play starts the whole queue again. */
    Rewind;

    companion object {
        fun fromName(name: String?): QueueEndAction = entries.firstOrNull { it.name == name } ?: Stop
    }
}

/** 2.1 stage 8: the spectrum in the full player. */
enum class VisualizerStyle {
    Off,
    Bars,
    Wave;

    companion object {
        fun fromName(name: String?): VisualizerStyle = entries.firstOrNull { it.name == name } ?: Off
    }
}
