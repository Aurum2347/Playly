package com.playly.player

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.playly.player.core.ErrorLog
import com.playly.player.data.artwork.ArtworkImageLoader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlaylyApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        ErrorLog.init(this)
        container = AppContainer(this)
        // Covers taken from other tracks: a small index, read before the first lists draw.
        container.appScope.launch { container.covers.load() }
        // 2.1: settings and the avatar folder of removed features.
        container.appScope.launch {
            runCatching { container.settings.dropRetiredKeys() }
            runCatching { java.io.File(filesDir, "avatar").deleteRecursively() }
        }
        // 2.2 S3: the launcher shows the icon from settings (e.g. after clearing data or a failed switch).
        container.appScope.launch {
            runCatching { container.appIcons.apply(container.settings.settings.first().appIcon) }
        }
        // Scans start when the app comes to the foreground and stop observing when it leaves.
        container.scanner.start()
        // Connects to the playback session while the UI is visible.
        container.playback.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ArtworkImageLoader.create(this)
}
