package com.playly.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.playly.player.data.artwork.TrackCovers
import com.playly.player.data.db.ListeningDay
import com.playly.player.data.db.PlaylistEntity
import com.playly.player.data.db.PlaylistEntryEntity
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.lyrics.Lyrics
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MobileLibraryTest {
    @Test fun reconnectKeepsPlaylistLyricsFavoritesAndListeningTotals() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>() as PlaylyApplication
        val container = app.container
        val db = container.database
        val token = UUID.randomUUID().toString()
        val old = TrackEntity(uri = "content://test/$token/old", title = token, fileName = "old.wav",
            dateAdded = 1, dateModified = 2, searchKey = token, isAvailable = false)
        val found = old.copy(uri = "content://test/$token/new", fileName = "new.wav", isAvailable = true)
        val (a, b) = db.trackDao().insertAll(listOf(old, found))
        val playlist = db.playlistDao().insert(PlaylistEntity(name = token, createdAt = 1, updatedAt = 1))
        val day = java.time.LocalDate.now().toEpochDay()
        val picture = File(app.cacheDir, "$token.png")
        try {
            db.playlistDao().insertEntries(listOf(a,b).mapIndexed { i, id -> PlaylistEntryEntity(playlistId = playlist, trackId = id, position = i, addedAt = 1) })
            container.favorites.set(b, true)
            db.playHistoryDao().addListening(ListeningDay(day, a, 15000, 0))
            db.playHistoryDao().addListening(ListeningDay(day, b, 30000, 1))
            container.lyrics.save(a, "[00:01.00]First\n[00:02.00]Second")
            assertTrue(container.library.relink(a, Uri.parse(found.uri)))
            assertEquals(listOf(a,a), db.playlistDao().trackIds(playlist))
            assertEquals(found.uri, container.library.track(a)?.uri)
            assertNull(container.library.track(b))
            assertTrue(container.favorites.isFavorite(a).first())
            assertEquals(ListeningDay(day, a, 45000, 1), db.playHistoryDao().daysFor(a).single())
            assertEquals(2000L, (container.lyrics.load(a)?.lyrics as Lyrics.Synced).lines.last().timeMs)
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            assertTrue(container.covers.setTrackCover(found.uri, Uri.fromFile(picture)))
            picture.delete()
            assertTrue(File(requireNotNull(TrackCovers.pathFor(found.uri))).isFile)
        } finally {
            container.covers.resetTrackCover(found.uri)
            picture.delete()
            File(app.filesDir, "lyrics/$a.lrc").delete()
            db.playHistoryDao().removeDays(a)
            db.playHistoryDao().removeDays(b)
            db.trackDao().deleteAll(listOf(a,b))
            db.playlistDao().delete(playlist)
        }
        Unit
    }
}
