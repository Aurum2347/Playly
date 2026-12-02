package com.playly.player.data.settings

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The user's own interface font (desktop: Settings > Appearance > Font). One TTF / OTF file,
 * copied into the app's private storage so it outlives the original; the settings store keeps
 * its name. The file is checked with the system font loader before it replaces the old one.
 */
class CustomFontStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir: File get() = dirIn(appContext)

    /** A font now in place: what to show and the file the theme loads. */
    class Imported(val name: String, val fileName: String)

    /**
     * Copies the font at [uri] under a new file name (so no cache can serve the old one), and
     * deletes the previous file. Null when the file is not a usable font.
     */
    suspend fun import(uri: Uri): Imported? = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val incoming = File(dir, "incoming.tmp")
        try {
            val copied = appContext.contentResolver.openInputStream(uri)?.use { input ->
                incoming.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) return@use false
                        output.write(buffer, 0, n)
                    }
                    total > 0
                }
            } ?: false
            if (!copied || Typeface.Builder(incoming).build() == null) return@withContext null
            val fileName = "font-${System.currentTimeMillis()}"
            if (!incoming.renameTo(File(dir, fileName))) return@withContext null
            removeAllExcept(fileName)
            Imported(displayName(uri), fileName)
        } catch (e: Exception) {
            null
        } finally {
            incoming.delete()
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) { removeAllExcept(null) }

    private fun removeAllExcept(keep: String?) {
        dir.listFiles()?.forEach { if (it.name != keep) it.delete() }
    }

    private fun displayName(uri: Uri): String {
        val raw = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Font"
        return raw.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Font" }
    }

    companion object {
        /** A whole CJK font is ~20 MB; anything far larger is not a font file. */
        private const val MAX_BYTES = 40L * 1024 * 1024

        private fun dirIn(context: Context): File = File(context.filesDir, "fonts")

        /** The font file the settings name, or null when it is gone. */
        fun fileIn(context: Context, fileName: String?): File? =
            fileName?.takeIf { it.isNotBlank() && '/' !in it }?.let { File(dirIn(context), it) }?.takeIf { it.isFile }
    }
}
