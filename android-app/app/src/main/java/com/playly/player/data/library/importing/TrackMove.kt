package com.playly.player.data.library.importing

/**
 * 2.1 fix stage 2: moving picked audio files into a music folder. Everything here is plain
 * Kotlin over [MoveFileSystem], so naming, the plan, errors and cancellation are unit tested;
 * the Storage Access Framework side is [SafMoveFileSystem].
 */

/** A file the listener picked with the system dialog. [sizeBytes] is -1 when the provider does not say. */
data class PickedFile(val uri: String, val name: String, val sizeBytes: Long = -1, val mimeType: String? = null)

/** One file of a move: where it comes from and the name it gets in the target folder. */
data class MoveStep(val source: PickedFile, val targetName: String) {
    /** The target already has a file of that name, so the file is copied under a new one. */
    val renamed: Boolean get() = targetName != UniqueNames.clean(source.name)
}

/** "Song.mp3" taken → "Song (2).mp3", then "Song (3).mp3"; case-insensitive like most file systems. */
object UniqueNames {
    private val NUMBERED = Regex("^(.*) \\((\\d+)\\)$")
    private const val FALLBACK = "track"

    /** A name a document provider accepts: no path separators or control characters, never blank. */
    fun clean(name: String): String {
        val cleaned = name.map { if (it == '/' || it == '\\' || it.code < 0x20) '_' else it }.joinToString("").trim()
        return cleaned.ifEmpty { FALLBACK }
    }

    /** [name], or the first numbered variant not in [taken] (lower-cased names). */
    fun pick(name: String, taken: Set<String>): String {
        val clean = clean(name)
        if (clean.lowercase() !in taken) return clean
        val dot = clean.lastIndexOf('.')
        val (base, extension) = if (dot > 0) clean.substring(0, dot) to clean.substring(dot) else clean to ""
        // "Song (2).mp3" taken again continues with (3) instead of becoming "Song (2) (2).mp3".
        val numbered = NUMBERED.matchEntire(base)
        val stem = numbered?.groupValues?.get(1) ?: base
        var n = numbered?.groupValues?.get(2)?.toIntOrNull()?.plus(1) ?: 2
        while (true) {
            val candidate = "$stem ($n)$extension"
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }
}

/** What will happen to the picked files. */
data class MovePlan(
    val steps: List<MoveStep>,
    /** Picked files that already sit in the target folder: nothing to move. */
    val alreadyThere: List<PickedFile>,
) {
    companion object {
        /**
         * Picked twice = moved once. Names clash neither with [existingNames] (the target's files)
         * nor with each other. [isInsideTarget] tells files that are in the target folder already.
         */
        fun build(
            files: List<PickedFile>,
            existingNames: Collection<String>,
            isInsideTarget: (PickedFile) -> Boolean = { false },
        ): MovePlan {
            val taken = existingNames.mapTo(HashSet()) { it.lowercase() }
            val steps = ArrayList<MoveStep>()
            val already = ArrayList<PickedFile>()
            val seen = HashSet<String>()
            for (file in files) {
                if (!seen.add(file.uri)) continue
                if (isInsideTarget(file)) {
                    already += file
                    continue
                }
                val name = UniqueNames.pick(file.name, taken)
                taken += name.lowercase()
                steps += MoveStep(file, name)
            }
            return MovePlan(steps, already)
        }
    }
}

/** Why one file was not moved. */
enum class MoveError { NoAccess, CreateFailed, CopyFailed, SizeMismatch }

/** Thrown by [MoveFileSystem.copy] when the listener pressed "Cancel". */
class MoveCancelledException : Exception()

/** The storage the mover works on (SAF in the app, a fake in tests). Handles are URI strings. */
interface MoveFileSystem {
    /**
     * Moves [step]'s file into the target folder at once when the provider can (same provider,
     * known parent). False means "copy it instead"; it must not leave anything behind.
     */
    fun tryMove(step: MoveStep): Boolean

    /** An empty file named [name] in the target folder, or null. */
    fun createTarget(name: String, mimeType: String?): String?

    /**
     * Copies [source] into [target], reporting the bytes written so far. Throws
     * [MoveCancelledException] as soon as [cancelled] is true, SecurityException without access,
     * any other exception on a failed read or write. Returns the bytes written.
     */
    fun copy(source: String, target: String, cancelled: () -> Boolean, onBytes: (Long) -> Unit): Long

    /** The stored size of [uri], or null when the provider does not tell. */
    fun sizeOf(uri: String): Long?

    /** Deletes [uri]; false when it could not. */
    fun delete(uri: String): Boolean
}

/** Where a running move is. [fraction] covers all files (0..1). */
data class MoveProgress(val index: Int, val total: Int, val currentName: String, val fraction: Float)

data class MoveReport(
    /** Target names of files that left their old place. */
    val moved: List<String> = emptyList(),
    /** Copied, but the original could not be deleted: the file now exists twice. */
    val keptOriginal: List<String> = emptyList(),
    val failed: List<Pair<String, MoveError>> = emptyList(),
    val alreadyThere: Int = 0,
    /** Stopped by the listener; files after the cancelled one were not touched. */
    val cancelled: Boolean = false,
    /** Files not reached because of the cancel (the cancelled one included). */
    val notStarted: Int = 0,
)

/** Runs a [MovePlan] file by file. Never throws for a single file: its error goes into the report. */
object TrackMover {
    fun run(
        plan: MovePlan,
        fs: MoveFileSystem,
        cancelled: () -> Boolean,
        onProgress: (MoveProgress) -> Unit = {},
    ): MoveReport {
        val moved = ArrayList<String>()
        val kept = ArrayList<String>()
        val failed = ArrayList<Pair<String, MoveError>>()
        val total = plan.steps.size
        plan.steps.forEachIndexed { index, step ->
            if (cancelled()) {
                return MoveReport(moved, kept, failed, plan.alreadyThere.size, cancelled = true, notStarted = total - index)
            }
            fun report(fileFraction: Float) =
                onProgress(MoveProgress(index, total, step.targetName, ((index + fileFraction.coerceIn(0f, 1f)) / total)))
            report(0f)
            when (val outcome = moveOne(step, fs, cancelled) { bytes ->
                val size = step.source.sizeBytes
                if (size > 0) report(bytes.toFloat() / size)
            }) {
                Outcome.Moved -> moved += step.targetName
                Outcome.Kept -> kept += step.targetName
                Outcome.Cancelled ->
                    return MoveReport(moved, kept, failed, plan.alreadyThere.size, cancelled = true, notStarted = total - index)
                is Outcome.Failed -> failed += step.source.name to outcome.error
            }
            report(1f)
        }
        return MoveReport(moved, kept, failed, plan.alreadyThere.size)
    }

    private sealed interface Outcome {
        data object Moved : Outcome
        data object Kept : Outcome
        data object Cancelled : Outcome
        data class Failed(val error: MoveError) : Outcome
    }

    private fun moveOne(step: MoveStep, fs: MoveFileSystem, cancelled: () -> Boolean, onBytes: (Long) -> Unit): Outcome {
        // A rename cannot go through the provider's move (it keeps the name): copy instead.
        if (!step.renamed && runCatching { fs.tryMove(step) }.getOrDefault(false)) return Outcome.Moved
        val target = try {
            fs.createTarget(step.targetName, step.source.mimeType)
        } catch (_: SecurityException) {
            return Outcome.Failed(MoveError.NoAccess)
        } catch (_: Exception) {
            null
        } ?: return Outcome.Failed(MoveError.CreateFailed)
        val written = try {
            fs.copy(step.source.uri, target, cancelled, onBytes)
        } catch (_: MoveCancelledException) {
            // The half-written copy goes; the original was never touched.
            fs.deleteQuietly(target)
            return Outcome.Cancelled
        } catch (_: SecurityException) {
            fs.deleteQuietly(target)
            return Outcome.Failed(MoveError.NoAccess)
        } catch (_: Exception) {
            fs.deleteQuietly(target)
            return Outcome.Failed(MoveError.CopyFailed)
        }
        val stored = runCatching { fs.sizeOf(target) }.getOrNull()
        val expected = step.source.sizeBytes
        if ((stored != null && stored != written) || (expected >= 0 && expected != written)) {
            fs.deleteQuietly(target)
            return Outcome.Failed(MoveError.SizeMismatch)
        }
        // Only a complete, checked copy lets the original go.
        return if (runCatching { fs.delete(step.source.uri) }.getOrDefault(false)) Outcome.Moved else Outcome.Kept
    }

    private fun MoveFileSystem.deleteQuietly(uri: String) {
        runCatching { delete(uri) }
    }
}

/**
 * Document ids of the external storage provider carry the path ("primary:Music/a.mp3"), which
 * tells the folder a picked file sits in; other providers use opaque ids ("msf:42").
 */
object DocumentIds {
    /** "primary:Music/a.mp3" → "primary:Music"; "primary:a.mp3" → "primary:"; null for an opaque id. */
    fun parentOf(documentId: String): String? {
        val colon = documentId.indexOf(':')
        if (colon < 0) return null
        val path = documentId.substring(colon + 1).trimEnd('/')
        if (path.isEmpty()) return null
        val slash = path.lastIndexOf('/')
        return documentId.substring(0, colon + 1) + if (slash < 0) "" else path.substring(0, slash)
    }

    /** Whether [documentId] is [folderId] itself or below it. */
    fun isWithin(documentId: String, folderId: String): Boolean {
        if (documentId == folderId) return true
        val prefix = if (folderId.endsWith(':') || folderId.endsWith('/')) folderId else "$folderId/"
        return documentId.startsWith(prefix)
    }
}
