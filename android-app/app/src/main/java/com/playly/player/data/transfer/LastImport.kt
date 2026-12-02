package com.playly.player.data.transfer

import android.util.AtomicFile
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the last `.playly` import added, so it can be undone later (Settings → Library) — until
 * the next import or the undo. [files] are the copied audio documents, [lyrics] the `.lrc` files
 * written next to them, [trackIds] their library rows, [playlistId] the playlist made for them.
 */
@Serializable
data class LastImport(
    val time: Long,
    val files: List<String>,
    val lyrics: List<String> = emptyList(),
    val trackIds: List<Long> = emptyList(),
    val playlistId: Long? = null,
    val playlistName: String? = null,
    val folderName: String? = null,
) {
    val count: Int get() = files.size

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        fun encode(record: LastImport): String = json.encodeToString(serializer(), record)

        /** Null for anything unreadable (a damaged or foreign file is simply no record). */
        fun decode(text: String): LastImport? = try {
            json.decodeFromString(serializer(), text).takeIf { it.files.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}

/** One small JSON file in filesDir; written atomically. */
class LastImportStore(dir: File) {
    private val file = AtomicFile(File(dir, FILE_NAME))

    fun read(): LastImport? = try {
        LastImport.decode(String(file.readFully(), Charsets.UTF_8))
    } catch (_: Exception) {
        null
    }

    fun write(record: LastImport) {
        val out = file.startWrite()
        try {
            out.write(LastImport.encode(record).toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun clear() = file.delete()

    companion object {
        const val FILE_NAME = "last-pack-import.json"
    }
}
