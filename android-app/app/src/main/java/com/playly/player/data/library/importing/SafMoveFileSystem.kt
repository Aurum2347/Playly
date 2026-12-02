package com.playly.player.data.library.importing

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.net.toUri

/**
 * [MoveFileSystem] over the Storage Access Framework. [targetTree] is the music folder the files
 * go to (a persisted tree grant); [trees] are every folder Playly holds, used to find a picked
 * file's parent so the provider can move it in one step.
 */
class SafMoveFileSystem(
    private val resolver: ContentResolver,
    private val targetTree: Uri,
    private val trees: List<Uri>,
) : MoveFileSystem {
    private val targetDir: Uri? = runCatching {
        DocumentsContract.buildDocumentUriUsingTree(targetTree, DocumentsContract.getTreeDocumentId(targetTree))
    }.getOrNull()

    /** Names of the files already in the target folder (top level only), or null when it cannot be read. */
    fun existingNames(): List<String>? {
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(targetTree) }.getOrNull() ?: return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(targetTree, treeId)
        return try {
            resolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                buildList { while (c.moveToNext()) c.getString(0)?.let(::add) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot list the target folder", e)
            null
        }
    }

    /** True when the picked file already lies inside the target folder (or below it). */
    fun isInsideTarget(file: PickedFile): Boolean {
        val uri = file.uri.toUri()
        if (uri.authority != targetTree.authority || uri.authority != EXTERNAL_STORAGE) return false
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return false
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(targetTree) }.getOrNull() ?: return false
        return DocumentIds.isWithin(documentId, treeId)
    }

    override fun tryMove(step: MoveStep): Boolean {
        val target = targetDir ?: return false
        val source = step.source.uri.toUri()
        // moveDocument works within one provider, and needs the file's parent under a granted tree.
        if (source.authority != targetTree.authority || source.authority != EXTERNAL_STORAGE) return false
        val documentId = runCatching { DocumentsContract.getDocumentId(source) }.getOrNull() ?: return false
        val parentId = DocumentIds.parentOf(documentId) ?: return false
        val tree = trees.firstOrNull { tree ->
            tree.authority == source.authority &&
                runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.let { DocumentIds.isWithin(parentId, it) } == true
        } ?: return false
        return try {
            DocumentsContract.moveDocument(
                resolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, documentId),
                DocumentsContract.buildDocumentUriUsingTree(tree, parentId),
                target,
            ) != null
        } catch (e: Exception) {
            // Name taken, provider without move support, no access: the copy path handles it.
            Log.i(TAG, "Provider move failed, copying instead: ${e.message}")
            false
        }
    }

    override fun createTarget(name: String, mimeType: String?): String? {
        val target = targetDir ?: return null
        // The type must match the extension, or the provider appends its own ("a.flac.mp3").
        val extension = name.substringAfterLast('.', "").lowercase()
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: GENERIC
        return DocumentsContract.createDocument(resolver, target, type, name)?.toString()
    }

    override fun copy(source: String, target: String, cancelled: () -> Boolean, onBytes: (Long) -> Unit): Long {
        val input = resolver.openInputStream(source.toUri()) ?: throw java.io.IOException("No input")
        input.use { from ->
            val output = resolver.openOutputStream(target.toUri(), "w") ?: throw java.io.IOException("No output")
            output.use { to ->
                val buffer = ByteArray(BUFFER)
                var total = 0L
                var reported = 0L
                while (true) {
                    if (cancelled()) throw MoveCancelledException()
                    val n = from.read(buffer)
                    if (n < 0) break
                    to.write(buffer, 0, n)
                    total += n
                    if (total - reported >= REPORT_STEP) {
                        reported = total
                        onBytes(total)
                    }
                }
                to.flush()
                onBytes(total)
                return total
            }
        }
    }

    override fun sizeOf(uri: String): Long? = try {
        resolver.query(uri.toUri(), arrayOf(Document.COLUMN_SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    } catch (_: Exception) {
        null
    }

    override fun delete(uri: String): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri.toUri())
    } catch (e: Exception) {
        Log.i(TAG, "Cannot delete ${uri.toUri().lastPathSegment}: ${e.message}")
        false
    }

    private companion object {
        const val TAG = "PlaylyMove"
        const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
        const val GENERIC = "application/octet-stream"
        const val BUFFER = 64 * 1024
        const val REPORT_STEP = 256L * 1024
    }
}
