package com.playly.player.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.playly.player.core.ErrorLog
import com.playly.player.playback.audio.LoudnessMeter
import com.playly.player.playback.audio.LoudnessRules
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Pure tag rules of the leveller, unit-tested on the JVM. */
object LevelTags {
    /**
     * Track loudness from tag [pairs] (name, value): REPLAYGAIN_TRACK_GAIN first, then
     * R128_TRACK_GAIN, then the album gains. Names are case-insensitive. Null when none parses.
     */
    fun loudness(pairs: List<Pair<String, String?>>): Double? {
        fun find(name: String) = pairs.firstOrNull { it.first.trim().equals(name, ignoreCase = true) }?.second
        LoudnessRules.parseReplayGain(find("REPLAYGAIN_TRACK_GAIN"))?.let { return LoudnessRules.loudnessFromReplayGain(it) }
        LoudnessRules.parseR128(find("R128_TRACK_GAIN"))?.let { return LoudnessRules.loudnessFromR128(it) }
        LoudnessRules.parseReplayGain(find("REPLAYGAIN_ALBUM_GAIN"))?.let { return LoudnessRules.loudnessFromReplayGain(it) }
        LoudnessRules.parseR128(find("R128_ALBUM_GAIN"))?.let { return LoudnessRules.loudnessFromR128(it) }
        return null
    }

    /** Name/value pairs of the tag kinds Media3 hands over: ID3 TXXX, Vorbis comments, MP4 "----". */
    @OptIn(UnstableApi::class)
    fun pairs(metadata: Metadata): List<Pair<String, String?>> = buildList {
        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is TextInformationFrame -> if (entry.id == "TXXX") add((entry.description ?: "") to entry.values.firstOrNull())
                is VorbisComment -> add(entry.key to entry.value)
                is InternalFrame -> add(entry.description to entry.text)
                else -> Unit
            }
        }
    }

    /** Loudness from the audio track formats of [tracks], null without a gain tag. */
    @OptIn(UnstableApi::class)
    fun loudness(tracks: Tracks): Double? {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                val metadata = group.getTrackFormat(i).metadata ?: continue
                loudness(pairs(metadata))?.let { return it }
            }
        }
        return null
    }
}

/**
 * Volume levelling between tracks (2.1 stage 8), owned by the playback service. Each item gets
 * a volume share from its ReplayGain / R128 tags, else from a one-off loudness scan of the file
 * (sampled windows decoded with MediaCodec, in the background, cached by track id). Only cuts:
 * see [LoudnessRules]. Main thread only.
 */
@OptIn(UnstableApi::class)
internal class VolumeLeveller(
    private val context: Context,
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val cache: LoudnessCache,
    /** Called when [current] changed; the service re-applies the player volume. */
    private val onChange: () -> Unit,
) {
    var enabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                // The cache file is read off the main thread once, then lookups are memory only.
                scope.launch {
                    cache.load()
                    if (enabled) evaluate(smooth = true)
                }
            } else {
                scanJob?.cancel()
                scanning = null
                rampJob?.cancel()
                current = 1f
                outgoing = 1f
                onChange()
            }
        }

    /** Volume share of the playing item. */
    var current: Float = 1f
        private set

    /** Share of the item that just ended, for the crossfade tail. */
    var outgoing: Float = 1f
        private set

    private var rampJob: Job? = null
    private var scanJob: Job? = null
    private var scanning: String? = null
    /** Whether the playing item had a gain tag; if not, the next one is scanned ahead. */
    private var tagged = true

    fun onItemTransition() {
        outgoing = current
        evaluate(smooth = false)
    }

    fun onTracksChanged() {
        // Tags arrive with the tracks; early in the track a jump is not heard, later it ramps.
        evaluate(smooth = player.currentPosition > INSTANT_WINDOW_MS)
    }

    private fun evaluate(smooth: Boolean) {
        if (!enabled) return
        // Until the cache is in memory nothing is known; the loader evaluates when it is done.
        if (!cache.isLoaded) return
        val item = player.currentMediaItem ?: return
        val tag = LevelTags.loudness(player.currentTracks)
        tagged = tag != null
        val key = item.mediaId
        val known = tag ?: cache.get(key)?.takeIf { !it.isNaN() }
        if (tag != null || cache.has(key)) {
            setTarget(LoudnessRules.volumeFor(known), smooth)
            prefetchNext()
        } else {
            // Unknown yet: plays as it is until the scan is in (its end prefetches the next item).
            scan(item)
        }
    }

    /** Untagged libraries: measure the next item while this one plays, so it starts levelled. */
    private fun prefetchNext() {
        if (tagged || scanning != null) return
        nextItem()?.let { next -> if (!cache.has(next.mediaId)) scan(next) }
    }

    private fun nextItem(): MediaItem? {
        val index = player.nextMediaItemIndex
        return if (index == C.INDEX_UNSET) null else player.getMediaItemAt(index)
    }

    private fun scan(item: MediaItem) {
        val key = item.mediaId
        val uri = item.localConfiguration?.uri ?: return
        if (scanning == key) return
        scanJob?.cancel()
        scanning = key
        scanJob = scope.launch {
            val lufs = withContext(Dispatchers.IO) {
                val measured = try {
                    LoudnessScanner.measure(context, uri)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ErrorLog.e("PlaylyLevel", "Loudness scan failed", e)
                    null
                }
                cache.put(key, measured)
                measured
            }
            scanning = null
            if (!enabled) return@launch
            // A prefetch whose item has started meanwhile applies now, like a scan of the current one.
            if (player.currentMediaItem?.mediaId == key) {
                setTarget(LoudnessRules.volumeFor(lufs), smooth = player.currentPosition > INSTANT_WINDOW_MS)
            }
            prefetchNext()
        }
    }

    private fun setTarget(volume: Float, smooth: Boolean) {
        rampJob?.cancel()
        if (!smooth || volume == current) {
            current = volume
            onChange()
            return
        }
        val from = current
        rampJob = scope.launch {
            for (step in 1..RAMP_STEPS) {
                current = from + (volume - from) * step / RAMP_STEPS
                onChange()
                delay(RAMP_MS / RAMP_STEPS)
            }
        }
    }

    fun release() {
        scanJob?.cancel()
        rampJob?.cancel()
    }

    private companion object {
        const val INSTANT_WINDOW_MS = 1_500L
        const val RAMP_MS = 1_500L
        const val RAMP_STEPS = 15
    }
}

/** Decodes sampled windows of a file and measures them with [LoudnessMeter]. Blocking; call off the main thread. */
internal object LoudnessScanner {
    /** Tracks longer than this are measured in [WINDOWS] windows of [WINDOW_US], not whole. */
    private const val SAMPLE_ABOVE_US = 90_000_000L
    private const val WINDOWS = 8
    private const val WINDOW_US = 8_000_000L
    private const val TIMEOUT_US = 10_000L

    suspend fun measure(context: Context, uri: Uri): Double? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(trackIndex)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val pcm = Pcm(
                format.intOr(MediaFormat.KEY_SAMPLE_RATE, 44_100),
                format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 2),
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val windows = if (durationUs > SAMPLE_ABOVE_US) {
                val span = durationUs * 9 / 10
                (0 until WINDOWS).map { i -> durationUs / 20 + span * i / WINDOWS }
            } else {
                listOf(0L)
            }
            for ((n, start) in windows.withIndex()) {
                coroutineContext.ensureActive()
                if (n > 0 || start > 0) {
                    extractor.seekTo(start, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    decoder.flush()
                    pcm.meter?.gap()
                }
                val end = if (windows.size == 1) Long.MAX_VALUE else start + WINDOW_US
                decodeWindow(extractor, decoder, end, pcm)
            }
            return pcm.meter?.takeIf { it.blockCount > 0 }?.result()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private class Pcm(var rate: Int, var channels: Int, var encoding: Int) {
        var meter: LoudnessMeter? = null
        var buf = FloatArray(0)
    }

    private suspend fun decodeWindow(extractor: MediaExtractor, decoder: MediaCodec, endUs: Long, pcm: Pcm) {
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var guard = 0
        while (guard++ < 200_000) {
            if (guard % 64 == 0) coroutineContext.ensureActive()
            if (!inputDone) {
                val inIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (inIndex >= 0) {
                    val input = decoder.getInputBuffer(inIndex)
                    val size = if (input == null) -1 else extractor.readSampleData(input, 0)
                    val time = extractor.sampleTime
                    if (size < 0 || time < 0 || time > endUs) {
                        decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIndex, 0, size, time, 0)
                        extractor.advance()
                    }
                }
            }
            val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val out = decoder.outputFormat
                    pcm.rate = out.intOr(MediaFormat.KEY_SAMPLE_RATE, pcm.rate)
                    pcm.channels = out.intOr(MediaFormat.KEY_CHANNEL_COUNT, pcm.channels)
                    pcm.encoding = out.intOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    pcm.meter = null
                }
                outIndex >= 0 -> {
                    val output = decoder.getOutputBuffer(outIndex)
                    if (output != null && info.size > 0) {
                        output.position(info.offset)
                        output.limit(info.offset + info.size)
                        feed(output.slice().order(ByteOrder.nativeOrder()), pcm)
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun feed(bytes: java.nio.ByteBuffer, pcm: Pcm) {
        val channels = pcm.channels.coerceAtLeast(1)
        val meter = pcm.meter ?: LoudnessMeter(pcm.rate.coerceAtLeast(8_000), channels).also { pcm.meter = it }
        val samples = when (pcm.encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> bytes.remaining() / 4
            AudioFormat.ENCODING_PCM_16BIT -> bytes.remaining() / 2
            else -> return // 24/32-bit integer output is rare from decoders; skip rather than guess.
        }
        val frames = samples / channels
        if (frames <= 0) return
        if (pcm.buf.size < frames * channels) pcm.buf = FloatArray(frames * channels)
        val buf = pcm.buf
        if (pcm.encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val floats = bytes.asFloatBuffer()
            for (i in 0 until frames * channels) buf[i] = floats.get(i)
        } else {
            val shorts = bytes.asShortBuffer()
            for (i in 0 until frames * channels) buf[i] = shorts.get(i) / 32768f
        }
        meter.feed(buf, frames)
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback
}
