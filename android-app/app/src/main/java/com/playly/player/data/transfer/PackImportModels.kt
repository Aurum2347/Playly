package com.playly.player.data.transfer

/** One `.playly` pack opened for import: what it holds and what the library already has. */
data class PackPreview(
    val uri: String,
    val manifest: PackManifest,
    val new: List<PackTrack>,
    val present: List<PackTrack>,
) {
    val tracks: List<PackTrack> get() = manifest.tracks

    /** What "Import" copies: everything, or only the new tracks. */
    fun included(skipPresent: Boolean): List<PackTrack> {
        if (!skipPresent) return tracks.distinctBy { it.path }
        val paths = new.mapTo(HashSet()) { it.path }
        return tracks.filter { it.path in paths }.distinctBy { it.path }
    }
}

/** The user's choices in the preview. [playlistName] null = no playlist. */
data class PackImportOptions(val folderId: Long, val skipPresent: Boolean, val playlistName: String?)

enum class PackImportFailure { FolderUnavailable, Corrupt, Unreadable, CopyFailed, Nothing }

/**
 * [imported] files were copied and stay; [missing] wanted tracks the pack lacked. A failure or
 * a cancel leaves nothing behind ([leftovers] counts copies that could not be deleted).
 */
data class PackImportResult(
    val imported: Int,
    val missing: Int = 0,
    val failure: PackImportFailure? = null,
    val cancelled: Boolean = false,
    val leftovers: Int = 0,
    val playlistName: String? = null,
    val folderName: String? = null,
) {
    val ok: Boolean get() = failure == null && !cancelled && imported > 0
}

sealed interface PackImportState {
    data object Idle : PackImportState

    /** Reading the manifest. */
    data object Opening : PackImportState

    data class Preview(val preview: PackPreview) : PackImportState

    data class Working(
        val fraction: Float,
        val current: String,
        val cancelling: Boolean = false,
    ) : PackImportState

    /** Undo in progress (from the result window or Settings). */
    data object Undoing : PackImportState

    data class Finished(val result: PackImportResult) : PackImportState
}
