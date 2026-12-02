package com.playly.player.data.transfer

import com.playly.player.data.library.importing.UniqueNames
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Pure decisions of the `.playly` import (2.2 S2c), apart for tests. */
object PackImportRules {
    /** Types a file manager may give a pack; anything else is a pack only by its name. */
    val LOOSE_TYPES = setOf("application/octet-stream", "application/zip", "application/x-zip-compressed")

    /** True for `Name.playly` (any case, surrounding spaces ignored). */
    fun isPackName(displayName: String?): Boolean {
        val name = displayName?.trim() ?: return false
        val suffix = ".${PlaylyPack.EXTENSION}"
        return name.length > suffix.length && name.endsWith(suffix, ignoreCase = true)
    }

    /**
     * Whether an opened document should be read as a pack: the Playly type always, otherwise
     * only a file named `….playly` (file managers and messengers send it as octet-stream or zip).
     */
    fun looksLikePack(mimeType: String?, displayName: String?): Boolean =
        mimeType.equals(PlaylyPack.MIME, ignoreCase = true) || isPackName(displayName)

    /** The playlist name offered first: the pack's playlist, else its title, else "<prefix> <date>". */
    fun defaultPlaylistName(manifest: PackManifest, prefix: String, today: LocalDate): String =
        manifest.playlist?.trim()?.takeIf { it.isNotEmpty() }
            ?: manifest.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: "$prefix ${today.format(DateTimeFormatter.ISO_LOCAL_DATE)}"

    /**
     * The file name a track gets in the target folder: the sender's original name (or the
     * entry's name), with the entry's extension when the name has none.
     */
    fun fileNameOf(track: PackTrack): String {
        val entryName = track.path.substringAfterLast('/')
        val original = track.fileName?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()
        val name = original?.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: entryName
        val ext = PlaylyPack.extension(entryName)
        return UniqueNames.clean(if (PlaylyPack.extension(name) == null && ext != null) "$name.$ext" else name)
    }

    /**
     * A free name for [wanted] in a folder holding [taken] (lower-cased), "Song (2).mp3" style.
     * With [withLyrics] the matching "Song (2).lrc" must be free too, so lyrics never land on
     * another track's file.
     */
    fun targetName(wanted: String, withLyrics: Boolean, taken: Set<String>): String {
        var name = UniqueNames.pick(wanted, taken)
        while (withLyrics && lyricsName(name).lowercase() in taken) {
            name = UniqueNames.pick(name, taken + name.lowercase())
        }
        return name
    }

    /** "Song (2).mp3" -> "Song (2).lrc". */
    fun lyricsName(audioName: String): String {
        val dot = audioName.lastIndexOf('.')
        return (if (dot > 0) audioName.substring(0, dot) else audioName) + ".lrc"
    }

    /** Ids of the received tracks in manifest order, each once; tracks without an id are left out. */
    fun playlistOrder(manifest: PackManifest, idByPath: Map<String, Long>): List<Long> =
        manifest.tracks.mapNotNull { idByPath[it.path] }.distinct()
}
