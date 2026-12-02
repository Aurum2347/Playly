package com.playly.player.data.transfer

import java.io.File
import java.time.LocalDate

/** Pure rules of "Передать": the pack's file name and the cleanup of shared copies. */
object PackExportNames {
    /** Folder under cacheDir where packs for the share sheet are written. */
    const val CACHE_DIR = "packs"

    /** A shared pack lives a day: long enough for the receiving app to read it. */
    const val KEEP_MS = 24 * 60 * 60 * 1000L

    private const val MAX_LABEL = 60

    /**
     * "Playly - <playlist> - 2026-12-02.playly", or with [countLabel] ("12 треков") when the
     * tracks are not one playlist. Safe as a file name on every file system.
     */
    fun fileName(playlist: String?, countLabel: String, date: LocalDate): String {
        val label = playlist?.trim()?.takeIf { it.isNotEmpty() } ?: countLabel
        return "Playly - ${PlaylyPack.sanitize(label, MAX_LABEL)} - $date.${PlaylyPack.EXTENSION}"
    }

    /** True when a cached pack written at [modifiedMs] should go (also a clock that jumped back). */
    fun isStale(modifiedMs: Long, nowMs: Long): Boolean =
        modifiedMs <= 0L || nowMs - modifiedMs > KEEP_MS || modifiedMs - nowMs > KEEP_MS

    /** Deletes stale packs in [dir] except [keep]; returns how many went. */
    fun cleanup(dir: File, nowMs: Long, keep: File? = null): Int {
        val files = dir.listFiles() ?: return 0
        return files.count { f -> f.isFile && f != keep && isStale(f.lastModified(), nowMs) && f.delete() }
    }
}
