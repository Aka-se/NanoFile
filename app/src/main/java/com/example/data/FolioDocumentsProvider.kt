package com.example.data

import android.database.Cursor
import android.database.MatrixCursor
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.R
import com.example.model.FileFormatting
import java.io.File
import java.io.FileNotFoundException

/**
 * Exposes both the Folio workspace and (when full-storage access is granted) the device's
 * full internal storage to Android and Samsung system file pickers, so other apps can
 * pick attachments directly through 简匣.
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
        val workspaceDir = WorkspaceSeeder.workspaceRoot(ctx)
        val result = MatrixCursor(projection ?: defaultRootProjection)

        // Root 1: 简匣项目工作区
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_WORKSPACE)
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(Root.COLUMN_TITLE, ctx.getString(R.string.app_name))
            add(Root.COLUMN_SUMMARY, ctx.getString(R.string.workspace_root_name))
            add(Root.COLUMN_DOCUMENT_ID, getDocIdForFile(ROOT_WORKSPACE, workspaceDir))
            add(Root.COLUMN_MIME_TYPES, "*/*")
        }

        // Root 2: 手机内部存储 (exposed automatically when All Files Access is granted)
        val deviceRoot = Environment.getExternalStorageDirectory()
        val hasDeviceAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            deviceRoot.canRead()
        }
        if (hasDeviceAccess && deviceRoot.exists() && deviceRoot.canRead()) {
            result.newRow().apply {
                add(Root.COLUMN_ROOT_ID, ROOT_DEVICE)
                add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_LOCAL_ONLY)
                add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                add(Root.COLUMN_TITLE, "${ctx.getString(R.string.app_name)} · 内部存储")
                add(Root.COLUMN_SUMMARY, "手机内部存储完整目录")
                add(Root.COLUMN_DOCUMENT_ID, getDocIdForFile(ROOT_DEVICE, deviceRoot))
                add(Root.COLUMN_MIME_TYPES, "*/*")
            }
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        val (rootId, file) = resolveDocId(documentId)
        includeFile(result, rootId, file)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        val (rootId, parent) = resolveDocId(parentDocumentId)
        parent.listFiles()
            ?.filterNot { it.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() })
            ?.forEach { file -> includeFile(result, rootId, file) }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val (_, file) = resolveDocId(documentId)
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, accessMode)
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        val (rootId, parent) = resolveDocId(parentDocumentId)
        val sanitized = displayName.replace('/', '_').trim().ifBlank { "新建文件" }
        val target = File(parent, sanitized)
        val rootDir = getRootFile(rootId)
        if (!target.canonicalPath.startsWith(rootDir.canonicalPath)) {
            throw FileNotFoundException("Invalid target path")
        }
        val ok = if (mimeType == Document.MIME_TYPE_DIR) {
            target.mkdirs()
        } else {
            target.createNewFile()
        }
        if (!ok && !target.exists()) {
            throw FileNotFoundException("Failed to create $sanitized")
        }
        return getDocIdForFile(rootId, target)
    }

    override fun deleteDocument(documentId: String) {
        val (rootId, file) = resolveDocId(documentId)
        if (file.canonicalPath == getRootFile(rootId).canonicalPath) {
            throw FileNotFoundException("Cannot delete root directory")
        }
        if (!file.deleteRecursively()) {
            throw FileNotFoundException("Failed to delete $documentId")
        }
    }

    private fun includeFile(result: MatrixCursor, rootId: String, file: File) {
        val mimeType = if (file.isDirectory) Document.MIME_TYPE_DIR else FileFormatting.guessMimeType(file.name)
        var flags = 0
        if (file.isDirectory && file.canWrite()) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE
        }
        val rootFile = getRootFile(rootId)
        val name = when {
            file.canonicalPath == rootFile.canonicalPath && rootId == ROOT_WORKSPACE -> "项目工作区"
            file.canonicalPath == rootFile.canonicalPath && rootId == ROOT_DEVICE -> "手机内部存储"
            else -> file.name
        }
        result.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, getDocIdForFile(rootId, file))
            add(Document.COLUMN_DISPLAY_NAME, name)
            add(Document.COLUMN_SIZE, if (file.isDirectory) 0L else file.length())
            add(Document.COLUMN_MIME_TYPE, mimeType)
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun getRootFile(rootId: String): File {
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        return when (rootId) {
            ROOT_DEVICE -> Environment.getExternalStorageDirectory()
            else -> WorkspaceSeeder.workspaceRoot(ctx)
        }
    }

    private fun getDocIdForFile(rootId: String, file: File): String {
        val rootPath = getRootFile(rootId).canonicalPath
        val filePath = file.canonicalPath
        val rel = if (filePath == rootPath) "" else filePath.removePrefix(rootPath).removePrefix("/")
        return "$rootId:$rel"
    }

    private fun resolveDocId(docId: String): Pair<String, File> {
        val rootId = if (docId.startsWith("$ROOT_DEVICE:")) ROOT_DEVICE else ROOT_WORKSPACE
        val root = getRootFile(rootId)
        val rel = docId.substringAfter("$rootId:", "")
        if (rel.isEmpty()) return rootId to root
        val target = File(root, rel).canonicalFile
        if (!target.path.startsWith(root.canonicalPath)) {
            throw FileNotFoundException("Invalid document path")
        }
        if (!target.exists()) throw FileNotFoundException("Missing file for $docId")
        return rootId to target
    }

    companion object {
        private const val ROOT_WORKSPACE = "folio_workspace"
        private const val ROOT_DEVICE = "folio_device_storage"
    }
}
