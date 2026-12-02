package com.playly.player.ui.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** What "Copy" in the track menu puts on the clipboard. */
enum class CopyPart { Title, Artist, Both }

/** Pure text for [CopyPart]; unit-tested. */
object TrackCopy {
    /** The parts worth offering: no artist means only the title. */
    fun parts(artist: String?): List<CopyPart> =
        if (artist.isNullOrBlank()) listOf(CopyPart.Title) else CopyPart.entries.toList()

    /** "Исполнитель — Название" for [CopyPart.Both]; falls back to the title when there is no artist. */
    fun text(part: CopyPart, title: String, artist: String?): String {
        val name = title.trim()
        val by = artist?.trim().orEmpty()
        return when (part) {
            CopyPart.Title -> name
            CopyPart.Artist -> by.ifEmpty { name }
            CopyPart.Both -> if (by.isEmpty()) name else "$by — $name"
        }
    }

    /**
     * Whether Playly should confirm a copy with its own toast. Android 13+ (API 33) shows its own
     * clipboard confirmation, so there only a failure gets a toast.
     */
    fun ownToast(sdkInt: Int, copied: Boolean): Boolean = !copied || sdkInt < SYSTEM_CONFIRMS_COPY_SDK

    /** Android 13, TIRAMISU. */
    const val SYSTEM_CONFIRMS_COPY_SDK = 33

    /** Puts [text] on the system clipboard; false if the service is missing. */
    fun toClipboard(context: Context, text: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching { clipboard.setPrimaryClip(ClipData.newPlainText("Playly", text)) }.isSuccess
    }
}
