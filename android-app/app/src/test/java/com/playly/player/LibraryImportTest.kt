package com.playly.player

import com.playly.player.data.library.importing.DocumentIds
import com.playly.player.data.library.importing.MoveCancelledException
import com.playly.player.data.library.importing.MoveError
import com.playly.player.data.library.importing.MoveFileSystem
import com.playly.player.data.library.importing.MovePlan
import com.playly.player.data.library.importing.MoveProgress
import com.playly.player.data.library.importing.MoveStep
import com.playly.player.data.library.importing.PickedFile
import com.playly.player.data.library.importing.TrackMover
import com.playly.player.data.library.importing.UniqueNames
import com.playly.player.ui.importing.ImportFailure
import com.playly.player.ui.importing.ImportFailureReason
import com.playly.player.ui.importing.ImportMode
import com.playly.player.ui.importing.ImportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** 2.1 fix stage 2: "Add tracks" — names, the move plan, the mover with errors and cancellation. */
class LibraryImportTest {

    // --- Names -----------------------------------------------------------------------------

    @Test
    fun `free name is kept`() {
        assertEquals("Song.mp3", UniqueNames.pick("Song.mp3", setOf("other.mp3")))
    }

    @Test
    fun `taken name gets a number before the extension`() {
        assertEquals("Song (2).mp3", UniqueNames.pick("Song.mp3", setOf("song.mp3")))
        assertEquals("Song (3).mp3", UniqueNames.pick("Song.mp3", setOf("song.mp3", "song (2).mp3")))
    }

    @Test
    fun `numbered name continues its own count`() {
        assertEquals("Song (3).mp3", UniqueNames.pick("Song (2).mp3", setOf("song (2).mp3")))
    }

    @Test
    fun `names without extension and dot files`() {
        assertEquals("README (2)", UniqueNames.pick("README", setOf("readme")))
        assertEquals(".hidden (2)", UniqueNames.pick(".hidden", setOf(".hidden")))
        assertEquals("a.b (2).flac", UniqueNames.pick("a.b.flac", setOf("a.b.flac")))
    }

    @Test
    fun `unsafe characters are replaced and blank names get a fallback`() {
        assertEquals("AC_DC - Song.mp3", UniqueNames.clean("AC/DC - Song.mp3"))
        assertEquals("track", UniqueNames.clean("   "))
    }

    // --- Plan ------------------------------------------------------------------------------

    @Test
    fun `plan renames clashes with the folder and between picked files`() {
        val plan = MovePlan.build(
            listOf(file("u1", "a.mp3"), file("u2", "A.mp3"), file("u3", "b.mp3")),
            existingNames = listOf("b.mp3"),
        )
        assertEquals(listOf("a.mp3", "A (2).mp3", "b (2).mp3"), plan.steps.map { it.targetName })
        assertEquals(listOf(false, true, true), plan.steps.map { it.renamed })
    }

    @Test
    fun `plan moves a file picked twice once and skips files already in the folder`() {
        val plan = MovePlan.build(
            listOf(file("u1", "a.mp3"), file("u1", "a.mp3"), file("inside", "c.mp3")),
            existingNames = emptyList(),
            isInsideTarget = { it.uri == "inside" },
        )
        assertEquals(listOf("u1"), plan.steps.map { it.source.uri })
        assertEquals(listOf("inside"), plan.alreadyThere.map { it.uri })
    }

    // --- Mover -----------------------------------------------------------------------------

    @Test
    fun `provider move is used when the name is free`() {
        val fs = FakeFs(movable = true)
        fs.files["u1"] = ByteArray(10)
        val report = TrackMover.run(MovePlan.build(listOf(file("u1", "a.mp3", 10)), emptyList()), fs, { false })
        assertEquals(listOf("a.mp3"), report.moved)
        assertEquals(0, fs.copies)
    }

    @Test
    fun `renamed file is copied, checked, then the original deleted`() {
        val fs = FakeFs(movable = true)
        fs.files["u1"] = ByteArray(10)
        val report = TrackMover.run(MovePlan.build(listOf(file("u1", "a.mp3", 10)), listOf("a.mp3")), fs, { false })
        assertEquals(listOf("a (2).mp3"), report.moved)
        assertEquals(1, fs.copies)
        assertFalse("u1" in fs.files)
        assertEquals(10, fs.files["target/a (2).mp3"]?.size)
    }

    @Test
    fun `size mismatch removes the copy and keeps the original`() {
        val fs = FakeFs(truncate = true)
        fs.files["u1"] = ByteArray(10)
        val report = TrackMover.run(MovePlan.build(listOf(file("u1", "a.mp3", 10)), emptyList()), fs, { false })
        assertEquals(listOf("a.mp3" to MoveError.SizeMismatch), report.failed)
        assertTrue("u1" in fs.files)
        assertFalse(fs.files.keys.any { it.startsWith("target/") })
    }

    @Test
    fun `original that cannot be deleted is reported as kept`() {
        val fs = FakeFs(undeletable = setOf("u1"))
        fs.files["u1"] = ByteArray(10)
        val report = TrackMover.run(MovePlan.build(listOf(file("u1", "a.mp3", 10)), emptyList()), fs, { false })
        assertEquals(listOf("a.mp3"), report.keptOriginal)
        assertTrue(report.moved.isEmpty())
        assertTrue("u1" in fs.files && "target/a.mp3" in fs.files)
    }

    @Test
    fun `errors are per file and the rest goes on`() {
        val fs = FakeFs(failRead = setOf("bad"), denied = setOf("locked"))
        fs.files["bad"] = ByteArray(10)
        fs.files["locked"] = ByteArray(10)
        fs.files["good"] = ByteArray(10)
        val plan = MovePlan.build(listOf(file("bad", "1.mp3", 10), file("locked", "2.mp3", 10), file("good", "3.mp3", 10)), emptyList())
        val report = TrackMover.run(plan, fs, { false })
        assertEquals(listOf("1.mp3" to MoveError.CopyFailed, "2.mp3" to MoveError.NoAccess), report.failed)
        assertEquals(listOf("3.mp3"), report.moved)
        assertEquals(setOf("bad", "locked", "target/3.mp3"), fs.files.keys)
    }

    @Test
    fun `folder that refuses new files fails each file`() {
        val fs = FakeFs(canCreate = false)
        fs.files["u1"] = ByteArray(10)
        val report = TrackMover.run(MovePlan.build(listOf(file("u1", "a.mp3", 10)), emptyList()), fs, { false })
        assertEquals(listOf("a.mp3" to MoveError.CreateFailed), report.failed)
        assertTrue("u1" in fs.files)
    }

    @Test
    fun `cancel during a copy deletes that copy and keeps its original`() {
        var cancel = false
        val fs = FakeFs(onChunk = { source, written -> if (source == "u2" && written >= 8) cancel = true })
        fs.files["u1"] = ByteArray(10)
        fs.files["u2"] = ByteArray(20)
        fs.files["u3"] = ByteArray(10)
        val plan = MovePlan.build(listOf(file("u1", "1.mp3", 10), file("u2", "2.mp3", 20), file("u3", "3.mp3", 10)), emptyList())
        val report = TrackMover.run(plan, fs, { cancel })
        assertTrue(report.cancelled)
        assertEquals(listOf("1.mp3"), report.moved.take(1))
        // The first file finished before the flag; the second was cancelled mid-copy.
        assertTrue("u2" in fs.files)
        assertFalse("target/2.mp3" in fs.files)
        assertTrue("u3" in fs.files)
        assertEquals(2, report.notStarted)
    }

    @Test
    fun `cancel as the next file starts leaves its original untouched`() {
        var cancel = false
        val fs = FakeFs()
        fs.files["u1"] = ByteArray(4)
        fs.files["u2"] = ByteArray(4)
        val plan = MovePlan.build(listOf(file("u1", "1.mp3", 4), file("u2", "2.mp3", 4)), emptyList())
        val report = TrackMover.run(plan, fs, { cancel }) { if (it.index == 1) cancel = true }
        assertEquals(listOf("1.mp3"), report.moved)
        assertTrue(report.cancelled)
        assertEquals(1, report.notStarted)
        assertTrue("u2" in fs.files)
        assertFalse("target/2.mp3" in fs.files)
    }

    @Test
    fun `progress grows to the end`() {
        val fs = FakeFs()
        fs.files["u1"] = ByteArray(16)
        fs.files["u2"] = ByteArray(16)
        val seen = ArrayList<MoveProgress>()
        TrackMover.run(MovePlan.build(listOf(file("u1", "1.mp3", 16), file("u2", "2.mp3", 16)), emptyList()), fs, { false }) { seen += it }
        val fractions = seen.map { it.fraction }
        assertEquals(fractions.sorted(), fractions)
        assertEquals(1f, fractions.last(), 0.0001f)
        assertEquals(listOf(0, 1), seen.map { it.index }.distinct())
    }

    // --- Document ids ------------------------------------------------------------------------

    @Test
    fun `document parents of the external storage provider`() {
        assertEquals("primary:Music", DocumentIds.parentOf("primary:Music/a.mp3"))
        assertEquals("primary:", DocumentIds.parentOf("primary:a.mp3"))
        assertNull(DocumentIds.parentOf("primary:"))
        assertNull(DocumentIds.parentOf("12345"))
    }

    @Test
    fun `document inside a folder`() {
        assertTrue(DocumentIds.isWithin("primary:Music/Rock/a.mp3", "primary:Music"))
        assertTrue(DocumentIds.isWithin("primary:Music", "primary:Music"))
        assertTrue(DocumentIds.isWithin("primary:Download/a.mp3", "primary:"))
        assertFalse(DocumentIds.isWithin("primary:Musical/a.mp3", "primary:Music"))
    }

    // --- Result --------------------------------------------------------------------------

    @Test
    fun `only a full success closes by itself`() {
        assertTrue(ImportResult(ImportMode.Move, done = 2, folderName = "Music").clean)
        assertFalse(ImportResult(ImportMode.Move, done = 1, cancelled = true).clean)
        assertFalse(ImportResult(ImportMode.Add, done = 1, failures = listOf(ImportFailure("x", ImportFailureReason.Unreadable))).clean)
        assertFalse(ImportResult(ImportMode.Move, done = 0, keptOriginal = listOf("a.mp3")).clean)
    }

    @Test
    fun `summary has a line per outcome and never none`() {
        assertEquals(1, ImportResult(ImportMode.Add, done = 0).summary().size)
        val lines = ImportResult(
            ImportMode.Move, done = 2, already = 1, cancelled = true, notStarted = 3,
            failures = listOf(ImportFailure("x", ImportFailureReason.CopyFailed)), folderName = "Music",
        ).summary()
        assertEquals(4, lines.size)
        assertEquals(listOf(2, "Music"), lines.first().args)
    }

    private fun file(uri: String, name: String, size: Long = -1) = PickedFile(uri, name, size)

    /** Files are byte arrays by URI; the target folder's files are "target/<name>". */
    private class FakeFs(
        val movable: Boolean = false,
        val truncate: Boolean = false,
        val canCreate: Boolean = true,
        val undeletable: Set<String> = emptySet(),
        val failRead: Set<String> = emptySet(),
        val denied: Set<String> = emptySet(),
        val onChunk: (source: String, written: Long) -> Unit = { _, _ -> },
    ) : MoveFileSystem {
        val files = LinkedHashMap<String, ByteArray>()
        var copies = 0

        override fun tryMove(step: MoveStep): Boolean {
            if (!movable) return false
            val bytes = files.remove(step.source.uri) ?: return false
            files["target/${step.targetName}"] = bytes
            return true
        }

        override fun createTarget(name: String, mimeType: String?): String? {
            if (!canCreate) return null
            val key = "target/$name"
            files[key] = ByteArray(0)
            return key
        }

        override fun copy(source: String, target: String, cancelled: () -> Boolean, onBytes: (Long) -> Unit): Long {
            copies++
            if (source in denied) throw SecurityException("denied")
            if (source in failRead) throw IOException("read failed")
            val bytes = files.getValue(source)
            var written = 0L
            val out = java.io.ByteArrayOutputStream()
            for (chunk in bytes.toList().chunked(4)) {
                if (cancelled()) throw MoveCancelledException()
                out.write(chunk.toByteArray())
                written += chunk.size
                files[target] = out.toByteArray()
                onBytes(written)
                onChunk(source, written)
            }
            if (cancelled()) throw MoveCancelledException()
            if (truncate) files[target] = out.toByteArray().copyOf((written - 1).toInt())
            return written
        }

        override fun sizeOf(uri: String): Long? = files[uri]?.size?.toLong()

        override fun delete(uri: String): Boolean {
            if (uri in undeletable) return false
            return files.remove(uri) != null
        }
    }
}
