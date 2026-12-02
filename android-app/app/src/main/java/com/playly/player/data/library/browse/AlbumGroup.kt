package com.playly.player.data.library.browse

import com.playly.player.core.SearchText
import com.playly.player.data.db.TrackListItem

/**
 * An album of the library (for "Cover from tracks"). [key] identifies it across rescans
 * (normalised tags), [tracks] are in disc and track order.
 */
data class AlbumGroup(
    val key: String,
    val name: String?,
    val tracks: List<TrackListItem>,
    /** Its album artist or only artist; null with several artists or when untagged. */
    val artist: String? = null,
) {
    /** Track whose artwork stands for the album. */
    val cover: TrackListItem? = tracks.firstOrNull()
    internal val sortName: String = SearchText.normalize(name.orEmpty())
    internal val sortArtist: String = SearchText.normalize(artist.orEmpty())
}

private const val KEY_SEPARATOR = '\u001F'

/** "CD1", "Disc 2", "Диск 3" sub-folders belong to their parent album folder. */
private val discFolder = Regex("""/(cd|disc|disk|диск)\s*\d+$""", RegexOption.IGNORE_CASE)

/**
 * Same album title and album artist. Without an album artist the folder decides, so a
 * compilation in one folder stays one album, and two untagged "Greatest Hits" do not merge.
 */
internal fun albumKey(album: String?, albumArtist: String?, folderPath: String?): String? {
    val title = SearchText.normalize(album.orEmpty())
    if (title.isEmpty()) return null
    val artist = SearchText.normalize(albumArtist.orEmpty())
    val scope = if (artist.isNotEmpty()) "a$artist" else "f" + folderPath.orEmpty().replace(discFolder, "")
    return "$title$KEY_SEPARATOR$scope"
}

/** Text order with empty values (untagged) after everything else. */
private fun compareText(x: String, y: String): Int = when {
    x.isEmpty() && y.isEmpty() -> 0
    x.isEmpty() -> 1
    y.isEmpty() -> -1
    else -> x.compareTo(y)
}

/** By title, then artist. */
internal val albumOrder: Comparator<AlbumGroup> =
    Comparator { a, b -> compareText(a.sortName, b.sortName).takeIf { it != 0 } ?: compareText(a.sortArtist, b.sortArtist) }
