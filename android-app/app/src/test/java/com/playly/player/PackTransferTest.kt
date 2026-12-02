package com.playly.player

import com.playly.player.data.transfer.PackException
import com.playly.player.data.transfer.PackManifest
import com.playly.player.data.transfer.PackReader
import com.playly.player.data.transfer.PackSink
import com.playly.player.data.transfer.PackSource
import com.playly.player.data.transfer.PackTrack
import com.playly.player.data.transfer.PackWriter
import com.playly.player.data.transfer.PlaylyPack
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackTransferTest {
    private class Src(
        override val title: String, override val artist: String?, val bytes: ByteArray,
        val lrc: String? = null, val coverBytes: ByteArray? = null,
    ) : PackSource {
        override val album: String? = "Album"
        override val durationMs = 180_000L
        override val fileName = "$title.MP3"
        override val size = bytes.size.toLong()
        override fun openStream(): InputStream = ByteArrayInputStream(bytes)
        override fun lyrics() = lrc
        override val coverExtension get() = coverBytes?.let { "jpg" }
        override fun openCover() = coverBytes?.let { ByteArrayInputStream(it) }
    }

    private class MemorySink : PackSink {
        val audio = LinkedHashMap<String, ByteArray>()
        val lyrics = HashMap<String, String>()
        val covers = HashMap<String, ByteArray>()
        override fun track(track: PackTrack, data: InputStream) { audio[track.path] = data.use { it.readBytes() } }
        override fun lyrics(track: PackTrack, text: String) { lyrics[track.path] = text }
        override fun cover(track: PackTrack, data: InputStream) { covers[track.path] = data.readBytes() }
    }

    private val a = Src("One", "Band", ByteArray(200_000) { (it % 251).toByte() }, lrc = "[00:01.00]hi", coverBytes = byteArrayOf(1, 2, 3))
    private val b = Src("Two: Remix?", null, ByteArray(1234) { 7 })

    private fun pack(vararg s: PackSource): ByteArray =
        ByteArrayOutputStream().also { PackWriter("Playly Android 2.2", { 42L }).write(it, s.toList(), "Mix", "Party") }.toByteArray()

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private fun manifestJson(version: Int = 1, path: String = "tracks/a.mp3", extra: String = "") =
        """{"format":"playly-pack","version":$version,$extra"tracks":[{"path":"$path","title":"A","size":3}]}"""

    private inline fun <reified T : Throwable> fails(block: () -> Unit): T {
        try { block() } catch (e: Throwable) { if (e is T) return e; throw AssertionError("wrong error $e", e) }
        throw AssertionError("no error")
    }

    private fun read(bytes: ByteArray, sink: PackSink = MemorySink()) = PackReader().read({ ByteArrayInputStream(bytes) }, sink)

    @Test fun roundTrip() {
        val bytes = pack(a, b)
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            assertEquals(PlaylyPack.MANIFEST, z.nextEntry.name)
            assertEquals(PlaylyPack.README, z.nextEntry.name)
            val audio = z.nextEntry
            assertEquals("tracks/001 - Band - One.mp3", audio.name)
            assertEquals(ZipEntry.STORED, audio.method)
        }
        val sink = MemorySink()
        var last = 0L to 0L
        val result = PackReader().read({ ByteArrayInputStream(bytes) }, sink, progress = { d, t -> last = d to t })
        assertEquals(2, result.extracted.size)
        assertTrue(result.missing.isEmpty())
        assertEquals("Party", result.manifest.playlist)
        assertEquals(42L, result.manifest.createdAt)
        assertArrayEquals(a.bytes, sink.audio["tracks/001 - Band - One.mp3"])
        assertArrayEquals(b.bytes, sink.audio["tracks/002 - Two_ Remix_.mp3"])
        assertEquals("[00:01.00]hi", sink.lyrics["tracks/001 - Band - One.mp3"])
        assertArrayEquals(byteArrayOf(1, 2, 3), sink.covers["tracks/001 - Band - One.mp3"])
        assertEquals(201_234L to 201_234L, last)
        val t = result.manifest.tracks[0]
        assertEquals("lyrics/001 - Band - One.lrc", t.lyricsPath)
        assertEquals("covers/001 - Band - One.jpg", t.coverPath)
        assertEquals(64, t.sha256!!.length)
        assertEquals("One.MP3", t.fileName)
    }

    @Test fun peekAndFilter() {
        val bytes = pack(a, b)
        val m = PackReader().peek { ByteArrayInputStream(bytes) }
        assertEquals("Mix", m.title)
        assertEquals(2, m.tracks.size)
        val sink = MemorySink()
        val r = PackReader().read({ ByteArrayInputStream(bytes) }, sink, include = { it.title == "One" })
        assertEquals(listOf("tracks/001 - Band - One.mp3"), sink.audio.keys.toList())
        assertEquals(1, r.extracted.size)
    }

    @Test fun manifestNotFirstAndUnknownFields() {
        val zip = zipOf("tracks/a.mp3" to "abc", PlaylyPack.MANIFEST to manifestJson(extra = "\"future\":{\"x\":1},"))
        val sink = MemorySink()
        val r = read(zip, sink)
        assertEquals(1, r.extracted.size)
        assertEquals("abc", String(sink.audio.getValue("tracks/a.mp3")))
    }

    @Test fun notAPackRejected() {
        fails<PackException.NotAPack> { read(ByteArray(500) { 9 }) }
        fails<PackException.NotAPack> { read(zipOf("song.mp3" to "abc")) }
        fails<PackException.NotAPack> { read(zipOf(PlaylyPack.MANIFEST to """{"format":"other","version":1}""")) }
        fails<PackException.NotAPack> { read(ByteArray(0)) }
    }

    @Test fun newerVersionRejected() {
        val e = fails<PackException.UnsupportedVersion> { read(zipOf(PlaylyPack.MANIFEST to manifestJson(version = 2))) }
        assertEquals(2, e.version)
    }

    @Test fun zipSlipRejected() {
        for (bad in listOf("tracks/../../evil.mp3", "/tracks/a.mp3", "tracks\\\\a.mp3", "other/a.mp3", "tracks//a.mp3")) {
            fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to manifestJson(path = bad))) }
        }
        fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to manifestJson(), "../evil.txt" to "x")) }
        assertTrue(PlaylyPack.isSafePath("tracks/001 - A - B.mp3"))
        listOf("..", "a/../b", "C:/x", "a\\b", "", "./a").forEach { assertTrue(it, !PlaylyPack.isSafePath(it)) }
    }

    @Test fun corruptDetected() {
        fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to "{not json")) }
        fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to manifestJson(), "tracks/a.mp3" to "abcdef")) }
        fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to manifestJson(), "tracks/a.mp3" to "ab")) }
        val sha = manifestJson().replace("\"size\":3", "\"size\":3,\"sha256\":\"00\"")
        fails<PackException.Corrupt> { read(zipOf(PlaylyPack.MANIFEST to sha, "tracks/a.mp3" to "abc")) }
    }

    @Test fun missingTrackReported() {
        val r = read(zipOf(PlaylyPack.MANIFEST to manifestJson()))
        assertEquals(listOf("tracks/a.mp3"), r.missing.map { it.path })
    }

    @Test fun cancelStopsWriterAndReader() {
        fails<CancellationException> { PackWriter("x").write(ByteArrayOutputStream(), listOf(a), isCancelled = { true }) }
        val bytes = pack(a)
        fails<CancellationException> { PackReader().read({ ByteArrayInputStream(bytes) }, MemorySink(), isCancelled = { true }) }
    }

    @Test fun manifestModelDecodes() {
        val m = PlaylyPack.json.decodeFromString(PackManifest.serializer(), manifestJson())
        assertEquals("A", m.tracks.single().title)
    }
}
