package com.playly.player

import com.playly.player.data.transfer.ExportResult
import com.playly.player.data.transfer.ExportTarget
import com.playly.player.data.transfer.PackExportNames
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackExportTest {
    private val date = LocalDate.of(2026, 12, 2)
    private val day = PackExportNames.KEEP_MS

    @Test fun nameUsesPlaylist() =
        assertEquals("Playly - Road trip - 2026-12-02.playly", PackExportNames.fileName("Road trip", "3 треков", date))

    @Test fun nameFallsBackToCount() {
        assertEquals("Playly - 12 треков - 2026-12-02.playly", PackExportNames.fileName(null, "12 треков", date))
        assertEquals("Playly - 2 tracks - 2026-12-02.playly", PackExportNames.fileName("   ", "2 tracks", date))
    }

    @Test fun nameIsSafe() {
        val name = PackExportNames.fileName("AC/DC: best?*", "x", date)
        assertEquals("Playly - AC_DC_ best__ - 2026-12-02.playly", name)
        val long = PackExportNames.fileName("a".repeat(300), "x", date)
        assertTrue(long.length < 100)
        assertTrue(long.endsWith(" - 2026-12-02.playly"))
    }

    @Test fun staleRule() {
        val now = 10 * day
        assertFalse(PackExportNames.isStale(now - day + 1, now))
        assertFalse(PackExportNames.isStale(now, now))
        assertTrue(PackExportNames.isStale(now - day - 1, now))
        assertTrue(PackExportNames.isStale(0, now))
        assertTrue(PackExportNames.isStale(now + day + 1, now))
    }

    @Test fun cleanupKeepsFreshAndCurrent() {
        val dir = Files.createTempDirectory("packs").toFile()
        try {
            val now = System.currentTimeMillis()
            val old = File(dir, "old.playly").apply { writeText("a"); setLastModified(now - 2 * day) }
            val keep = File(dir, "keep.playly").apply { writeText("b"); setLastModified(now - 2 * day) }
            val fresh = File(dir, "fresh.playly").apply { writeText("c") }
            assertEquals(1, PackExportNames.cleanup(dir, now, keep))
            assertFalse(old.exists())
            assertTrue(keep.exists() && fresh.exists())
            assertEquals(0, PackExportNames.cleanup(File(dir, "missing"), now))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun resultClean() {
        assertTrue(ExportResult(ExportTarget.Share, 3).clean)
        assertTrue(ExportResult(ExportTarget.File, 0, cancelled = true).clean)
        assertFalse(ExportResult(ExportTarget.Share, 2, skipped = listOf("x")).clean)
        assertFalse(ExportResult(ExportTarget.File, 0, failed = true).clean)
        assertFalse(ExportResult(ExportTarget.File, 0).clean)
    }
}
