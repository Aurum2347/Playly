package com.playly.player

import com.playly.player.data.library.importing.MoveFileSystem
import com.playly.player.data.library.importing.MoveStep
import com.playly.player.data.transfer.PackImportSink
import com.playly.player.data.transfer.PackReader
import com.playly.player.data.transfer.PackSource
import com.playly.player.data.transfer.PackWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 2.2 S2c: the import sink writes into a folder and takes it all back on failure. */
class PackImportSinkTest {
    private class Src(override val title: String, val bytes: ByteArray, val lrc: String? = null, val name: String = "$title.mp3") : PackSource {
        override val artist: String? = "Band"
        override val album: String? = null
        override val durationMs = 1_000L
        override val fileName get() = name
        override val size = bytes.size.toLong()
        override fun openStream(): InputStream = ByteArrayInputStream(bytes)
        override fun lyrics() = lrc
        override val coverExtension: String? get() = null
        override fun openCover(): InputStream? = null
    }

    /** A folder in memory: uri = "mem:" + name. */
    private class MemoryFolder(vararg existing: String) : MoveFileSystem {
        val files = LinkedHashMap<String, ByteArrayOutputStream>()
        val names = existing.toList()
        override fun tryMove(step: MoveStep) = false
        override fun createTarget(name: String, mimeType: String?): String = "mem:$name".also { files[it] = ByteArrayOutputStream() }
        override fun copy(source: String, target: String, cancelled: () -> Boolean, onBytes: (Long) -> Unit) = 0L
        override fun sizeOf(uri: String): Long? = files[uri]?.size()?.toLong()
        override fun delete(uri: String) = files.remove(uri) != null
    }

    private fun pack(vararg s: PackSource) =
        ByteArrayOutputStream().also { PackWriter("Playly test", { 1L }).write(it, s.toList(), null, null) }.toByteArray()

    private val one = Src("One", ByteArray(5000) { (it % 13).toByte() }, lrc = "[00:01.00]la")
    private val two = Src("Two", ByteArray(300) { 3 }, name = "One.mp3")

    @Test fun copiesWithFreeNamesAndLyrics() {
        val folder = MemoryFolder("One.mp3")
        val sink = PackImportSink(folder, { folder.files.getValue(it) }, folder.names)
        PackReader().read({ ByteArrayInputStream(pack(one, two)) }, sink)
        assertEquals(setOf("mem:One (2).mp3", "mem:One (2).lrc", "mem:One (3).mp3"), folder.files.keys)
        assertArrayEquals(one.bytes, folder.files.getValue("mem:One (2).mp3").toByteArray())
        assertEquals("[00:01.00]la", folder.files.getValue("mem:One (2).lrc").toString(Charsets.UTF_8))
        assertEquals(listOf("mem:One (2).mp3", "mem:One (3).mp3"), sink.audio.values.toList())
        assertEquals(0, sink.rollback())
        assertTrue(folder.files.isEmpty())
    }

    @Test fun cancelLeavesNothingAfterRollback() {
        val folder = MemoryFolder()
        val sink = PackImportSink(folder, { folder.files.getValue(it) }, folder.names)
        var reads = 0
        try {
            PackReader().read({ ByteArrayInputStream(pack(one, two)) }, sink, isCancelled = { ++reads > 1 })
            fail("not cancelled")
        } catch (_: CancellationException) {
        }
        assertTrue(folder.files.isNotEmpty())
        sink.rollback()
        assertTrue(folder.files.isEmpty())
    }

    @Test fun damagedPackRollsBack() {
        val bytes = pack(one)
        // Flip a byte inside the stored audio: the checksum check fails after the copy.
        val marker = ByteArray(13) { it.toByte() }
        val at = (0..bytes.size - 13).first { i -> (0 until 13).all { bytes[i + it] == marker[it] } } + 100
        val damaged = bytes.copyOf().also { b -> b[at] = (b[at] + 1).toByte() }
        val folder = MemoryFolder()
        val sink = PackImportSink(folder, { folder.files.getValue(it) }, folder.names)
        try {
            PackReader().read({ ByteArrayInputStream(damaged) }, sink)
            fail("damage not noticed")
        } catch (_: java.io.IOException) {
        }
        sink.rollback()
        assertTrue(folder.files.isEmpty())
    }
}
