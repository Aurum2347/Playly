package com.playly.player.data.library

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.net.toUri
import com.playly.player.data.db.PlaylyDatabase
import com.playly.player.data.db.TrackEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** What the decoder side says about a file (stage 2.1/8 track details). Any part may be unknown. */
data class AudioFacts(
    /** MIME type of the audio stream, e.g. "audio/flac". */
    val codecMime: String? = null,
    val bitrateBps: Int? = null,
    /** True when [bitrateBps] is size / duration, not read from the file. */
    val bitrateEstimated: Boolean = false,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitsPerSample: Int? = null,
)

/** Listening facts for one track, from listening_days. */
data class TrackStats(val plays: Int = 0, val listenedMs: Long = 0, val lastDay: Long? = null)

data class TrackFacts(val audio: AudioFacts?, val stats: TrackStats)

/** Pure rules of the details sheet, unit-tested without a device. */
object TrackDetailsRules {
    private val CODECS = mapOf(
        "audio/mpeg" to "MP3",
        "audio/mpeg-l2" to "MP2",
        "audio/flac" to "FLAC",
        "audio/mp4a-latm" to "AAC",
        "audio/aac" to "AAC",
        "audio/alac" to "ALAC",
        "audio/opus" to "Opus",
        "audio/vorbis" to "Vorbis",
        "audio/raw" to "PCM",
        "audio/ac3" to "AC-3",
        "audio/eac3" to "E-AC-3",
        "audio/3gpp" to "AMR-NB",
        "audio/amr-wb" to "AMR-WB",
        "audio/x-ms-wma" to "WMA",
        "audio/g711-alaw" to "A-law",
        "audio/g711-mlaw" to "µ-law",
    )

    /** "FLAC", "AAC"…: a known name for the codec MIME type, else its subtype in capitals. */
    fun codecName(mime: String?): String? {
        val m = mime?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return CODECS[m] ?: m.substringAfter('/').removePrefix("x-").uppercase().takeIf { it.isNotEmpty() }
    }

    /** Average bitrate from file size and length; null when either is unknown. */
    fun estimateBitrate(sizeBytes: Long, durationMs: Long): Int? {
        if (sizeBytes <= 0 || durationMs <= 0) return null
        return (sizeBytes * 8_000.0 / durationMs).toInt().takeIf { it > 0 }
    }

    /** The bitrate to show: the file's own if sane, else an estimate (flagged). */
    fun bitrate(readBps: Int?, sizeBytes: Long, durationMs: Long): Pair<Int, Boolean>? {
        if (readBps != null && readBps in 1..MAX_SANE_BPS) return readBps to false
        return estimateBitrate(sizeBytes, durationMs)?.let { it to true }
    }

    /** Whole kbit/s, rounded half up (320 000 -> 320, 128 500 -> 129). */
    fun kbps(bps: Int): Int = ((bps + 500L) / 1000).toInt()

    /** 44100 -> "44.1" / "44,1", 48000 -> "48": kHz with at most one decimal, the locale's separator. */
    fun khz(hz: Int, locale: Locale): String =
        DecimalFormat("0.#", DecimalFormatSymbols.getInstance(locale)).format(hz / 1000.0)

    /** No real stream is above 50 Mbit/s; bigger numbers are a broken header. */
    const val MAX_SANE_BPS = 50_000_000
}

/**
 * Reads format facts from the file (MediaExtractor + MediaMetadataRetriever) and the track's
 * listening numbers, always off the main thread. Never throws: what it cannot read stays null.
 */
class TrackInspector(
    private val context: Context,
    private val database: PlaylyDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun facts(track: TrackEntity): TrackFacts = withContext(io) {
        val stats = runCatching { database.playHistoryDao().trackStats(track.id) }.getOrNull()
        val audio = if (track.isAvailable) runCatching { probe(track) }.getOrNull() else null
        TrackFacts(
            audio,
            TrackStats(stats?.plays ?: 0, stats?.millis ?: 0, stats?.lastDay),
        )
    }

    private fun probe(track: TrackEntity): AudioFacts {
        val uri = track.uri.toUri()
        var facts = AudioFacts()
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/")) continue
                facts = AudioFacts(
                    codecMime = mime,
                    bitrateBps = format.intOrNull(MediaFormat.KEY_BIT_RATE),
                    sampleRateHz = format.intOrNull(MediaFormat.KEY_SAMPLE_RATE),
                    channels = format.intOrNull(MediaFormat.KEY_CHANNEL_COUNT),
                    bitsPerSample = format.intOrNull("bits-per-sample"),
                )
                break
            }
        } catch (_: Exception) {
            // Unreadable container: the retriever below may still know something.
        } finally {
            extractor.release()
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            var rate: Int? = null
            var bits: Int? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                bits = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
            }
            facts = facts.copy(
                codecMime = facts.codecMime ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                bitrateBps = facts.bitrateBps ?: bitrate,
                sampleRateHz = facts.sampleRateHz ?: rate,
                bitsPerSample = facts.bitsPerSample ?: bits?.takeIf { it > 0 },
            )
        } catch (_: Exception) {
            // Keep what the extractor found.
        } finally {
            runCatching { retriever.release() }
        }
        val shown = TrackDetailsRules.bitrate(facts.bitrateBps, track.sizeBytes, track.durationMs)
        return facts.copy(bitrateBps = shown?.first, bitrateEstimated = shown?.second ?: false)
    }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull()?.takeIf { it > 0 } else null
}
