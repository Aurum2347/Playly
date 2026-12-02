package com.playly.player

import com.playly.player.data.backup.BackupFile
import com.playly.player.data.backup.BackupPlaylist
import com.playly.player.data.playlists.BannerRules
import com.playly.player.data.playlists.PlaylistBanner
import com.playly.player.data.playlists.PlaylistRules
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.designsystem.PlaylyColors
import com.playly.player.designsystem.components.AngleDialRules
import com.playly.player.designsystem.components.IconRise
import com.playly.player.designsystem.withSurfaceAlpha
import com.playly.player.designsystem.withSurfaceOpacity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/* 2.1 fix round, stage 7: audit bugs. */
class Audit7Test {
    @Test
    fun backupKeepsPlaylistOrderAndOldBackupsHaveNone() {
        val file = BackupFile(format = BackupFile.FORMAT, playlists = listOf(BackupPlaylist("A", position = 2), BackupPlaylist("B", position = 0)))
        val text = BackupFile.json.encodeToString(BackupFile.serializer(), file)
        assertEquals(file, BackupFile.json.decodeFromString(BackupFile.serializer(), text))
        val old = """{"format": "playly-android-backup", "version": 1, "playlists": [{"name": "A", "sort": 0}]}"""
        assertNull(BackupFile.json.decodeFromString(BackupFile.serializer(), old).playlists.single().position)
    }

    @Test
    fun restoredOrderPutsBackupFirstAndKeepsTheRest() {
        // Current tab order 5, 1, 7, 3; the backup restored 7 (pos 1), 3 (pos 0), and 3 again (merged).
        assertEquals(listOf(3L, 7L, 5L, 1L), PlaylistRules.restoredOrder(listOf(5L, 1L, 7L, 3L), listOf(7L to 1, 3L to 0, 3L to 4)))
        // Equal positions keep the backup's order; unknown ids are dropped.
        assertEquals(listOf(1L, 5L), PlaylistRules.restoredOrder(listOf(5L, 1L), listOf(1L to 0, 99L to 0)))
        assertNull(PlaylistRules.restoredOrder(listOf(5L, 1L), emptyList()))
    }

    @Test
    fun riseCountsOnlyFalseToTrue() {
        assertEquals(1, IconRise.next(0, last = false, flag = true))
        assertEquals(1, IconRise.next(1, last = true, flag = false))
        assertEquals(1, IconRise.next(1, last = true, flag = true))
        assertEquals(0, IconRise.next(0, last = false, flag = false))
    }

    @Test
    fun dialSizeFollowsWidthAndFont() {
        assertEquals(AngleDialRules.BASE, AngleDialRules.side(400f, 1f), 0.01f)
        assertEquals(300f, AngleDialRules.side(400f, 1.5f), 0.01f)
        assertEquals(320f, AngleDialRules.side(400f, 2f), 0.01f)
        assertEquals(260f, AngleDialRules.side(260f, 2f), 0.01f)
        assertEquals(100f, AngleDialRules.side(100f, 1f), 0.01f)
        assertEquals(11f, AngleDialRules.labelSize(1f, 200f), 0.01f)
        // Large font on a narrow dial: the label is held to what the band fits.
        assertEquals(11f * 1.3f * 260f / 200f, AngleDialRules.labelSize(2f, 260f), 0.01f)
    }

    @Test
    fun previewOpacityDoesNotStackOnTheSavedOne() {
        val saved = PlaylyColors().withSurfaceAlpha(0.5f)
        assertEquals(0.8f, saved.withSurfaceOpacity(0.8f).surface.alpha, 0.01f)
        assertEquals(0.8f, saved.withSurfaceOpacity(0.8f).elevated.alpha, 0.01f)
        assertEquals(1f, saved.withSurfaceOpacity(1f).surface.alpha, 0.01f)
    }

    private fun imagePointAt(s: BackdropStyle, x: Float, y: Float, imgW: Float, imgH: Float, boxW: Float, boxH: Float): Pair<Float, Float> {
        val p = BackdropRules.place(imgW, imgH, boxW, boxH, s.scale, s.offsetX, s.offsetY)
        return (x - p.left) / p.width to (y - p.top) / p.height
    }

    @Test
    fun pinchKeepsThePointBetweenTheFingers() {
        val start = BackdropStyle(scale = 1.5f, offsetX = 0.2f, offsetY = -0.1f)
        val (w, h, bw, bh) = listOf(2000f, 3000f, 1080f, 1920f)
        val (fx, fy) = 300f to 1400f
        val before = imagePointAt(start, fx, fy, w, h, bw, bh)
        val zoomed = BackdropRules.zoomAt(start, 1.4f, fx, fy, w, h, bw, bh)
        assertEquals(2.1f, zoomed.scale, 0.001f)
        val after = imagePointAt(zoomed, fx, fy, w, h, bw, bh)
        assertEquals(before.first, after.first, 0.0005f)
        assertEquals(before.second, after.second, 0.0005f)
        // At the middle it is a plain zoom; at the limit nothing moves.
        val centred = BackdropRules.zoomAt(BackdropStyle(scale = 1f), 2f, bw / 2f, bh / 2f, w, h, bw, bh)
        assertEquals(0f, centred.offsetX, 0.001f)
        assertEquals(0f, centred.offsetY, 0.001f)
        val max = BackdropStyle(scale = BackdropRules.MAX_SCALE, offsetX = 0.3f)
        assertEquals(max, BackdropRules.zoomAt(max, 2f, 10f, 10f, w, h, bw, bh))
        // Offsets stay in range even when the fingers sit at the very edge.
        val edge = BackdropRules.zoomAt(BackdropStyle(scale = 1.1f, offsetX = 1f), 0.95f, 0f, 0f, w, h, bw, bh)
        assertTrue(edge.offsetX in -1f..1f && edge.offsetY in -1f..1f)
    }

    @Test
    fun bannerPinchUsesTheSameMaths() {
        val b = PlaylistBanner("banner-1.jpg", 0f, 0f, 1f)
        val z = BannerRules.zoomAt(b, 2f, 100f, 50f, 800f, 600f, 400f, 200f)
        val s = BackdropRules.zoomAt(BackdropStyle(scale = 1f), 2f, 100f, 50f, 800f, 600f, 400f, 200f)
        assertEquals(s.scale, z.scale, 0.001f)
        assertEquals(s.offsetX, z.offsetX, 0.001f)
        assertEquals(s.offsetY, z.offsetY, 0.001f)
    }
}
