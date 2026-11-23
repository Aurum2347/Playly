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
    val scanner: LibraryScanner by lazy { LibraryScanner(appContext, database, settings, appScope) }
    val library: LibraryRepository by lazy {
        LibraryRepository(appContext.contentResolver, database, settings, scanner)
    }

    val playlists: PlaylistRepository by lazy { PlaylistRepository(appContext.contentResolver, database) }

    /** Favourite tracks (stage 8.1). */
    val favorites: FavoritesRepository by lazy { FavoritesRepository(database) }
    val lyrics: LyricsRepository by lazy { LyricsRepository(appContext, library) }

    /** Tag editing, file deletion and duplicate search (stage 8.4). */
    val tags: TagRepository by lazy { TagRepository(appContext, library) }
    val trackFiles: TrackFiles by lazy { TrackFiles(appContext.contentResolver, library) }
    val duplicates: DuplicateFinder by lazy { DuplicateFinder(library, trackFiles) }

    /** Size and clearing of the cover cache (stage 9.2). */
    val coverCache: CoverCache by lazy { CoverCache(appContext) }

    /** Covers taken from other tracks, for tracks and playlists. */
    val covers: CoverStore by lazy { CoverStore(appContext) }

    /** Backups and M3U playlist files (stage 9.2). */
    val backup: BackupRepository by lazy {
        BackupRepository(appContext.contentResolver, database, settings, playlists, favorites, BuildConfig.VERSION_NAME)
    }

    /** Albums, artists, genres and folders, grouped once and shared by every screen. */
    val browser: LibraryBrowser by lazy { LibraryBrowser(database.trackDao(), appScope) }

    /** Saved queue and position; written by the playback service, outside of Room on purpose (one atomic file). */
    val playbackStore: PlaybackStateStore by lazy { PlaybackStateStore(appContext.filesDir) }

    /** Snackbar messages that must outlive the screen that sent them. */
    val messages: UiMessageBus by lazy { UiMessageBus() }

    /** The UI's view of the playback session (main thread). */
    val playback: PlaybackController by lazy { PlaybackController(appContext) }
}
