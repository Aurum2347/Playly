package com.playly.player

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController as PlatformController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.util.Log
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
import java.io.RandomAccessFile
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
 * A seek from the system media controls (notification / shade) goes through the platform
 * MediaSession, not a Media3 controller. Afterwards the controls must keep their seek bar
 * (ACTION_SEEK_TO + a known duration) and working previous / next.
 */
@RunWith(AndroidJUnit4::class)
class NotificationSeekTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as PlaylyApplication).container
    private val dir = File(context.cacheDir, "notif-seek-test")
    private val trackIds = mutableListOf<Long>()
    private lateinit var controller: MediaController

    @Before
    fun setUp() = runBlocking<Unit> {
        dir.mkdirs()
        // Manual runs may provide real files (pushed with run-as into files/seekmedia).
        val real = File(context.filesDir, "seekmedia").listFiles()?.sortedBy { it.name }.orEmpty()
        val files = real.ifEmpty { listOf("a", "b", "c").map { File(dir, "$it.wav").also { f -> writeSilentWav(f, seconds = 40) } } }
        val entities = files.map { file ->
            TrackEntity(
                uri = file.toURI().toString(),
                title = "Seek test ${file.nameWithoutExtension}",
                fileName = file.name,
                durationMs = if (real.isEmpty()) 40_000 else 120_000,
                dateAdded = 0,
                dateModified = file.lastModified(),
                searchKey = "seek test ${file.nameWithoutExtension}",
            )
        }
        // Rows left by an interrupted run would make insertAll skip these URIs (-1 ids).
        val dao = container.database.trackDao()
        entities.mapNotNull { dao.idForUri(it.uri) }.takeIf { it.isNotEmpty() }?.let { dao.deleteAll(it) }
        trackIds += dao.insertAll(entities)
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
        onMain {
            controller.stop()
            controller.clearMediaItems()
            delay(1_000)
            controller.release()
        }
        withContext(Dispatchers.IO) {
            container.database.trackDao().deleteAll(trackIds)
            container.playbackStore.write(null)
        }
        dir.deleteRecursively()
    }

    @Test
    fun seekFromSystemControlsKeepsSeekBarAndButtons() = runBlocking<Unit> {
        onMain {
            controller.sendCustomCommand(
                PlaybackCommands.PLAY_TRACKS,
                Bundle().apply {
                    putLongArray(PlaybackCommands.ARG_TRACK_IDS, trackIds.toLongArray())
                    putInt(PlaybackCommands.ARG_START_INDEX, 1)
                },
            )
            waitUntil { controller.isPlaying }
            delay(1_500)
        }
        val platform = platformController()
        log("before", platform)
        platform.transportControls.seekTo(20_000)
        onMain { waitUntil { controller.currentPosition >= 20_000 }; delay(2_500) }
        log("after seek", platform)
        // A second seek while paused, as people do in the shade.
        platform.transportControls.pause()
        onMain { waitUntil { !controller.isPlaying }; delay(800) }
        platform.transportControls.seekTo(10_000)
        onMain { delay(2_500) }
        log("after paused seek", platform)
        checkControls(platform)
        platform.transportControls.skipToNext()
        onMain { delay(2_000) }
        log("after next", platform)
        onMain { assertTrue("next works after the seek", controller.currentMediaItemIndex == 2) }
    }

    /** Manual: plays for a while so the real shade can be driven over adb (argument hold=1). */
    @Test
    fun holdPlayingForShadeCheck() = runBlocking<Unit> {
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("hold") != "1") return@runBlocking
        container.settings.setCrossfadeSeconds(if (args.getString("xfade") == "1") 6 else 0)
        container.settings.setLevelVolume(args.getString("level") == "1")
        onMain {
            controller.sendCustomCommand(
                PlaybackCommands.PLAY_TRACKS,
                Bundle().apply {
                    putLongArray(PlaybackCommands.ARG_TRACK_IDS, trackIds.toLongArray())
                    putInt(PlaybackCommands.ARG_START_INDEX, 0)
                },
            )
            waitUntil { controller.isPlaying }
        }
        // No UiAutomation here: uiautomator dump over adb needs it free.
        repeat(40) {
            onMain { Log.i("NotifSeek", "hold $it: index=${controller.currentMediaItemIndex} pos=${controller.currentPosition} playing=${controller.isPlaying} dur=${controller.duration}") }
            delay(5_000)
        }
    }

    private fun checkControls(platform: PlatformController) {
        val state = platform.playbackState!!
        val duration = platform.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1
        assertTrue("state ${state.state} not an error", state.state != PlaybackState.STATE_ERROR && state.state != PlaybackState.STATE_NONE)
        assertTrue("seek action", state.actions and PlaybackState.ACTION_SEEK_TO != 0L)
        assertTrue("next action", state.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L)
        assertTrue("previous action", state.actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L)
        assertTrue("duration $duration known", duration > 0)
    }

    private fun log(step: String, platform: PlatformController) {
        val s = platform.playbackState
        val d = platform.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val custom = s?.customActions?.joinToString { it.action }
        Log.i("NotifSeek", "$step: state=${s?.state} pos=${s?.position} actions=${s?.actions} dur=$d custom=[$custom] err=${s?.errorMessage}")
    }

    private fun platformController(): PlatformController {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.adoptShellPermissionIdentity()
        try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            return manager.getActiveSessions(null).first { it.packageName == context.packageName }
        } finally {
            automation.dropShellPermissionIdentity()
        }
    }

    private fun <T> onMain(block: suspend CoroutineScope.() -> T): T =
        runBlocking(Dispatchers.Main) { withTimeout(250_000) { block() } }

    private suspend fun waitUntil(condition: () -> Boolean) {
        while (!condition()) delay(50)
    }

    private fun writeSilentWav(file: File, seconds: Int) {
        val rate = 8_000
        val dataSize = rate * 2 * seconds
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            fun int(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun short(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            out.writeBytes("RIFF"); int(36 + dataSize); out.writeBytes("WAVE")
            out.writeBytes("fmt "); int(16); short(1); short(1); int(rate); int(rate * 2); short(2); short(16)
            out.writeBytes("data"); int(dataSize)
            out.write(ByteArray(dataSize))
        }
    }
}
