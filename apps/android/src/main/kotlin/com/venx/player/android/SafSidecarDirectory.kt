package com.venx.player.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.venx.player.lyrics.JvmSidecarText
import com.venx.player.lyrics.SidecarDirectory

/**
 * A [SidecarDirectory] over a folder a person granted, reached by document id rather than by path.
 *
 * The tree the person picks is a root, and a track's folder is somewhere inside it: a track in
 * `Music/Albums/Mini World/` is two documents below a root of `Music`. So the path is walked one
 * document at a time, by display name, which is how the platform addresses anything inside a tree.
 *
 * Everything is read-only, and nothing outside the tree can be addressed: the document ids come
 * from the tree itself, so a name that tries to climb out of it finds no child and is not read.
 */
class SafSidecarDirectory(
    private val context: Context,
    private val treeUri: Uri,
    private val folderPath: String,
) : SidecarDirectory {

    private val folder: Folder? by lazy { resolveFolder() }

    override fun entries(): List<String> = folder?.children?.keys?.toList() ?: emptyList()

    override fun readText(entryName: String): String? {
        val documentUri = folder?.children?.get(entryName) ?: return null
        return try {
            context.contentResolver.openInputStream(documentUri)?.use { stream ->
                JvmSidecarText.decode(stream.readBytes())
            }
        } catch (e: Exception) {
            null
        }
    }

    private class Folder(val documentId: String, val children: Map<String, Uri>)

    private fun resolveFolder(): Folder? {
        val rootId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            return null
        }
        // The person may have granted the album's own folder, or a folder above it; both are
        // handled by walking whatever part of the path is below the root.
        var currentId = rootId
        var current = children(currentId) ?: return null
        for (segment in segments()) {
            val next = current.entries.firstOrNull { it.key.equals(segment, ignoreCase = true) }
                ?: return Folder(currentId, current)
            val nextId = documentIdOf(next.value) ?: return Folder(currentId, current)
            currentId = nextId
            current = children(currentId) ?: return Folder(currentId, emptyMap())
        }
        return Folder(currentId, current)
    }

    /** The part of the track's folder that sits below the granted root, if any. */
    private fun segments(): List<String> {
        val path = folderPath.trim('/').split('/').filter { it.isNotEmpty() }
        if (path.isEmpty()) return emptyList()
        // A tree root has a document id like "primary:Music/Albums"; the folder below it is what
        // remains of the track's folder once the root's own path is removed.
        val rootId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            return emptyList()
        }
        val rootPath = rootId.substringAfter(':', "").trim('/')
        val rootSegments = if (rootPath.isEmpty()) emptyList() else rootPath.split('/')
        if (rootSegments.isEmpty()) return path
        if (path.size >= rootSegments.size && path.take(rootSegments.size).map { it.lowercase() } == rootSegments.map { it.lowercase() }) {
            return path.drop(rootSegments.size)
        }
        // The grant is a folder inside the track's folder (an album itself, say): nothing to walk.
        return emptyList()
    }

    private fun children(documentId: String): Map<String, Uri>? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val found = LinkedHashMap<String, Uri>()
        return try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    found[name] = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                }
                found
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun documentIdOf(uri: Uri): String? = try {
        DocumentsContract.getDocumentId(uri)
    } catch (e: Exception) {
        null
    }
}
