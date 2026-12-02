package com.playly.player

import android.content.Context
import com.playly.player.data.artwork.CoverCache
import com.playly.player.data.artwork.CoverStore
import com.playly.player.data.backup.BackupRepository
import com.playly.player.data.db.PlaylyDatabase
import com.playly.player.data.favorites.FavoritesRepository
import com.playly.player.data.lyrics.LyricsRepository
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.library.TrackFiles
import com.playly.player.data.library.duplicates.DuplicateFinder
import com.playly.player.data.library.browse.LibraryBrowser
import com.playly.player.data.library.scan.LibraryScanner
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.settings.CustomFontStore
import com.playly.player.data.settings.WallpaperStore
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.data.settings.settingsDataStore
import com.playly.player.data.tags.TagRepository
import com.playly.player.playback.PlaybackController
import com.playly.player.ui.UiMessageBus
import com.playly.player.playback.PlaybackStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency wiring. Everything is lazy so cold start only opens what the first screen needs. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Work that outlives any screen (scans). Never cancelled: it lives as long as the process. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: PlaylyDatabase by lazy { PlaylyDatabase.build(appContext) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext.settingsDataStore) }
    /** 2.2 S3: the launcher icon (activity-alias) switch. */
    val appIcons: com.playly.player.core.AppIconSwitcher by lazy { com.playly.player.core.AppIconSwitcher(appContext) }
    val scanner: LibraryScanner by lazy { LibraryScanner(appContext, database, settings, appScope) }
    val library: LibraryRepository by lazy {
        LibraryRepository(appContext.contentResolver, database, settings, scanner)
    }

    val playlists: PlaylistRepository by lazy {
        PlaylistRepository(appContext.contentResolver, database).also { repo -> repo.onDeleted = { id -> banners.remove(id) } }
    }

    /** 2.1 stage 8: pictures across the top of playlist pages. */
    val banners: com.playly.player.data.playlists.PlaylistBannerStore by lazy { com.playly.player.data.playlists.PlaylistBannerStore(appContext) }

    /** Favourite tracks (stage 8.1). */
    val favorites: FavoritesRepository by lazy { FavoritesRepository(database) }
    val lyrics: LyricsRepository by lazy { LyricsRepository(appContext, library) }

    /** Tag editing, file deletion and duplicate search (stage 8.4). */
    val tags: TagRepository by lazy { TagRepository(appContext, library) }
    val trackFiles: TrackFiles by lazy { TrackFiles(appContext.contentResolver, library) }
    val inspector: com.playly.player.data.library.TrackInspector by lazy { com.playly.player.data.library.TrackInspector(appContext, database) }
    val duplicates: DuplicateFinder by lazy { DuplicateFinder(library, trackFiles) }

    /** Size and clearing of the cover cache (stage 9.2). */
    val coverCache: CoverCache by lazy { CoverCache(appContext) }

    /** Covers taken from other tracks, for tracks and playlists. */
    val covers: CoverStore by lazy { CoverStore(appContext) }
    val customFont: CustomFontStore by lazy { CustomFontStore(appContext) }
    val wallpaper: WallpaperStore by lazy { WallpaperStore(appContext) }
    val particleImages: com.playly.player.data.settings.ParticleImageStore by lazy { com.playly.player.data.settings.ParticleImageStore(appContext) }
    /** 2.1 stage 4: themes with their own pictures, and the appearance reset. */
    val themes: com.playly.player.data.settings.ThemeLibrary by lazy {
        com.playly.player.data.settings.ThemeLibrary(settings, wallpaper, com.playly.player.data.settings.ThemeImageStore(appContext))
    }

    /** Backups and M3U playlist files (stage 9.2). */
    val backup: BackupRepository by lazy {
        BackupRepository(appContext.contentResolver, database, settings, playlists, favorites, BuildConfig.VERSION_NAME)
    }

    /** Albums, artists, genres and folders, grouped once and shared by every screen. */
    val searchHistory: com.playly.player.data.search.SearchHistory by lazy { com.playly.player.data.search.SearchHistory(appContext) }
    val browser: LibraryBrowser by lazy { LibraryBrowser(database.trackDao(), appScope) }

    /** Saved queue and position; written by the playback service, outside of Room on purpose (one atomic file). */
    val playbackStore: PlaybackStateStore by lazy { PlaybackStateStore(appContext.filesDir) }

    /** "Add tracks": moving picked files into a music folder (2.1 fix stage 2); outlives screens. */
    val importer: com.playly.player.ui.importing.TrackImporter by lazy {
        com.playly.player.ui.importing.TrackImporter(appContext.contentResolver, library, messages, appScope)
    }

    /** "Передать": tracks into a `.playly` pack (2.2 S2b); outlives screens. */
    val exporter: com.playly.player.data.transfer.PackExporter by lazy {
        com.playly.player.data.transfer.PackExporter(
            appContext, database.trackDao(), lyrics, "Playly Android ${BuildConfig.VERSION_NAME}", appScope,
        )
    }

    /** Snackbar messages that must outlive the screen that sent them. */
    val messages: UiMessageBus by lazy { UiMessageBus() }

    /** Receiving a `.playly` pack, with undo (2.2 S2c); outlives screens. */
    val packImporter: com.playly.player.ui.transfer.PackImporter by lazy {
        val resolver = appContext.contentResolver
        val support = com.playly.player.ui.transfer.PackImportSupport(resolver, library, playlists, covers)
        com.playly.player.ui.transfer.PackImporter(
            resolver, database.trackDao(), support,
            com.playly.player.ui.transfer.PackImportRun(resolver, library, playlists, covers, support),
            com.playly.player.data.transfer.LastImportStore(appContext.filesDir), messages, appScope,
        )
    }

    /** The UI's view of the playback session (main thread). */
    val playback: PlaybackController by lazy { PlaybackController(appContext) }
}
