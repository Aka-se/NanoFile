package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.model.BreadcrumbSegment
import com.example.model.DirectoryTreeEntry
import com.example.model.FileCategory
import com.example.model.FileDetailsMeta
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.FolderPeekItem
import com.example.model.FolderSummary
import com.example.model.MountedFolder
import com.example.model.SearchScope
import com.example.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale

class FileRepository(private val context: Context) {

    companion object {
        private const val LOCAL_PREFIX = "local:"
        private const val SAF_PREFIX = "saf:"

        fun localId(file: File): String = "$LOCAL_PREFIX${file.absolutePath}"
        fun safId(uri: Uri): String = "$SAF_PREFIX$uri"
        fun isLocalId(id: String): Boolean = id.startsWith(LOCAL_PREFIX)
        fun isSafId(id: String): Boolean = id.startsWith(SAF_PREFIX)
        fun pathFromLocalId(id: String): String = id.removePrefix(LOCAL_PREFIX)
        fun uriFromSafId(id: String): Uri = Uri.parse(id.removePrefix(SAF_PREFIX))
    }

    val workspaceRootFile: File
        get() = WorkspaceSeeder.workspaceRoot(context)

    val workspaceRootId: String
        get() = localId(workspaceRootFile)

    suspend fun getNodeById(id: String, mountedFolders: List<MountedFolder>): FileNode? =
        withContext(Dispatchers.IO) {
            if (isLocalId(id)) {
                val file = File(pathFromLocalId(id))
                if (!file.exists()) return@withContext null
                fileToNode(file, includeSummary = file.isDirectory)
            } else if (isSafId(id)) {
                val uri = uriFromSafId(id)
                val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext null
                documentToNode(doc, mountedFolders, includeSummary = doc.isDirectory)
            } else {
                null
            }
        }

    suspend fun listChildren(folderId: String, mountedFolders: List<MountedFolder>): List<FileNode> =
        withContext(Dispatchers.IO) {
            if (isLocalId(folderId)) {
                val dir = File(pathFromLocalId(folderId))
                if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
                dir.listFiles()
                    ?.filter { !it.name.startsWith(".") }
                    ?.map { file -> fileToNode(file, includeSummary = file.isDirectory) }
                    ?: emptyList()
            } else if (isSafId(folderId)) {
                val uri = uriFromSafId(folderId)
                val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList()
                if (!doc.isDirectory) return@withContext emptyList()
                doc.listFiles()
                    .filter { !(it.name ?: "").startsWith(".") }
                    .map { child -> documentToNode(child, mountedFolders, includeSummary = child.isDirectory) }
            } else {
                emptyList()
            }
        }

    suspend fun listSiblingFolders(folderId: String, mountedFolders: List<MountedFolder>): List<FileNode> =
        withContext(Dispatchers.IO) {
            if (isLocalId(folderId)) {
                val dir = File(pathFromLocalId(folderId))
                val rootPath = workspaceRootFile.canonicalPath
                if (dir.canonicalPath == rootPath) {
                    // At workspace root: siblings are top-level workspace projects + mounted folders
                    val mountedNodes = mountedFolders.mapNotNull { mount ->
                        val doc = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                        doc?.takeIf { it.exists() }?.let { documentToNode(it, mountedFolders, includeSummary = false, overrideName = mount.displayName) }
                    }
                    val rootNode = fileToNode(workspaceRootFile, includeSummary = false)
                    return@withContext listOf(rootNode) + mountedNodes
                }
                val parent = dir.parentFile ?: return@withContext emptyList()
                parent.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?.map { fileToNode(it, includeSummary = true) }
                    ?: emptyList()
            } else if (isSafId(folderId)) {
                val uri = uriFromSafId(folderId)
                val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList()
                val parent = doc.parentFile
                if (parent == null) {
                    val mountedNodes = mountedFolders.mapNotNull { mount ->
                        val tree = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                        tree?.takeIf { it.exists() }?.let { documentToNode(it, mountedFolders, includeSummary = false, overrideName = mount.displayName) }
                    }
                    return@withContext listOf(fileToNode(workspaceRootFile, includeSummary = false)) + mountedNodes
                }
                parent.listFiles()
                    .filter { it.isDirectory && !(it.name ?: "").startsWith(".") }
                    .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                    .map { documentToNode(it, mountedFolders, includeSummary = true) }
            } else {
                emptyList()
            }
        }

    suspend fun getBreadcrumbs(folderId: String, mountedFolders: List<MountedFolder>): List<BreadcrumbSegment> =
        withContext(Dispatchers.IO) {
            if (isLocalId(folderId)) {
                val rootCanonical = workspaceRootFile.canonicalPath
                var current: File? = File(pathFromLocalId(folderId))
                val segments = mutableListOf<BreadcrumbSegment>()
                while (current != null) {
                    val canonical = current.canonicalPath
                    val isRoot = canonical == rootCanonical
                    segments.add(
                        BreadcrumbSegment(
                            id = localId(current),
                            label = if (isRoot) "项目工作区" else current.name,
                            source = StorageSource.WORKSPACE,
                            localPath = current.absolutePath
                        )
                    )
                    if (isRoot) break
                    current = current.parentFile
                }
                segments.reversed()
            } else if (isSafId(folderId)) {
                val uri = uriFromSafId(folderId)
                val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList()
                val segments = mutableListOf<BreadcrumbSegment>()
                var cursor: DocumentFile? = doc
                var guard = 0
                while (cursor != null && guard < 16) {
                    val cUri = cursor.uri
                    val mountMatch = mountedFolders.firstOrNull { it.uriString == cUri.toString() }
                    segments.add(
                        BreadcrumbSegment(
                            id = safId(cUri),
                            label = mountMatch?.displayName ?: cursor.name ?: "本机目录",
                            source = StorageSource.SAF_MOUNT,
                            contentUri = cUri
                        )
                    )
                    cursor = cursor.parentFile
                    guard++
                }
                segments.reversed()
            } else {
                emptyList()
            }
        }

    suspend fun buildDirectoryTree(
        expandedIds: Set<String>,
        currentFolderId: String,
        pinnedIds: Set<String>,
        mountedFolders: List<MountedFolder>
    ): List<DirectoryTreeEntry> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<DirectoryTreeEntry>()

        // Local workspace tree
        val rootFile = workspaceRootFile
        val rootNode = fileToNode(rootFile, includeSummary = true)
        val rootId = rootNode.id
        val rootSubdirs = rootFile.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?: emptyList()
        val rootExpanded = rootId in expandedIds || true // Always keep workspace root expanded for immediate visibility

        entries.add(
            DirectoryTreeEntry(
                node = rootNode,
                depth = 0,
                hasSubfolders = rootSubdirs.isNotEmpty(),
                isExpanded = rootExpanded,
                isCurrent = currentFolderId == rootId,
                isPinned = rootId in pinnedIds
            )
        )

        if (rootExpanded) {
            fun traverseLocal(dir: File, depth: Int) {
                val children = dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?: return
                for (child in children) {
                    val childId = localId(child)
                    val grandSubdirs = child.listFiles()?.any { it.isDirectory && !it.name.startsWith(".") } == true
                    val isExp = childId in expandedIds
                    entries.add(
                        DirectoryTreeEntry(
                            node = fileToNode(child, includeSummary = true),
                            depth = depth,
                            hasSubfolders = grandSubdirs,
                            isExpanded = isExp,
                            isCurrent = currentFolderId == childId,
                            isPinned = childId in pinnedIds
                        )
                    )
                    if (isExp && depth < 5) {
                        traverseLocal(child, depth + 1)
                    }
                }
            }
            traverseLocal(rootFile, 1)
        }

        // Mounted SAF trees
        for (mount in mountedFolders) {
            val treeUri = Uri.parse(mount.uriString)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: continue
            if (!rootDoc.exists()) continue
            val mId = safId(rootDoc.uri)
            val isExp = mId in expandedIds
            val subDocs = rootDoc.listFiles().filter { it.isDirectory && !(it.name ?: "").startsWith(".") }
            entries.add(
                DirectoryTreeEntry(
                    node = documentToNode(rootDoc, mountedFolders, includeSummary = true, overrideName = mount.displayName),
                    depth = 0,
                    hasSubfolders = subDocs.isNotEmpty(),
                    isExpanded = isExp,
                    isCurrent = currentFolderId == mId,
                    isPinned = mId in pinnedIds
                )
            )
            if (isExp) {
                fun traverseSaf(parentDoc: DocumentFile, depth: Int) {
                    val children = parentDoc.listFiles()
                        .filter { it.isDirectory && !(it.name ?: "").startsWith(".") }
                        .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                    for (child in children) {
                        val cId = safId(child.uri)
                        val hasGrand = child.listFiles().any { it.isDirectory }
                        val childExp = cId in expandedIds
                        entries.add(
                            DirectoryTreeEntry(
                                node = documentToNode(child, mountedFolders, includeSummary = true),
                                depth = depth,
                                hasSubfolders = hasGrand,
                                isExpanded = childExp,
                                isCurrent = currentFolderId == cId,
                                isPinned = cId in pinnedIds
                            )
                        )
                        if (childExp && depth < 4) {
                            traverseSaf(child, depth + 1)
                        }
                    }
                }
                traverseSaf(rootDoc, 1)
            }
        }

        entries
    }

    suspend fun searchNodes(
        query: String,
        scope: SearchScope,
        currentFolderId: String,
        categoryFilter: FileCategory,
        mountedFolders: List<MountedFolder>
    ): List<FileNode> = withContext(Dispatchers.IO) {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        val results = mutableListOf<FileNode>()

        when (scope) {
            SearchScope.CURRENT_FOLDER -> {
                results.addAll(listChildren(currentFolderId, mountedFolders))
            }
            SearchScope.CURRENT_PROJECT -> {
                val projectRootId = resolveProjectRootId(currentFolderId, mountedFolders)
                collectRecursive(projectRootId, mountedFolders, results, maxDepth = 6)
            }
            SearchScope.ALL_LOCATIONS -> {
                collectRecursive(workspaceRootId, mountedFolders, results, maxDepth = 6)
                for (mount in mountedFolders) {
                    val doc = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                    if (doc != null && doc.exists()) {
                        collectRecursive(safId(doc.uri), mountedFolders, results, maxDepth = 4)
                    }
                }
            }
        }

        results.filter { node ->
            val matchesQuery = trimmed.isEmpty() ||
                node.name.lowercase(Locale.ROOT).contains(trimmed) ||
                node.relativePath.lowercase(Locale.ROOT).contains(trimmed) ||
                (node.textPreviewSnippet?.lowercase(Locale.ROOT)?.contains(trimmed) == true)
            val matchesCategory = when {
                categoryFilter == FileCategory.ALL -> true
                node.isDirectory -> trimmed.isNotEmpty() && matchesQuery && categoryFilter == FileCategory.ALL
                else -> node.category == categoryFilter
            }
            matchesQuery && matchesCategory
        }
    }

    suspend fun listAllDestinationFolders(mountedFolders: List<MountedFolder>): List<Pair<FileNode, Int>> =
        withContext(Dispatchers.IO) {
            val list = mutableListOf<Pair<FileNode, Int>>()
            fun walkLocal(dir: File, depth: Int) {
                list.add(fileToNode(dir, includeSummary = false) to depth)
                dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?.forEach { walkLocal(it, depth + 1) }
            }
            walkLocal(workspaceRootFile, 0)

            for (mount in mountedFolders) {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString)) ?: continue
                if (!tree.exists()) continue
                list.add(documentToNode(tree, mountedFolders, includeSummary = false, overrideName = mount.displayName) to 0)
                tree.listFiles()
                    .filter { it.isDirectory && !(it.name ?: "").startsWith(".") }
                    .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                    .forEach { child ->
                        list.add(documentToNode(child, mountedFolders, includeSummary = false) to 1)
                    }
            }
            list
        }

    suspend fun createFolder(parentId: String, name: String, mountedFolders: List<MountedFolder>): Result<FileNode> =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim().replace("/", "_")
            if (cleanName.isEmpty()) return@withContext Result.failure(IllegalArgumentException("文件夹名称不能为空"))
            try {
                if (isLocalId(parentId)) {
                    val parent = File(pathFromLocalId(parentId))
                    val target = uniqueLocalFile(parent, cleanName, isDir = true)
                    if (!target.mkdirs()) return@withContext Result.failure(IllegalStateException("创建文件夹失败"))
                    Result.success(fileToNode(target, includeSummary = true))
                } else {
                    val parentDoc = resolveSafDocument(uriFromSafId(parentId), mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问当前挂载目录"))
                    val created = parentDoc.createDirectory(cleanName)
                        ?: return@withContext Result.failure(IllegalStateException("挂载目录创建失败"))
                    Result.success(documentToNode(created, mountedFolders, includeSummary = true))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun createTextFile(
        parentId: String,
        rawName: String,
        content: String,
        mountedFolders: List<MountedFolder>
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        val base = rawName.trim().replace("/", "_")
        if (base.isEmpty()) return@withContext Result.failure(IllegalArgumentException("文件名不能为空"))
        val fileName = if (base.contains('.')) base else "$base.md"
        try {
            if (isLocalId(parentId)) {
                val parent = File(pathFromLocalId(parentId))
                val target = uniqueLocalFile(parent, fileName, isDir = false)
                target.writeText(content, Charsets.UTF_8)
                Result.success(fileToNode(target, includeSummary = false))
            } else {
                val parentDoc = resolveSafDocument(uriFromSafId(parentId), mountedFolders)
                    ?: return@withContext Result.failure(IllegalStateException("无法访问当前目录"))
                val mime = FileFormatting.guessMimeType(fileName)
                val created = parentDoc.createFile(mime, fileName)
                    ?: return@withContext Result.failure(IllegalStateException("新建文档失败"))
                context.contentResolver.openOutputStream(created.uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                Result.success(documentToNode(created, mountedFolders, includeSummary = false))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renameNode(node: FileNode, newName: String, mountedFolders: List<MountedFolder>): Result<FileNode> =
        withContext(Dispatchers.IO) {
            val clean = newName.trim().replace("/", "_")
            if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("名称不能为空"))
            try {
                if (node.localPath != null) {
                    val src = File(node.localPath)
                    val dst = File(src.parentFile, clean)
                    if (dst.exists()) return@withContext Result.failure(IllegalStateException("同名项目已存在"))
                    if (!src.renameTo(dst)) return@withContext Result.failure(IllegalStateException("重命名失败"))
                    Result.success(fileToNode(dst, includeSummary = dst.isDirectory))
                } else if (node.contentUri != null) {
                    val doc = resolveSafDocument(node.contentUri, mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问文件"))
                    if (!doc.renameTo(clean)) return@withContext Result.failure(IllegalStateException("重命名失败"))
                    Result.success(documentToNode(doc, mountedFolders, includeSummary = doc.isDirectory))
                } else {
                    Result.failure(IllegalStateException("无效的文件路径"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun deleteNode(node: FileNode, mountedFolders: List<MountedFolder>): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                if (node.localPath != null) {
                    val f = File(node.localPath)
                    if (f.canonicalPath == workspaceRootFile.canonicalPath) {
                        return@withContext Result.failure(IllegalStateException("无法删除根目录"))
                    }
                    val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                    if (!ok) Result.failure(IllegalStateException("删除失败")) else Result.success(Unit)
                } else if (node.contentUri != null) {
                    val doc = resolveSafDocument(node.contentUri, mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("找不到文件"))
                    if (!doc.delete()) Result.failure(IllegalStateException("删除失败")) else Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("无效节点"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun copyNode(
        node: FileNode,
        targetFolderId: String,
        mountedFolders: List<MountedFolder>
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        try {
            if (node.localPath != null && isLocalId(targetFolderId)) {
                val src = File(node.localPath)
                val targetDir = File(pathFromLocalId(targetFolderId))
                if (src.isDirectory && targetDir.canonicalPath.startsWith(src.canonicalPath)) {
                    return@withContext Result.failure(IllegalStateException("不能复制到自身子目录中"))
                }
                val dst = uniqueLocalFile(targetDir, src.name, src.isDirectory)
                if (src.isDirectory) {
                    src.copyRecursively(dst, overwrite = false)
                } else {
                    src.copyTo(dst, overwrite = false)
                }
                return@withContext Result.success(fileToNode(dst, includeSummary = dst.isDirectory))
            }

            // Cross-storage or SAF single-file copy
            if (node.isDirectory) {
                return@withContext Result.failure(IllegalStateException("跨存储复制暂仅支持单个或多个文件"))
            }
            val input = openNodeInputStream(node)
                ?: return@withContext Result.failure(IllegalStateException("无法读取源文件"))
            input.use { stream ->
                if (isLocalId(targetFolderId)) {
                    val targetDir = File(pathFromLocalId(targetFolderId))
                    val dst = uniqueLocalFile(targetDir, node.name, isDir = false)
                    dst.outputStream().use { out -> stream.copyTo(out) }
                    Result.success(fileToNode(dst, includeSummary = false))
                } else {
                    val targetDoc = resolveSafDocument(uriFromSafId(targetFolderId), mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问目标目录"))
                    val created = targetDoc.createFile(node.mimeType, node.name)
                        ?: return@withContext Result.failure(IllegalStateException("目标目录创建文件失败"))
                    context.contentResolver.openOutputStream(created.uri)?.use { out ->
                        stream.copyTo(out)
                    }
                    Result.success(documentToNode(created, mountedFolders, includeSummary = false))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun moveNode(
        node: FileNode,
        targetFolderId: String,
        mountedFolders: List<MountedFolder>
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        if (node.parentId == targetFolderId) {
            return@withContext Result.failure(IllegalStateException("文件已在该目录中"))
        }
        val copied = copyNode(node, targetFolderId, mountedFolders)
        if (copied.isFailure) return@withContext copied
        val deleted = deleteNode(node, mountedFolders)
        if (deleted.isFailure) return@withContext Result.failure(deleted.exceptionOrNull() ?: IllegalStateException("移动后清理失败"))
        copied
    }

    suspend fun importUriToFolder(
        sourceUri: Uri,
        targetFolderId: String,
        mountedFolders: List<MountedFolder>
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        try {
            val displayName = queryUriDisplayName(sourceUri)
                ?: "导入文件_${System.currentTimeMillis() % 10000}"
            val mime = context.contentResolver.getType(sourceUri) ?: FileFormatting.guessMimeType(displayName)
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(IllegalStateException("无法读取所选文件"))
            input.use { stream ->
                if (isLocalId(targetFolderId)) {
                    val dir = File(pathFromLocalId(targetFolderId))
                    val dst = uniqueLocalFile(dir, displayName, isDir = false)
                    dst.outputStream().use { out -> stream.copyTo(out) }
                    Result.success(fileToNode(dst, includeSummary = false))
                } else {
                    val dirDoc = resolveSafDocument(uriFromSafId(targetFolderId), mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问当前挂载目录"))
                    val created = dirDoc.createFile(mime, displayName)
                        ?: return@withContext Result.failure(IllegalStateException("导入到挂载目录失败"))
                    context.contentResolver.openOutputStream(created.uri)?.use { out ->
                        stream.copyTo(out)
                    }
                    Result.success(documentToNode(created, mountedFolders, includeSummary = false))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readTextContent(node: FileNode): String = withContext(Dispatchers.IO) {
        try {
            openNodeInputStream(node)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val chars = CharArray(65536)
                val count = reader.read(chars)
                if (count > 0) String(chars, 0, count) else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun saveTextContent(node: FileNode, newText: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (node.localPath != null) {
                File(node.localPath).writeText(newText, Charsets.UTF_8)
                Result.success(Unit)
            } else if (node.contentUri != null) {
                context.contentResolver.openOutputStream(node.contentUri, "wt")?.use { out ->
                    out.write(newText.toByteArray(Charsets.UTF_8))
                }
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("无法写入该文件"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readCsvRows(node: FileNode, maxRows: Int = 200): List<List<String>> = withContext(Dispatchers.IO) {
        val text = readTextContent(node)
        parseDelimitedRows(text, isTsv = node.extension == "tsv", maxRows = maxRows)
    }

    suspend fun loadFileDetailsMeta(node: FileNode): FileDetailsMeta = withContext(Dispatchers.IO) {
        when (node.category) {
            FileCategory.IMAGE -> {
                val dim = ThumbnailCache.getImageDimensions(context, node.localPath, node.contentUri)
                FileDetailsMeta(imageWidth = dim?.first, imageHeight = dim?.second)
            }
            FileCategory.PDF -> {
                val pages = ThumbnailCache.getPdfPageCount(context, node.localPath, node.contentUri)
                FileDetailsMeta(pdfPageCount = pages)
            }
            FileCategory.TEXT -> {
                val text = readTextContent(node)
                FileDetailsMeta(textLineCount = if (text.isEmpty()) 0 else text.lines().size)
            }
            FileCategory.TABLE -> {
                val rows = readCsvRows(node, maxRows = 500)
                FileDetailsMeta(
                    tableRowCount = rows.size,
                    tableColumnCount = rows.maxOfOrNull { it.size } ?: 0
                )
            }
            else -> FileDetailsMeta()
        }
    }

    fun getShareableUri(node: FileNode): Uri? {
        return when {
            node.localPath != null -> {
                val file = File(node.localPath)
                if (!file.exists()) return null
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
            node.contentUri != null -> node.contentUri
            else -> null
        }
    }

    fun resolveProjectRootId(folderId: String, mountedFolders: List<MountedFolder>): String {
        if (isLocalId(folderId)) {
            val rootPath = workspaceRootFile.canonicalPath
            val file = File(pathFromLocalId(folderId))
            val canonical = file.canonicalPath
            if (canonical == rootPath || !canonical.startsWith(rootPath)) return workspaceRootId
            val rel = canonical.removePrefix(rootPath).removePrefix("/")
            val topSegment = rel.substringBefore('/')
            val projectDir = File(workspaceRootFile, topSegment)
            return if (projectDir.exists() && projectDir.isDirectory) localId(projectDir) else workspaceRootId
        } else if (isSafId(folderId)) {
            val uriStr = folderId.removePrefix(SAF_PREFIX)
            val matchedMount = mountedFolders.firstOrNull { uriStr.startsWith(it.uriString) }
            return if (matchedMount != null) "$SAF_PREFIX${matchedMount.uriString}" else folderId
        }
        return workspaceRootId
    }

    private fun collectRecursive(
        folderId: String,
        mountedFolders: List<MountedFolder>,
        out: MutableList<FileNode>,
        maxDepth: Int,
        depth: Int = 0
    ) {
        if (depth > maxDepth) return
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            dir.listFiles()?.filter { !it.name.startsWith(".") }?.forEach { f ->
                out.add(fileToNode(f, includeSummary = f.isDirectory))
                if (f.isDirectory) {
                    collectRecursive(localId(f), mountedFolders, out, maxDepth, depth + 1)
                }
            }
        } else if (isSafId(folderId)) {
            val doc = resolveSafDocument(uriFromSafId(folderId), mountedFolders) ?: return
            doc.listFiles().filter { !(it.name ?: "").startsWith(".") }.forEach { child ->
                out.add(documentToNode(child, mountedFolders, includeSummary = child.isDirectory))
                if (child.isDirectory) {
                    collectRecursive(safId(child.uri), mountedFolders, out, maxDepth, depth + 1)
                }
            }
        }
    }

    private fun fileToNode(file: File, includeSummary: Boolean): FileNode {
        val isRoot = file.canonicalPath == workspaceRootFile.canonicalPath
        val displayName = if (isRoot) "项目工作区" else file.name
        val relPath = computeLocalRelativePath(file)
        val mime = if (file.isDirectory) "vnd.android.document/directory" else FileFormatting.guessMimeType(file.name)
        val cat = if (file.isDirectory) FileCategory.ALL else FileFormatting.categorizeFile(file.name, mime)

        val summary = if (file.isDirectory && includeSummary) buildLocalFolderSummary(file) else null
        val snippet = if (!file.isDirectory && cat == FileCategory.TEXT) readShortTextSnippet(file) else null
        val tableRows = if (!file.isDirectory && cat == FileCategory.TABLE) readShortTablePreview(file) else null

        return FileNode(
            id = localId(file),
            name = displayName,
            isDirectory = file.isDirectory,
            category = cat,
            mimeType = mime,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            lastModified = file.lastModified(),
            source = StorageSource.WORKSPACE,
            localPath = file.absolutePath,
            contentUri = null,
            parentId = if (isRoot) null else file.parentFile?.let { localId(it) },
            relativePath = relPath,
            folderSummary = summary,
            textPreviewSnippet = snippet,
            tablePreviewRows = tableRows
        )
    }

    private fun buildLocalFolderSummary(dir: File): FolderSummary {
        val children = dir.listFiles()?.filter { !it.name.startsWith(".") } ?: emptyList()
        var subCount = 0
        var imgCount = 0
        var pdfCount = 0
        var docCount = 0
        var tableCount = 0
        val peekCandidates = mutableListOf<FolderPeekItem>()

        // First collect direct children (prioritize images, then PDFs, then tables/docs)
        val directFiles = mutableListOf<File>()
        val nestedDirs = mutableListOf<File>()
        for (child in children) {
            if (child.isDirectory) {
                subCount++
                nestedDirs.add(child)
            } else {
                directFiles.add(child)
                when (FileFormatting.categorizeFile(child.name, FileFormatting.guessMimeType(child.name))) {
                    FileCategory.IMAGE -> imgCount++
                    FileCategory.PDF -> pdfCount++
                    FileCategory.TABLE -> tableCount++
                    FileCategory.TEXT -> docCount++
                    else -> docCount++
                }
            }
        }

        val prioritized = directFiles.sortedWith(
            compareBy<File> { filePriority(FileFormatting.categorizeFile(it.name, FileFormatting.guessMimeType(it.name))) }
                .thenByDescending { it.lastModified() }
        )
        for (f in prioritized.take(3)) {
            val cat = FileFormatting.categorizeFile(f.name, FileFormatting.guessMimeType(f.name))
            peekCandidates.add(
                FolderPeekItem(
                    id = localId(f),
                    name = f.name,
                    category = cat,
                    localPath = f.absolutePath,
                    snippet = if (cat == FileCategory.TEXT || cat == FileCategory.TABLE) readShortTextSnippet(f, 80) else null
                )
            )
        }

        // If a project folder mainly contains subfolders (e.g. 01_静安艺术馆), peek 1 level deeper for images/PDFs so the glass folder always shows rich real content!
        if (peekCandidates.size < 3 && nestedDirs.isNotEmpty()) {
            val deepFiles = nestedDirs.flatMap { sub ->
                sub.listFiles()?.filter { it.isFile && !it.name.startsWith(".") } ?: emptyList()
            }.sortedWith(
                compareBy<File> { filePriority(FileFormatting.categorizeFile(it.name, FileFormatting.guessMimeType(it.name))) }
                    .thenByDescending { it.lastModified() }
            )
            for (f in deepFiles) {
                if (peekCandidates.size >= 3) break
                val cat = FileFormatting.categorizeFile(f.name, FileFormatting.guessMimeType(f.name))
                peekCandidates.add(
                    FolderPeekItem(
                        id = localId(f),
                        name = f.name,
                        category = cat,
                        localPath = f.absolutePath,
                        snippet = if (cat == FileCategory.TEXT || cat == FileCategory.TABLE) readShortTextSnippet(f, 80) else null
                    )
                )
            }
        }

        val tag = deriveFolderCategoryTag(dir.name, imgCount, pdfCount, tableCount, docCount, subCount)

        return FolderSummary(
            totalItems = children.size,
            subfolderCount = subCount,
            imageCount = imgCount,
            pdfCount = pdfCount,
            docCount = docCount,
            tableCount = tableCount,
            peekItems = peekCandidates,
            categoryTag = tag
        )
    }

    private fun documentToNode(
        doc: DocumentFile,
        mountedFolders: List<MountedFolder>,
        includeSummary: Boolean,
        overrideName: String? = null
    ): FileNode {
        val name = overrideName ?: doc.name ?: "未命名"
        val mime = if (doc.isDirectory) "vnd.android.document/directory" else (doc.type ?: FileFormatting.guessMimeType(name))
        val cat = if (doc.isDirectory) FileCategory.ALL else FileFormatting.categorizeFile(name, mime)
        val summary = if (doc.isDirectory && includeSummary) buildSafFolderSummary(doc) else null
        val snippet = if (!doc.isDirectory && cat == FileCategory.TEXT) readShortSafSnippet(doc.uri) else null
        val tableRows = if (!doc.isDirectory && cat == FileCategory.TABLE) readShortSafTablePreview(doc.uri, name) else null

        val parentDoc = doc.parentFile
        return FileNode(
            id = safId(doc.uri),
            name = name,
            isDirectory = doc.isDirectory,
            category = cat,
            mimeType = mime,
            sizeBytes = if (doc.isDirectory) 0L else doc.length(),
            lastModified = doc.lastModified(),
            source = StorageSource.SAF_MOUNT,
            localPath = null,
            contentUri = doc.uri,
            parentId = parentDoc?.let { safId(it.uri) },
            relativePath = name,
            folderSummary = summary,
            textPreviewSnippet = snippet,
            tablePreviewRows = tableRows
        )
    }

    private fun buildSafFolderSummary(dir: DocumentFile): FolderSummary {
        val children = dir.listFiles().filter { !(it.name ?: "").startsWith(".") }
        var subCount = 0
        var imgCount = 0
        var pdfCount = 0
        var docCount = 0
        var tableCount = 0
        val files = mutableListOf<DocumentFile>()

        for (child in children) {
            if (child.isDirectory) {
                subCount++
            } else {
                files.add(child)
                val cat = FileFormatting.categorizeFile(child.name ?: "", child.type ?: "")
                when (cat) {
                    FileCategory.IMAGE -> imgCount++
                    FileCategory.PDF -> pdfCount++
                    FileCategory.TABLE -> tableCount++
                    else -> docCount++
                }
            }
        }

        val peekItems = files
            .sortedWith(
                compareBy<DocumentFile> { filePriority(FileFormatting.categorizeFile(it.name ?: "", it.type ?: "")) }
                    .thenByDescending { it.lastModified() }
            )
            .take(3)
            .map { f ->
                val cat = FileFormatting.categorizeFile(f.name ?: "", f.type ?: "")
                FolderPeekItem(
                    id = safId(f.uri),
                    name = f.name ?: "文件",
                    category = cat,
                    contentUri = f.uri
                )
            }

        val tag = deriveFolderCategoryTag(dir.name ?: "", imgCount, pdfCount, tableCount, docCount, subCount)

        return FolderSummary(
            totalItems = children.size,
            subfolderCount = subCount,
            imageCount = imgCount,
            pdfCount = pdfCount,
            docCount = docCount,
            tableCount = tableCount,
            peekItems = peekItems,
            categoryTag = tag
        )
    }

    private fun deriveFolderCategoryTag(
        name: String,
        img: Int,
        pdf: Int,
        table: Int,
        doc: Int,
        sub: Int
    ): String {
        return when {
            name.contains("效果") || name.contains("渲染") || name.contains("实拍") -> "图集"
            name.contains("材质") || name.contains("石材") -> "材质"
            name.contains("PDF") || name.contains("汇报") -> "PDF"
            name.contains("施工") || name.contains("节点") -> "施工"
            name.contains("合同") || name.contains("归档") -> "归档"
            img >= pdf && img >= doc && img > 0 -> "影像"
            pdf > 0 && pdf >= doc -> "PDF"
            table > 0 -> "表格"
            sub > 0 && img + pdf + doc + table == 0 -> "项目"
            else -> "资料"
        }
    }

    private fun filePriority(cat: FileCategory): Int = when (cat) {
        FileCategory.IMAGE -> 0
        FileCategory.PDF -> 1
        FileCategory.TABLE -> 2
        FileCategory.TEXT -> 3
        else -> 4
    }

    private fun computeLocalRelativePath(file: File): String {
        val rootPath = workspaceRootFile.canonicalPath
        val path = file.canonicalPath
        if (path == rootPath) return "项目工作区"
        val rel = path.removePrefix(rootPath).removePrefix("/")
        return "项目工作区 / ${rel.replace("/", " / ")}"
    }

    private fun readShortTextSnippet(file: File, maxChars: Int = 180): String {
        return try {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(maxChars)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n).trim() else ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun readShortSafSnippet(uri: Uri, maxChars: Int = 160): String {
        return try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buf = CharArray(maxChars)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n).trim() else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun readShortTablePreview(file: File): List<List<String>> {
        val snippet = readShortTextSnippet(file, 450)
        return parseDelimitedRows(snippet, isTsv = file.extension.equals("tsv", true), maxRows = 4)
    }

    private fun readShortSafTablePreview(uri: Uri, name: String): List<List<String>> {
        val snippet = readShortSafSnippet(uri, 450)
        return parseDelimitedRows(snippet, isTsv = name.endsWith(".tsv", true), maxRows = 4)
    }

    private fun parseDelimitedRows(raw: String, isTsv: Boolean, maxRows: Int): List<List<String>> {
        if (raw.isBlank()) return emptyList()
        val delimiter = if (isTsv) '\t' else ','
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .take(maxRows)
            .map { line -> splitCsvLine(line, delimiter) }
            .toList()
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    result.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        result.add(cur.toString().trim())
        return result
    }

    private fun openNodeInputStream(node: FileNode): InputStream? {
        return when {
            node.localPath != null -> File(node.localPath).takeIf { it.exists() }?.inputStream()
            node.contentUri != null -> context.contentResolver.openInputStream(node.contentUri)
            else -> null
        }
    }

    private fun resolveSafDocument(uri: Uri, mountedFolders: List<MountedFolder>): DocumentFile? {
        val direct = DocumentFile.fromTreeUri(context, uri)
        if (direct != null && direct.exists()) return direct
        val single = DocumentFile.fromSingleUri(context, uri)
        if (single != null && single.exists()) return single
        // Fallback: check mounted trees
        for (m in mountedFolders) {
            if (m.uriString == uri.toString()) {
                return DocumentFile.fromTreeUri(context, Uri.parse(m.uriString))
            }
        }
        return null
    }

    private fun uniqueLocalFile(parent: File, name: String, isDir: Boolean): File {
        var candidate = File(parent, name)
        if (!candidate.exists()) return candidate
        val stem = if (isDir || !name.contains('.')) name else name.substringBeforeLast('.')
        val ext = if (isDir || !name.contains('.')) "" else ".${name.substringAfterLast('.')}"
        var index = 1
        while (candidate.exists()) {
            candidate = File(parent, "${stem}_$index$ext")
            index++
        }
        return candidate
    }

    private fun queryUriDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
