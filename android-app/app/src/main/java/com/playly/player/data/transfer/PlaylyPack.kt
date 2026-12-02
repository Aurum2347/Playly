package com.playly.player.data.transfer

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Stage 2.2 S2: the `.playly` track-transfer pack. A plain ZIP: `playly-pack.json` first, then
 * `README.txt`, then per track the audio under `tracks/` (STORED, never recompressed), an
 * optional `lyrics/…lrc` and an optional `covers/…` image. Renaming it to .zip opens it anywhere.
 */
object PlaylyPack {
    const val EXTENSION = "playly"
    const val MIME = "application/x-playly-pack"
    const val MANIFEST = "playly-pack.json"
    const val README = "README.txt"
    const val FORMAT = "playly-pack"
    const val VERSION = 1

    const val TRACKS_DIR = "tracks/"
    const val LYRICS_DIR = "lyrics/"
    const val COVERS_DIR = "covers/"

    /** Longest base name (without folder and extension) an entry gets. */
    const val MAX_NAME = 96

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        explicitNulls = false
    }

    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val spaces = Regex("""\s+""")

    /** Makes [text] safe as one path segment on every file system; never empty. */
    fun sanitize(text: String?, max: Int = MAX_NAME): String {
        val clean = illegal.replace(text.orEmpty().replace(spaces, " "), "_").trim().trim('.', ' ')
        val cut = if (clean.length > max) clean.take(max).trimEnd('.', ' ') else clean
        return cut.ifEmpty { "_" }
    }

    /** Lower-case letters/digits only, at most 8 chars; null when there is none. */
    fun extension(fileName: String?): String? {
        val dot = fileName?.lastIndexOf('.') ?: -1
        if (dot < 0) return null
        val ext = fileName!!.substring(dot + 1).lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        return ext.take(8).ifEmpty { null }
    }

    /**
     * The base name `001 - Artist - Title` for the [index]-th (0-based) of [count] tracks,
     * unique (case-insensitively) within [used], which it updates.
     */
    fun baseName(index: Int, count: Int, artist: String?, title: String?, used: MutableSet<String>): String {
        val number = (index + 1).toString().padStart(maxOf(3, count.toString().length), '0')
        val parts = listOfNotNull(artist?.takeIf { it.isNotBlank() }, title?.takeIf { it.isNotBlank() })
        val base = sanitize(if (parts.isEmpty()) number else "$number - ${parts.joinToString(" - ")}")
        var name = base
        var n = 2
        while (!used.add(name.lowercase())) name = "${base.take(MAX_NAME - 6)} ($n)".also { n++ }
        return name
    }

    /** `dir` + `base` + optional `.ext`. */
    fun entry(dir: String, base: String, ext: String?): String = dir + base + (ext?.let { ".$it" } ?: "")

    /** Rejects zip-slip and odd names: relative, forward slashes only, no `..`, no empty segment. */
    fun isSafePath(path: String): Boolean {
        if (path.isEmpty() || path.length > 512) return false
        if (path.startsWith("/") || path.contains('\\') || path.contains(':')) return false
        if (path.any { it < ' ' || it == '\u007F' }) return false
        val segments = path.split('/')
        return segments.none { it.isEmpty() || it == "." || it == ".." }
    }

    val README_TEXT = """
        Playly — набор треков / track pack
        ==================================

        RU: Это обычный ZIP-архив. Откройте его в Playly, чтобы добавить треки в медиатеку.
        Чтобы открыть его без Playly, переименуйте файл из .playly в .zip.
        Папка tracks/ — сами аудиофайлы (без перекодирования), lyrics/ — тексты (.lrc),
        covers/ — обложки, playly-pack.json — список треков.

        EN: This is a plain ZIP archive. Open it in Playly to add the tracks to your library.
        To open it without Playly, rename the file from .playly to .zip.
        tracks/ holds the audio files (not re-encoded), lyrics/ the lyrics (.lrc),
        covers/ the cover images, playly-pack.json the track list.
    """.trimIndent() + "\n"
}

@Serializable
data class PackManifest(
    /** No default: a JSON without it is not a pack. */
    val format: String,
    val version: Int,
    val createdAt: Long = 0,
    val app: String? = null,
    val title: String? = null,
    /** Suggested playlist name for the received tracks. */
    val playlist: String? = null,
    val tracks: List<PackTrack> = emptyList(),
)

@Serializable
data class PackTrack(
    /** Entry name inside the zip, e.g. `tracks/001 - Artist - Title.mp3`. */
    val path: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0,
    val size: Long = 0,
    val sha256: String? = null,
    /** The file's original name on the sender's device. */
    val fileName: String? = null,
    @SerialName("lyrics") val lyricsPath: String? = null,
    @SerialName("cover") val coverPath: String? = null,
)
