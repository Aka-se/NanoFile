package com.example.data

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.R
import com.example.model.FileFormatting
import java.io.File
import java.io.FileNotFoundException

/**
 * Exposes the Folio local workspace to Android and Samsung system file pickers,
 * enabling other apps to pick project attachments directly from 简匣.
 */
class FolioDocumentsProvider : DocumentsProvider() {

    private val defaultRootProjection = arrayOf(
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY,
        Root.COLUMN_DOCUMENT_ID,
        Root.COLUMN_MIME_TYPES
    )

    private val defaultDocumentProjection = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE
    )

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val ctx = context ?: return MatrixCursor(projection ?: defaultRootProjection)
        val rootDir = WorkspaceSeeder.workspaceRoot(ctx)
        val result = MatrixCursor(projection ?: defaultRootProjection)
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(Root.COLUMN_TITLE, ctx.getString(R.string.app_name))
            add(Root.COLUMN_SUMMARY, ctx.getString(R.string.workspace_root_name))
            add(Root.COLUMN_DOCUMENT_ID, getDocIdForFile(rootDir))
            add(Root.COLUMN_MIME_TYPES, "*/*")
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        includeFile(result, getFileForDocId(documentId))
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        val parent = getFileForDocId(parentDocumentId)
        parent.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() })
            ?.forEach { file -> includeFile(result, file) }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val file = getFileForDocId(documentId)
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, accessMode)
    }

    private fun includeFile(result: MatrixCursor, file: File) {
        val mimeType = if (file.isDirectory) Document.MIME_TYPE_DIR else FileFormatting.guessMimeType(file.name)
        var flags = 0
        if (file.isDirectory && file.canWrite()) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE
        }
        result.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, getDocIdForFile(file))
            add(Document.COLUMN_DISPLAY_NAME, if (file == getRootFile()) "项目工作区" else file.name)
            add(Document.COLUMN_SIZE, file.length())
            add(Document.COLUMN_MIME_TYPE, mimeType)
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun getRootFile(): File {
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        return WorkspaceSeeder.workspaceRoot(ctx)
    }

    private fun getDocIdForFile(file: File): String {
        val rootPath = getRootFile().canonicalPath
        val filePath = file.canonicalPath
        val rel = if (filePath == rootPath) "" else filePath.removePrefix(rootPath).removePrefix("/")
        return "$ROOT_ID:$rel"
    }

    private fun getFileForDocId(docId: String): File {
        val root = getRootFile()
        val rel = docId.substringAfter("$ROOT_ID:", "")
        if (rel.isEmpty()) return root
        val target = File(root, rel).canonicalFile
        if (!target.path.startsWith(root.canonicalPath)) {
            throw FileNotFoundException("Invalid document path")
        }
        if (!target.exists()) throw FileNotFoundException("Missing file for $docId")
        return target
    }

    companion object {
        private const val ROOT_ID = "folio_workspace"
    }
}
