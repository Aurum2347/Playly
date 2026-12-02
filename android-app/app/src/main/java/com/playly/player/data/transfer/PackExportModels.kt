package com.playly.player.data.transfer

import android.content.ContentResolver
import androidx.core.net.toUri
import com.playly.player.data.db.TrackEntity
import java.io.File
import java.io.InputStream

/** Where a pack goes: the share sheet (a copy in the cache) or a file the user picked. */
enum class ExportTarget { Share, File }

/** "Передать" from the selection bar or a playlist menu; one at a time, app-wide. */
sealed interface ExportState {
    data object Idle : ExportState

    /** The question "send or save?" for [trackIds] (only tracks still in the library). */
    data class Asking(val trackIds: List<Long>, val bytes: Long, val playlist: String?) : ExportState {
        val count: Int get() = trackIds.size
    }

    /** [fraction] 0..1 over checking, hashing and copying; [current] is the track's title. */
    data class Working(
        val target: ExportTarget,
        val fraction: Float,
        val current: String,
        val cancelling: Boolean = false,
    ) : ExportState

    data class Finished(val result: ExportResult) : ExportState
}

/**
 * [skipped] are the titles of tracks that could not be read; [failed] means the pack itself
 * could not be written (it was deleted). [shareUri] is the content uri for the share sheet,
 * cleared once the sheet has been opened.
 */
data class ExportResult(
    val target: ExportTarget,
    val exported: Int,
    val skipped: List<String> = emptyList(),
    val failed: Boolean = false,
    val cancelled: Boolean = false,
    val shareUri: String? = null,
) {
    /** Nothing to tell beyond a short message: the window is not shown. */
    val clean: Boolean get() = cancelled || (!failed && skipped.isEmpty() && exported > 0)
}

/** A library track as a pack entry; [onOpen] tells which track is being read. */
internal class TrackPackSource(
    private val resolver: ContentResolver,
    private val track: TrackEntity,
    private val lyricsText: String?,
    private val cover: File?,
    private val onOpen: (TrackEntity) -> Unit,
) : PackSource {
    override val title: String get() = track.title
    override val artist: String? get() = track.artist
    override val album: String? get() = track.album
    override val durationMs: Long get() = track.durationMs
    override val fileName: String get() = track.fileName
    override val size: Long get() = track.sizeBytes

    override fun openStream(): InputStream {
        onOpen(track)
        return resolver.openInputStream(track.uri.toUri()) ?: throw java.io.FileNotFoundException(track.fileName)
    }

    override fun lyrics(): String? = lyricsText

    override val coverExtension: String? get() = cover?.let { "jpg" }

    override fun openCover(): InputStream? = cover?.takeIf { it.isFile }?.inputStream()
}
