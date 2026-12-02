package com.playly.player

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.session.MediaController as PlatformController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playly.player.data.db.TrackEntity
import com.playly.player.playback.PlaybackCommands
import com.playly.player.playback.PlaybackService
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2.3 S2 regression: after any seek (system controls or app), around track changes and through
 * a crossfade, the PLATFORM session must keep ACTION_SEEK_TO and a known METADATA_KEY_DURATION,
 * otherwise system players (HyperOS shade) drop the seek bar and squeeze the buttons.
 *
 * Without files it runs on generated WAVs. Manual runs: push files with run-as into
 * files/hardmedia; argument content=1 plays them through content:// (MediaStore) URIs,
 * xfade=1 turns a 6 s crossfade on.
 */
@RunWith(AndroidJUnit4::class)
class HardMediaSeekTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as PlaylyApplication).container
    private val args = InstrumentationRegistry.getArguments()
    private val dir = File(context.cacheDir, "hard-seek-test")
    private val trackIds = mutableListOf<Long>()
    private val names = mutableListOf<String>()
    private val durations = mutableListOf<Long>()
    private val inserted = mutableListOf<Uri>()
    private lateinit var controller: MediaController

    @Before
    fun setUp() = runBlocking<Unit> {
        dir.mkdirs()
        val real = File(context.filesDir, "hardmedia").listFiles()?.sortedBy { it.name }.orEmpty()
        val files = real.ifEmpty { listOf("a", "b").map { File(dir, "$it.wav").also { f -> SeekTestFiles.writeSilentWav(f, 30) } } }
        val viaContent = args.getString("content") == "1"
        val entities = files.map { file ->
            val r = MediaMetadataRetriever()
            val duration = try {
                r.setDataSource(file.path)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                r.release()
            }
            names += file.name
            durations += duration
            val uri = if (viaContent) insertIntoMediaStore(file).also { inserted += it }.toString() else file.toURI().toString()
            TrackEntity(
                uri = uri, title = "Hard ${file.nameWithoutExtension}", fileName = file.name, durationMs = duration,
                dateAdded = 0, dateModified = file.lastModified(), searchKey = "hard ${file.nameWithoutExtension}",
            )
        }
        // Rows left by an interrupted run would make insertAll skip these URIs (-1 ids).
        val dao = container.database.trackDao()
        entities.mapNotNull { dao.idForUri(it.uri) }.takeIf { it.isNotEmpty() }?.let { dao.deleteAll(it) }
        trackIds += dao.insertAll(entities)
        container.settings.setCrossfadeSeconds(if (args.getString("xfade") == "1") 6 else 0)
        controller = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .setApplicationLooper(Looper.getMainLooper())
                .buildAsync()
                .await()
                .also { it.shuffleModeEnabled = false; it.repeatMode = Player.REPEAT_MODE_OFF }
        }
    }

    @After
    fun tearDown() = runBlocking<Unit> {
        onMain { controller.stop(); controller.clearMediaItems(); delay(800); controller.release() }
        withContext(Dispatchers.IO) {
            container.database.trackDao().deleteAll(trackIds)
            container.playbackStore.write(null)
            container.settings.setCrossfadeSeconds(0)
            inserted.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
        }
        dir.deleteRecursively()
    }

    @Test
    fun seekKeepsDurationAndSeekActionOnPlatformSession() = runBlocking<Unit> {
        val failures = mutableListOf<String>()
        for (i in trackIds.indices) {
            val stats = Stats(names[i], durations[i])
            onMain {
                controller.sendCustomCommand(
                    PlaybackCommands.PLAY_TRACKS,
                    Bundle().apply {
                        putLongArray(PlaybackCommands.ARG_TRACK_IDS, trackIds.toLongArray())
                        putInt(PlaybackCommands.ARG_START_INDEX, i)
                    },
                )
            }
            val platform = waitForPlatformController()
            // Every platform state the system controls get, not sampled: a seek inside a ready
            // track must not show them STATE_BUFFERING (2.3: HyperOS dropped its seek bar on it).
            val watch = object : PlatformController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (state?.state == PlaybackState.STATE_BUFFERING && stats.step in SEEK_STEPS) stats.seekBuffering++
                }
            }
            onMain { platform.registerCallback(watch, Handler(Looper.getMainLooper())) }
            sample(platform, stats, "start", 2_000)
            val dur = durations[i].coerceAtLeast(10_000)
            stats.step = "shadeSeek"; platform.transportControls.seekTo(dur / 2)
            sample(platform, stats, "shadeSeek", 2_500)
            platform.transportControls.pause()
            sample(platform, stats, "pause", 600)
            stats.step = "pausedSeek"; platform.transportControls.seekTo(dur / 5)
            sample(platform, stats, "pausedSeek", 1_500)
            platform.transportControls.play()
            stats.step = "appSeek"; onMain { controller.seekTo(dur * 4 / 5) }
            sample(platform, stats, "appSeek", 2_500)
            if (i < trackIds.lastIndex) {
                stats.step = "transition"; platform.transportControls.seekTo(dur - 3_000)
                sample(platform, stats, "transition", 8_000)
            }
            onMain { platform.unregisterCallback(watch) }
            Log.i(TAG, stats.summary())
            if (stats.bad > 0 || stats.positionOver > 0 || stats.seekBuffering > 0) failures += stats.summary()
        }
        assertTrue("platform session lost seek/duration:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private class Stats(val name: String, val dbDuration: Long) {
        var positionOver = 0
        var maxPosition = 0L
        var samples = 0
        @Volatile var step = ""
        @Volatile var seekBuffering = 0
        var bad = 0
        var playerUnset = 0
        var notSeekable = 0
        var noSeekCommand = 0
        var platNoSeek = 0
        var platNoDuration = 0
        var minPlayerDur = Long.MAX_VALUE
        var maxPlayerDur = Long.MIN_VALUE
        val firstBad = mutableListOf<String>()
        fun summary() = "SUMMARY $name: db=$dbDuration over=$positionOver maxPos=$maxPosition n=$samples bad=$bad seekBuf=$seekBuffering pUnset=$playerUnset notSeekable=$notSeekable noCmd=$noSeekCommand " +
            "platNoSeek=$platNoSeek platNoDur=$platNoDuration pDur=$minPlayerDur..$maxPlayerDur first=$firstBad"
    }

    private suspend fun sample(platform: PlatformController, stats: Stats, step: String, millis: Long) {
        stats.step = step
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            val line = onMain {
                val d = controller.duration
                val seekable = controller.isCurrentMediaItemSeekable
                val cmd = controller.availableCommands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                val s = platform.playbackState
                val pSeek = s != null && s.actions and PlaybackState.ACTION_SEEK_TO != 0L
                val pDur = platform.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L
                stats.samples++
                val position = controller.currentPosition
                if (stats.name == names[controller.currentMediaItemIndex.coerceIn(0, names.lastIndex)]) {
                    stats.maxPosition = maxOf(stats.maxPosition, position)
                    if (d != C.TIME_UNSET && position > d + 1_500) stats.positionOver++
                }
                if (d == C.TIME_UNSET) stats.playerUnset++ else { stats.minPlayerDur = minOf(stats.minPlayerDur, d); stats.maxPlayerDur = maxOf(stats.maxPlayerDur, d) }
                if (!seekable) stats.notSeekable++
                if (!cmd) stats.noSeekCommand++
                if (!pSeek) stats.platNoSeek++
                if (pDur <= 0) stats.platNoDuration++
                // Unknowable: nothing playing yet, or a file without any length (fragmented MP4
                // without a duration box: neither the player nor the library scan knows one).
                val idle = s == null || s.state == PlaybackState.STATE_NONE || s.state == PlaybackState.STATE_STOPPED
                // By the platform's own title: around a transition the Media3 controller lags.
                val title = platform.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                val known = names.indices.firstOrNull { "Hard ${File(names[it]).nameWithoutExtension}" == title }
                    ?.let { durations[it] > 0 } ?: true
                if (!idle && known && (!pSeek || pDur <= 0)) {
                    stats.bad++
                    "$step idx=${controller.currentMediaItemIndex} st=${controller.playbackState}/${s?.state} d=$d sk=$seekable cmd=$cmd pDur=$pDur"
                } else null
            }
            if (line != null && stats.firstBad.size < 3) stats.firstBad += line
            delay(40)
        }
    }

    private fun insertIntoMediaStore(file: File): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "playly_hard_${file.name}")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PlaylyHardTest")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)!!
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        return uri
    }

    private suspend fun waitForPlatformController(): PlatformController {
        repeat(100) { platformController()?.let { return it }; delay(50) }
        error("no active platform session")
    }

    private fun platformController(): PlatformController? {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.adoptShellPermissionIdentity()
        try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            return manager.getActiveSessions(null).firstOrNull { it.packageName == context.packageName }
        } finally {
            automation.dropShellPermissionIdentity()
        }
    }

    private fun <T> onMain(block: suspend CoroutineScope.() -> T): T =
        runBlocking(Dispatchers.Main) { withTimeout(60_000) { block() } }

    private companion object {
        private val SEEK_STEPS = setOf("shadeSeek", "pausedSeek", "appSeek")
        const val TAG = "HardSeek"
    }
}
