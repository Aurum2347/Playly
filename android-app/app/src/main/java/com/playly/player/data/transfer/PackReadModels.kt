package com.playly.player.data.transfer

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException

/** Why a file could not be read as a pack. All are [IOException]s. */
sealed class PackException(message: String) : IOException(message) {
    /** Not a zip, or a zip without a Playly manifest. */
    class NotAPack : PackException("not a Playly pack")

    /** Made by a newer Playly; the user should update the app. */
    class UnsupportedVersion(val version: Int) : PackException("pack version $version is not supported")

    /** A Playly pack that is damaged or unsafe (bad manifest, zip-slip path, size/checksum mismatch). */
    class Corrupt(reason: String) : PackException("corrupt pack: $reason")
}

/** Where the reader puts what it extracts. Streams must not be kept after the call returns. */
interface PackSink {
    /** Copies the audio; [data] holds exactly `track.size` bytes and ignores close(). */
    fun track(track: PackTrack, data: InputStream)

    /** Lyrics of a track already passed to [track]. */
    fun lyrics(track: PackTrack, text: String) {}

    /** Cover of a track already passed to [track]. */
    fun cover(track: PackTrack, data: InputStream) {}
}

data class PackLimits(
    val maxManifestBytes: Int = 8 * 1024 * 1024,
    val maxTracks: Int = 10_000,
    val maxTrackBytes: Long = 2L * 1024 * 1024 * 1024,
    val maxLyricsBytes: Int = 1024 * 1024,
    val maxCoverBytes: Long = PackWriter.MAX_COVER.toLong(),
)

/** [missing] are wanted tracks the zip did not contain. */
data class PackReadResult(
    val manifest: PackManifest,
    val extracted: List<PackTrack>,
    val missing: List<PackTrack>,
)

/**
 * Passes at most [limit] bytes of [input] through, counting them, feeding [digest] and
 * [onBytes], checking [isCancelled]. More than [limit] bytes is [PackException.Corrupt].
 */
internal class CountingInput(
    input: InputStream,
    private val limit: Long,
    private val digest: MessageDigest?,
    private val isCancelled: () -> Boolean,
    private val onBytes: (Int) -> Unit,
) : FilterInputStream(input) {
    var count = 0L
        private set

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (isCancelled()) throw CancellationException("unpack cancelled")
        val n = `in`.read(b, off, len)
        if (n <= 0) return n
        count += n
        if (count > limit) throw PackException.Corrupt("entry larger than declared")
        digest?.update(b, off, n)
        onBytes(n)
        return n
    }

    override fun skip(n: Long): Long {
        val buf = ByteArray(8192)
        var left = n
        while (left > 0) {
            val r = read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (r < 0) break
            left -= r
        }
        return n - left
    }

    override fun markSupported() = false

    /** The zip stream stays open for the next entry. */
    override fun close() {}

    fun drain() {
        while (skip(Long.MAX_VALUE) > 0) Unit
    }
}

/** Reads up to [max] bytes; null when there are more. */
internal fun InputStream.readAtMost(max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = read(buf)
        if (n < 0) return out.toByteArray()
        out.write(buf, 0, n)
        if (out.size() > max) return null
    }
}
