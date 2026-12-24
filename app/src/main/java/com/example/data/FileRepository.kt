package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.model.BreadcrumbSegment
import com.example.model.DirectoryTreeEntry
import com.example.model.DuplicateGroup
import com.example.model.ExtractMode
import com.example.model.FileCategory
import com.example.model.FileDetailsMeta
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.FolderPeekItem
import com.example.model.FolderSpaceStat
import com.example.model.FolderSummary
import com.example.model.MountedFolder
import com.example.model.RecentTimeWindow
import com.example.model.SearchScope
import com.example.model.StorageAnalysisResult
import com.example.model.StorageShortcut
import com.example.model.StorageSource
import com.example.model.StorageUsageSummary
import com.example.model.TrashItem
import com.example.model.ZipEntryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

class FileRepository(private val context: Context) {

    companion object {
        private const val LOCAL_PREFIX = "local:"
        private const val SAF_PREFIX = "saf:"
        private const val MAX_PEEK_SCAN_ENTRIES = 60
        private const val MAX_SEARCH_RESULTS = 150

        fun localId(file: File): String = "$LOCAL_PREFIX${file.absolutePath}"
        fun safId(uri: Uri): String = "$SAF_PREFIX$uri"
        fun isLocalId(id: String): Boolean = id.startsWith(LOCAL_PREFIX)
        fun isSafId(id: String): Boolean = id.startsWith(SAF_PREFIX)
        fun pathFromLocalId(id: String): String = id.removePrefix(LOCAL_PREFIX)
        fun uriFromSafId(id: String): Uri = Uri.parse(id.removePrefix(SAF_PREFIX))
    }

    val trashManager = TrashManager(context)

    // Fast in-memory caches keyed by path + lastModified to eliminate repetitive disk I/O
    private val summaryCache = ConcurrentHashMap<String, FolderSummary>()
    private val snippetCache = ConcurrentHashMap<String, String>()
    private val tablePreviewCache = ConcurrentHashMap<String, List<List<String>>>()
    private val dirListingCache = ConcurrentHashMap<String, Pair<Long, List<FileNode>>>()

    val workspaceRootFile: File
        get() = WorkspaceSeeder.workspaceRoot(context)

    val workspaceRootId: String
        get() = localId(workspaceRootFile)

    val deviceStorageRootFile: File
        get() = Environment.getExternalStorageDirectory()

    val deviceStorageRootId: String
        get() = localId(deviceStorageRootFile)

    private val wsCanonicalPath: String by lazy {
        try { workspaceRootFile.canonicalPath } catch (_: Exception) { workspaceRootFile.absolutePath }
    }

    private val devCanonicalPath: String by lazy {
        try { deviceStorageRootFile.canonicalPath } catch (_: Exception) { deviceStorageRootFile.absolutePath }
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun getDeviceStorageShortcuts(): List<StorageShortcut> {
        if (!hasAllFilesAccess()) return emptyList()
        val root = deviceStorageRootFile
        if (!root.exists() || !root.canRead()) return emptyList()

        val list = mutableListOf(
            StorageShortcut(
                id = localId(root),
                title = "内部存储",
                subtitle = "全部本机文件夹",
                path = root.absolutePath
            )
        )
        val wellKnown = listOf(
            "Download" to ("下载" to "浏览器与接收文件"),
            "Documents" to ("文档" to "本机文档与资料"),
            "DCIM" to ("相册 DCIM" to "相机与截屏图片"),
            "Pictures" to ("图片" to "保存与导出图片")
        )
        for ((dirName, labels) in wellKnown) {
            val dir = File(root, dirName)
            if (dir.exists() && dir.isDirectory && dir.canRead()) {
                list.add(
                    StorageShortcut(
                        id = localId(dir),
                        title = labels.first,
                        subtitle = labels.second,
                        path = dir.absolutePath
                    )
                )
            }
        }
        return list
    }

    fun invalidateCaches() {
        summaryCache.clear()
        snippetCache.clear()
        tablePreviewCache.clear()
        dirListingCache.clear()
    }

    /**
     * Instant O(1) RAM cache lookup for zero-latency folder transitions (Back, breadcrumbs, revisiting).
     */
    fun getCachedListingSync(folderId: String, showHidden: Boolean = false): List<FileNode>? {
        return dirListingCache["$folderId:$showHidden"]?.second
    }

    suspend fun getNodeById(
        id: String,
        mountedFolders: List<MountedFolder>,
        includeSummary: Boolean = true
    ): FileNode? = withContext(Dispatchers.IO) {
        if (isLocalId(id)) {
            val file = File(pathFromLocalId(id))
            if (!file.exists()) return@withContext null
            fileToNode(file, includeSummary = includeSummary && file.isDirectory, includeSnippets = false)
        } else if (isSafId(id)) {
            val uri = uriFromSafId(id)
            val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext null
            documentToNode(doc, includeSummary = includeSummary && doc.isDirectory)
        } else {
            null
        }
    }

    /**
     * Phase 1 ultra-fast listing (~3-8ms): reads ONLY directory entries + O(1) RAM cache hits.
     * Never opens subfolders or reads file contents on the navigation critical path.
     */
    suspend fun listChildrenFast(
        folderId: String,
        mountedFolders: List<MountedFolder>,
        showHidden: Boolean = false
    ): Pair<List<FileNode>, Boolean> = withContext(Dispatchers.IO) {
        val cacheKey = "$folderId:$showHidden"
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList<FileNode>() to false
            val mod = dir.lastModified()
            dirListingCache[cacheKey]?.let { (cachedMod, cachedNodes) ->
                if (cachedMod == mod && cachedNodes.isNotEmpty()) {
                    return@withContext cachedNodes to false
                }
            }
            val files = dir.listFiles() ?: return@withContext emptyList<FileNode>() to false
            var needsEnrichment = false
            val result = ArrayList<FileNode>(files.size)
            for (file in files) {
                val name = file.name
                if (!showHidden && name.startsWith(".")) continue
                val node = fileToNode(file, includeSummary = false, includeSnippets = false, useCacheOnly = true)
                if ((node.isDirectory && node.folderSummary == null && name != "Android") ||
                    (!node.isDirectory && node.category == FileCategory.TEXT && node.textPreviewSnippet == null) ||
                    (!node.isDirectory && node.category == FileCategory.TABLE && node.tablePreviewRows == null)
                ) {
                    needsEnrichment = true
                }
                result.add(node)
            }
            if (!needsEnrichment) {
                dirListingCache[cacheKey] = mod to result
            }
            result to needsEnrichment
        } else if (isSafId(folderId)) {
            dirListingCache[cacheKey]?.let { (_, cachedNodes) ->
                if (cachedNodes.isNotEmpty()) return@withContext cachedNodes to false
            }
            val uri = uriFromSafId(folderId)
            val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList<FileNode>() to false
            if (!doc.isDirectory) return@withContext emptyList<FileNode>() to false
            val children = doc.listFiles().filter { showHidden || !(it.name ?: "").startsWith(".") }
            val result = children.map { child -> documentToNode(child, includeSummary = false) }
            dirListingCache[cacheKey] = System.currentTimeMillis() to result
            result to (children.size <= 24)
        } else {
            emptyList<FileNode>() to false
        }
    }

    /**
     * Phase 2 non-blocking enrichment: fills frosted folder peek previews & text/CSV excerpts
     * in the background after the folder transition animation has already started smoothly.
     */
    suspend fun enrichChildren(
        folderId: String,
        baseNodes: List<FileNode>,
        mountedFolders: List<MountedFolder>,
        showHidden: Boolean = false
    ): List<FileNode> = withContext(Dispatchers.IO) {
        if (baseNodes.isEmpty()) return@withContext baseNodes
        val cacheKey = "$folderId:$showHidden"
        if (isLocalId(folderId)) {
            var enrichedFolders = 0
            var enrichedFiles = 0
            val updated = baseNodes.map { node ->
                val path = node.localPath ?: return@map node
                when {
                    node.isDirectory && node.folderSummary == null && node.name != "Android" && enrichedFolders < 24 -> {
                        enrichedFolders++
                        val file = File(path)
                        node.copy(folderSummary = getCachedLocalFolderSummary(file))
                    }
                    !node.isDirectory && node.category == FileCategory.TEXT && node.textPreviewSnippet == null && enrichedFiles < 36 -> {
                        enrichedFiles++
                        node.copy(textPreviewSnippet = getCachedTextSnippet(File(path)))
                    }
                    !node.isDirectory && node.category == FileCategory.OFFICE && node.textPreviewSnippet == null && enrichedFiles < 36 -> {
                        enrichedFiles++
                        node.copy(textPreviewSnippet = getCachedOfficeSnippet(File(path)))
                    }
                    !node.isDirectory && node.category == FileCategory.CAD && node.textPreviewSnippet == null && enrichedFiles < 36 -> {
                        enrichedFiles++
                        node.copy(textPreviewSnippet = getCachedCadSnippet(File(path)))
                    }
                    !node.isDirectory && node.category == FileCategory.TABLE && node.tablePreviewRows == null && enrichedFiles < 36 -> {
                        enrichedFiles++
                        node.copy(tablePreviewRows = getCachedTablePreview(File(path)))
                    }
                    else -> node
                }
            }
            val dir = File(pathFromLocalId(folderId))
            dirListingCache[cacheKey] = dir.lastModified() to updated
            updated
        } else if (isSafId(folderId)) {
            val updated = baseNodes.mapIndexed { idx, node ->
                if (node.isDirectory && node.folderSummary == null && node.contentUri != null && idx < 16) {
                    val doc = resolveSafDocument(node.contentUri, mountedFolders)
                    if (doc != null) node.copy(folderSummary = buildSafFolderSummary(doc)) else node
                } else {
                    node
                }
            }
            dirListingCache[cacheKey] = System.currentTimeMillis() to updated
            updated
        } else {
            baseNodes
        }
    }

    suspend fun listChildren(
        folderId: String,
        mountedFolders: List<MountedFolder>,
        includeSubfolderSummary: Boolean = true
    ): List<FileNode> = withContext(Dispatchers.IO) {
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            val files = dir.listFiles() ?: return@withContext emptyList()
            files.asSequence()
                .filter { !it.name.startsWith(".") }
                .map { file ->
                    fileToNode(file, includeSummary = includeSubfolderSummary && file.isDirectory && file.name != "Android")
                }
                .toList()
        } else if (isSafId(folderId)) {
            val uri = uriFromSafId(folderId)
            val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList()
            if (!doc.isDirectory) return@withContext emptyList()
            val children = doc.listFiles().filter { !(it.name ?: "").startsWith(".") }
            val computeSummary = includeSubfolderSummary && children.size <= 24
            children.map { child ->
                documentToNode(child, includeSummary = computeSummary && child.isDirectory)
            }
        } else {
            emptyList()
        }
    }

    /**
     * Fast sibling lookup (never computes folder thumbnails/summaries since sibling chips only show names!).
     */
    suspend fun listSiblingFolders(
        folderId: String,
        mountedFolders: List<MountedFolder>
    ): List<FileNode> = withContext(Dispatchers.IO) {
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            val canonical = dir.canonicalPath
            val isWorkspaceRoot = canonical == workspaceRootFile.canonicalPath
            val isDeviceRoot = hasAllFilesAccess() && canonical == deviceStorageRootFile.canonicalPath

            if (isWorkspaceRoot || isDeviceRoot) {
                val roots = mutableListOf<FileNode>()
                roots.add(fileToNode(workspaceRootFile, includeSummary = false))
                if (hasAllFilesAccess() && deviceStorageRootFile.exists()) {
                    roots.add(fileToNode(deviceStorageRootFile, includeSummary = false))
                }
                mountedFolders.forEach { mount ->
                    val doc = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                    if (doc != null && doc.exists()) {
                        roots.add(documentToNode(doc, includeSummary = false, overrideName = mount.displayName))
                    }
                }
                return@withContext roots
            }

            val parent = dir.parentFile ?: return@withContext emptyList()
            parent.listFiles()
                ?.asSequence()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?.take(30)
                ?.map { fileToNode(it, includeSummary = false) }
                ?.toList()
                ?: emptyList()
        } else if (isSafId(folderId)) {
            val uri = uriFromSafId(folderId)
            val doc = resolveSafDocument(uri, mountedFolders) ?: return@withContext emptyList()
            val parent = doc.parentFile
            if (parent == null) {
                val roots = mutableListOf(fileToNode(workspaceRootFile, includeSummary = false))
                if (hasAllFilesAccess() && deviceStorageRootFile.exists()) {
                    roots.add(fileToNode(deviceStorageRootFile, includeSummary = false))
                }
                mountedFolders.forEach { mount ->
                    val tree = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                    if (tree != null && tree.exists()) {
                        roots.add(documentToNode(tree, includeSummary = false, overrideName = mount.displayName))
                    }
                }
                return@withContext roots
            }
            parent.listFiles()
                .asSequence()
                .filter { it.isDirectory && !(it.name ?: "").startsWith(".") }
                .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                .take(20)
                .map { documentToNode(it, includeSummary = false) }
                .toList()
        } else {
            emptyList()
        }
    }

    suspend fun getBreadcrumbs(
        folderId: String,
        mountedFolders: List<MountedFolder>
    ): List<BreadcrumbSegment> = withContext(Dispatchers.IO) {
        if (isLocalId(folderId)) {
            val wsCanonical = workspaceRootFile.canonicalPath
            val devCanonical = deviceStorageRootFile.canonicalPath
            var current: File? = File(pathFromLocalId(folderId))
            val segments = mutableListOf<BreadcrumbSegment>()
            var guard = 0
            while (current != null && guard < 20) {
                val canonical = current.canonicalPath
                val isWsRoot = canonical == wsCanonical
                val isDevRoot = canonical == devCanonical
                val source = if (canonical.startsWith(wsCanonical)) StorageSource.WORKSPACE else StorageSource.DEVICE_STORAGE
                segments.add(
                    BreadcrumbSegment(
                        id = localId(current),
                        label = when {
                            isWsRoot -> "项目工作区"
                            isDevRoot -> "内部存储"
                            else -> current.name
                        },
                        source = source,
                        localPath = current.absolutePath
                    )
                )
                if (isWsRoot || isDevRoot) break
                current = current.parentFile
                guard++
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
        mountedFolders: List<MountedFolder>,
        showHidden: Boolean = false
    ): List<DirectoryTreeEntry> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<DirectoryTreeEntry>()

        // 1. Device Internal Storage Tree (when All Files Access is granted!)
        if (hasAllFilesAccess() && deviceStorageRootFile.exists() && deviceStorageRootFile.canRead()) {
            val devRoot = deviceStorageRootFile
            val devId = localId(devRoot)
            val devExpanded = devId in expandedIds
            val hasSub = devRoot.listFiles()?.any { it.isDirectory && (showHidden || !it.name.startsWith(".")) } == true
            entries.add(
                DirectoryTreeEntry(
                    node = fileToNode(devRoot, includeSummary = false),
                    depth = 0,
                    hasSubfolders = hasSub,
                    isExpanded = devExpanded,
                    isCurrent = currentFolderId == devId,
                    isPinned = devId in pinnedIds
                )
            )
            if (devExpanded) {
                traverseLocalTree(
                    dir = devRoot,
                    depth = 1,
                    maxDepth = 8,
                    expandedIds = expandedIds,
                    currentFolderId = currentFolderId,
                    pinnedIds = pinnedIds,
                    out = entries,
                    includeSummaries = false,
                    showHidden = showHidden
                )
            }
        }

        // 2. Local Workspace Tree
        val rootFile = workspaceRootFile
        val rootNode = fileToNode(rootFile, includeSummary = false, includeSnippets = false, useCacheOnly = true)
        val rootId = rootNode.id
        val rootHasSub = rootFile.listFiles()?.any { it.isDirectory && (showHidden || !it.name.startsWith(".")) } == true
        val rootExpanded = true

        entries.add(
            DirectoryTreeEntry(
                node = rootNode,
                depth = 0,
                hasSubfolders = rootHasSub,
                isExpanded = rootExpanded,
                isCurrent = currentFolderId == rootId,
                isPinned = rootId in pinnedIds
            )
        )

        if (rootExpanded) {
            traverseLocalTree(
                dir = rootFile,
                depth = 1,
                maxDepth = 8,
                expandedIds = expandedIds,
                currentFolderId = currentFolderId,
                pinnedIds = pinnedIds,
                out = entries,
                includeSummaries = false,
                showHidden = showHidden
            )
        }

        // 3. Mounted SAF Trees (keep shallow to avoid Binder IPC lag)
        for (mount in mountedFolders) {
            val treeUri = Uri.parse(mount.uriString)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: continue
            if (!rootDoc.exists()) continue
            val mId = safId(rootDoc.uri)
            val isExp = mId in expandedIds
            entries.add(
                DirectoryTreeEntry(
                    node = documentToNode(rootDoc, includeSummary = false, overrideName = mount.displayName),
                    depth = 0,
                    hasSubfolders = true,
                    isExpanded = isExp,
                    isCurrent = currentFolderId == mId,
                    isPinned = mId in pinnedIds
                )
            )
            if (isExp) {
                rootDoc.listFiles()
                    .asSequence()
                    .filter { it.isDirectory && (showHidden || !(it.name ?: "").startsWith(".")) }
                    .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                    .take(40)
                    .forEach { child ->
                        val cId = safId(child.uri)
                        entries.add(
                            DirectoryTreeEntry(
                                node = documentToNode(child, includeSummary = false),
                                depth = 1,
                                hasSubfolders = false,
                                isExpanded = false,
                                isCurrent = currentFolderId == cId,
                                isPinned = cId in pinnedIds
                            )
                        )
                    }
            }
        }

        entries
    }

    private fun traverseLocalTree(
        dir: File,
        depth: Int,
        maxDepth: Int,
        expandedIds: Set<String>,
        currentFolderId: String,
        pinnedIds: Set<String>,
        out: MutableList<DirectoryTreeEntry>,
        includeSummaries: Boolean,
        showHidden: Boolean
    ) {
        val children = dir.listFiles()
            ?.asSequence()
            ?.filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) && it.name != "Android" }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.take(120)
            ?.toList()
            ?: return

        for (child in children) {
            val childId = localId(child)
            val hasGrand = child.listFiles()?.any { it.isDirectory && (showHidden || !it.name.startsWith(".")) } == true
            val isExp = childId in expandedIds
            out.add(
                DirectoryTreeEntry(
                    node = fileToNode(child, includeSummary = includeSummaries, includeSnippets = false, useCacheOnly = true),
                    depth = depth,
                    hasSubfolders = hasGrand,
                    isExpanded = isExp,
                    isCurrent = currentFolderId == childId,
                    isPinned = childId in pinnedIds
                )
            )
            if (isExp && depth < maxDepth) {
                traverseLocalTree(
                    dir = child,
                    depth = depth + 1,
                    maxDepth = maxDepth,
                    expandedIds = expandedIds,
                    currentFolderId = currentFolderId,
                    pinnedIds = pinnedIds,
                    out = out,
                    includeSummaries = includeSummaries,
                    showHidden = showHidden
                )
            }
        }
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
                results.addAll(listChildren(currentFolderId, mountedFolders, includeSubfolderSummary = true))
            }
            SearchScope.CURRENT_PROJECT -> {
                val projectRootId = resolveProjectRootId(currentFolderId, mountedFolders)
                collectRecursive(projectRootId, mountedFolders, results, maxDepth = 5)
            }
            SearchScope.ALL_LOCATIONS -> {
                collectRecursive(workspaceRootId, mountedFolders, results, maxDepth = 5)
                if (hasAllFilesAccess() && results.size < MAX_SEARCH_RESULTS) {
                    // Search primary user folders inside device storage fast
                    listOf("Download", "Documents", "Pictures", "DCIM").forEach { folderName ->
                        val f = File(deviceStorageRootFile, folderName)
                        if (f.exists() && f.isDirectory && results.size < MAX_SEARCH_RESULTS) {
                            collectRecursive(localId(f), mountedFolders, results, maxDepth = 3)
                        }
                    }
                }
                for (mount in mountedFolders) {
                    if (results.size >= MAX_SEARCH_RESULTS) break
                    val doc = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString))
                    if (doc != null && doc.exists()) {
                        collectRecursive(safId(doc.uri), mountedFolders, results, maxDepth = 2)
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
                node.isDirectory -> false
                else -> node.category == categoryFilter
            }
            matchesQuery && matchesCategory
        }.take(MAX_SEARCH_RESULTS)
    }

    suspend fun listAllDestinationFolders(mountedFolders: List<MountedFolder>): List<Pair<FileNode, Int>> =
        withContext(Dispatchers.IO) {
            val list = mutableListOf<Pair<FileNode, Int>>()
            if (hasAllFilesAccess() && deviceStorageRootFile.exists()) {
                list.add(fileToNode(deviceStorageRootFile, includeSummary = false) to 0)
                deviceStorageRootFile.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?.take(25)
                    ?.forEach { list.add(fileToNode(it, includeSummary = false) to 1) }
            }

            fun walkWorkspace(dir: File, depth: Int) {
                list.add(fileToNode(dir, includeSummary = false) to depth)
                if (depth >= 3) return
                dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?.forEach { walkWorkspace(it, depth + 1) }
            }
            walkWorkspace(workspaceRootFile, 0)

            for (mount in mountedFolders) {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString)) ?: continue
                if (!tree.exists()) continue
                list.add(documentToNode(tree, includeSummary = false, overrideName = mount.displayName) to 0)
            }
            list
        }

    suspend fun createFolder(parentId: String, name: String, mountedFolders: List<MountedFolder>): Result<FileNode> =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim().replace("/", "_")
            if (cleanName.isEmpty()) return@withContext Result.failure(IllegalArgumentException("文件夹名称不能为空"))
            try {
                val result = if (isLocalId(parentId)) {
                    val parent = File(pathFromLocalId(parentId))
                    val target = uniqueLocalFile(parent, cleanName, isDir = true)
                    if (!target.mkdirs()) return@withContext Result.failure(IllegalStateException("创建文件夹失败"))
                    Result.success(fileToNode(target, includeSummary = true))
                } else {
                    val parentDoc = resolveSafDocument(uriFromSafId(parentId), mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问当前挂载目录"))
                    val created = parentDoc.createDirectory(cleanName)
                        ?: return@withContext Result.failure(IllegalStateException("挂载目录创建失败"))
                    Result.success(documentToNode(created, includeSummary = false))
                }
                invalidateCaches()
                result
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
            val result = if (isLocalId(parentId)) {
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
                Result.success(documentToNode(created, includeSummary = false))
            }
            invalidateCaches()
            result
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renameNode(node: FileNode, newName: String, mountedFolders: List<MountedFolder>): Result<FileNode> =
        withContext(Dispatchers.IO) {
            val clean = newName.trim().replace("/", "_")
            if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("名称不能为空"))
            try {
                val result = if (node.localPath != null) {
                    val src = File(node.localPath)
                    val dst = File(src.parentFile, clean)
                    if (dst.exists()) return@withContext Result.failure(IllegalStateException("同名项目已存在"))
                    if (!src.renameTo(dst)) return@withContext Result.failure(IllegalStateException("重命名失败"))
                    Result.success(fileToNode(dst, includeSummary = dst.isDirectory))
                } else if (node.contentUri != null) {
                    val doc = resolveSafDocument(node.contentUri, mountedFolders)
                        ?: return@withContext Result.failure(IllegalStateException("无法访问文件"))
                    if (!doc.renameTo(clean)) return@withContext Result.failure(IllegalStateException("重命名失败"))
                    Result.success(documentToNode(doc, includeSummary = false))
                } else {
                    Result.failure(IllegalStateException("无效的文件路径"))
                }
                invalidateCaches()
                result
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun deleteNode(node: FileNode, mountedFolders: List<MountedFolder>): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val result = if (node.localPath != null) {
                    val f = File(node.localPath)
                    val cPath = f.canonicalPath
                    if (cPath == workspaceRootFile.canonicalPath || cPath == deviceStorageRootFile.canonicalPath) {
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
                invalidateCaches()
                result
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
            val result = if (node.localPath != null && isLocalId(targetFolderId)) {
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
                Result.success(fileToNode(dst, includeSummary = dst.isDirectory))
            } else {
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
                        Result.success(documentToNode(created, includeSummary = false))
                    }
                }
            }
            invalidateCaches()
            result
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
        // Fast atomic rename when moving within the same local filesystem!
        if (node.localPath != null && isLocalId(targetFolderId)) {
            val src = File(node.localPath)
            val targetDir = File(pathFromLocalId(targetFolderId))
            if (!src.isDirectory || !targetDir.canonicalPath.startsWith(src.canonicalPath)) {
                val dst = uniqueLocalFile(targetDir, src.name, src.isDirectory)
                if (src.renameTo(dst)) {
                    invalidateCaches()
                    return@withContext Result.success(fileToNode(dst, includeSummary = dst.isDirectory))
                }
            }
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
            val result = input.use { stream ->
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
                    Result.success(documentToNode(created, includeSummary = false))
                }
            }
            invalidateCaches()
            result
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readTextContent(node: FileNode): String = withContext(Dispatchers.IO) {
        try {
            openNodeInputStream(node)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val chars = CharArray(131072)
                val count = reader.read(chars)
                if (count > 0) String(chars, 0, count) else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Reads up to 4 MB of an HTML / XHTML / MHTML document with automatic UTF-8 / GB18030 / MHTML decoding.
     */
    suspend fun readHtmlContent(node: FileNode): String = withContext(Dispatchers.IO) {
        try {
            val maxBytes = 4 * 1024 * 1024
            openNodeInputStream(node)?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16384)
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                HtmlContentLoader.decodeHtmlBytes(out.toByteArray(), node.name)
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun saveTextContent(node: FileNode, newText: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val res = if (node.localPath != null) {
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
            invalidateCaches()
            res
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readCsvRows(node: FileNode, maxRows: Int = 200): List<List<String>> = withContext(Dispatchers.IO) {
        if (FileFormatting.isExcelFile(node.name, node.mimeType)) {
            val sheets = OfficeAndCadParser.parseXlsx(context, node.localPath, node.contentUri, maxSheets = 1, maxRowsPerSheet = maxRows)
            sheets.firstOrNull()?.rows ?: emptyList()
        } else {
            val text = readTextContent(node)
            parseDelimitedRows(text, isTsv = node.extension == "tsv", maxRows = maxRows)
        }
    }

    suspend fun readExcelSheets(node: FileNode): List<ExcelSheet> = withContext(Dispatchers.IO) {
        if (FileFormatting.isExcelFile(node.name, node.mimeType)) {
            OfficeAndCadParser.parseXlsx(context, node.localPath, node.contentUri)
        } else {
            val rows = readCsvRows(node)
            if (rows.isEmpty()) emptyList() else listOf(ExcelSheet(node.name, rows))
        }
    }

    suspend fun parsePresentationLayout(node: FileNode): PptxLayoutDocument = withContext(Dispatchers.IO) {
        PptxLayoutParser.parse(context, node.localPath, node.contentUri)
    }

    suspend fun parseWordDocument(node: FileNode): DocxDocument = withContext(Dispatchers.IO) {
        OfficeAndCadParser.parseDocx(context, node.localPath, node.contentUri)
    }

    suspend fun inspectDwgFile(node: FileNode): DwgInspection = withContext(Dispatchers.IO) {
        OfficeAndCadParser.inspectDwg(context, node.localPath, node.contentUri)
    }

    suspend fun parseDxfFile(node: FileNode): DxfDrawing? = withContext(Dispatchers.IO) {
        OfficeAndCadParser.parseDxf(context, node.localPath, node.contentUri)
    }

    suspend fun loadEmbeddedOfficeImage(node: FileNode, entryPath: String): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        ThumbnailCache.loadZipEntryBitmap(context, node.localPath, node.contentUri, entryPath, targetWidthPx = 960)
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
            FileCategory.ARCHIVE -> {
                if (FileFormatting.isApkFile(node.name, node.mimeType)) {
                    val apk = EpubAndApkParser.inspectApk(context, node.localPath, node.contentUri)
                    FileDetailsMeta(
                        apkAppName = apk?.appName,
                        apkPackageName = apk?.packageName,
                        apkVersionName = apk?.let { "${it.versionName} (${it.versionCode})" }
                    )
                } else {
                    FileDetailsMeta()
                }
            }
            else -> FileDetailsMeta()
        }
    }

    fun getShareableUri(node: FileNode): Uri? {
        return try {
            when {
                node.localPath != null -> {
                    val file = File(node.localPath)
                    if (!file.exists()) return null
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
                node.contentUri != null -> node.contentUri
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun resolveProjectRootId(folderId: String, mountedFolders: List<MountedFolder>): String {
        if (isLocalId(folderId)) {
            val wsPath = workspaceRootFile.canonicalPath
            val devPath = deviceStorageRootFile.canonicalPath
            val file = File(pathFromLocalId(folderId))
            val canonical = file.canonicalPath
            if (canonical.startsWith(wsPath)) {
                if (canonical == wsPath) return workspaceRootId
                val rel = canonical.removePrefix(wsPath).removePrefix("/")
                val top = rel.substringBefore('/')
                val projectDir = File(workspaceRootFile, top)
                return if (projectDir.exists() && projectDir.isDirectory) localId(projectDir) else workspaceRootId
            }
            if (canonical.startsWith(devPath)) {
                if (canonical == devPath) return deviceStorageRootId
                val rel = canonical.removePrefix(devPath).removePrefix("/")
                val top = rel.substringBefore('/')
                val topDir = File(deviceStorageRootFile, top)
                return if (topDir.exists() && topDir.isDirectory) localId(topDir) else deviceStorageRootId
            }
            return folderId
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
        if (depth > maxDepth || out.size >= MAX_SEARCH_RESULTS) return
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (out.size >= MAX_SEARCH_RESULTS) break
                if (f.name.startsWith(".") || f.name == "Android") continue
                out.add(fileToNode(f, includeSummary = false))
                if (f.isDirectory) {
                    collectRecursive(localId(f), mountedFolders, out, maxDepth, depth + 1)
                }
            }
        } else if (isSafId(folderId)) {
            val doc = resolveSafDocument(uriFromSafId(folderId), mountedFolders) ?: return
            for (child in doc.listFiles()) {
                if (out.size >= MAX_SEARCH_RESULTS) break
                if ((child.name ?: "").startsWith(".")) continue
                out.add(documentToNode(child, includeSummary = false))
                if (child.isDirectory) {
                    collectRecursive(safId(child.uri), mountedFolders, out, maxDepth, depth + 1)
                }
            }
        }
    }

    private fun fileToNode(
        file: File,
        includeSummary: Boolean,
        includeSnippets: Boolean = true,
        useCacheOnly: Boolean = false
    ): FileNode {
        val absPath = file.absolutePath
        val wsCanonical = wsCanonicalPath
        val devCanonical = devCanonicalPath
        val isWsRoot = absPath == wsCanonical
        val isDevRoot = absPath == devCanonical
        val source = if (absPath.startsWith(wsCanonical)) StorageSource.WORKSPACE else StorageSource.DEVICE_STORAGE

        val displayName = when {
            isWsRoot -> "项目工作区"
            isDevRoot -> "内部存储"
            else -> file.name
        }
        val relPath = computeLocalRelativePath(absPath, wsCanonical, devCanonical)
        val isDir = file.isDirectory
        val mime = if (isDir) "vnd.android.document/directory" else FileFormatting.guessMimeType(file.name)
        val cat = if (isDir) FileCategory.ALL else FileFormatting.categorizeFile(file.name, mime)
        val lastMod = file.lastModified()

        val summary = when {
            !isDir -> null
            includeSummary -> getCachedLocalFolderSummary(file)
            useCacheOnly -> summaryCache["$absPath:$lastMod"]
            else -> null
        }
        val fileLength = if (isDir) 0L else file.length()
        val snippet = when {
            isDir -> null
            cat == FileCategory.WEB -> when {
                includeSnippets -> getCachedHtmlSnippet(file)
                useCacheOnly -> snippetCache["html:$absPath:$lastMod:$fileLength"]
                else -> null
            }
            cat == FileCategory.TEXT -> when {
                includeSnippets -> getCachedTextSnippet(file)
                useCacheOnly -> snippetCache["$absPath:$lastMod:$fileLength:220"]
                else -> null
            }
            cat == FileCategory.OFFICE -> when {
                includeSnippets -> getCachedOfficeSnippet(file)
                useCacheOnly -> snippetCache["office:$absPath:$lastMod:$fileLength"]
                else -> null
            }
            cat == FileCategory.CAD -> when {
                includeSnippets -> getCachedCadSnippet(file)
                useCacheOnly -> snippetCache["cad:$absPath:$lastMod:$fileLength"]
                else -> null
            }
            else -> null
        }
        val tableRows = when {
            isDir || cat != FileCategory.TABLE -> null
            includeSnippets -> getCachedTablePreview(file)
            useCacheOnly -> tablePreviewCache["tbl:$absPath:$lastMod:$fileLength"]
            else -> null
        }

        return FileNode(
            id = localId(file),
            name = displayName,
            isDirectory = isDir,
            category = cat,
            mimeType = mime,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModified = lastMod,
            source = source,
            localPath = absPath,
            contentUri = null,
            parentId = if (isWsRoot || isDevRoot) null else file.parentFile?.let { localId(it) },
            relativePath = relPath,
            folderSummary = summary,
            textPreviewSnippet = snippet,
            tablePreviewRows = tableRows
        )
    }

    private fun getCachedLocalFolderSummary(dir: File): FolderSummary {
        val key = "${dir.absolutePath}:${dir.lastModified()}"
        summaryCache[key]?.let { return it }
        val computed = buildLocalFolderSummary(dir)
        summaryCache[key] = computed
        return computed
    }

    private fun buildLocalFolderSummary(dir: File): FolderSummary {
        val rawChildren = dir.listFiles() ?: emptyArray()
        var totalVisible = 0
        var subCount = 0
        var imgCount = 0
        var pdfCount = 0
        var docCount = 0
        var tableCount = 0

        val directFiles = ArrayList<File>(16)
        val nestedDirs = ArrayList<File>(8)

        for (child in rawChildren) {
            val name = child.name
            if (name.startsWith(".")) continue
            totalVisible++
            if (child.isDirectory) {
                subCount++
                if (nestedDirs.size < 6 && name != "Android") nestedDirs.add(child)
            } else {
                val cat = FileFormatting.categorizeFile(name, FileFormatting.guessMimeType(name))
                when (cat) {
                    FileCategory.IMAGE -> imgCount++
                    FileCategory.PDF -> pdfCount++
                    FileCategory.TABLE -> tableCount++
                    else -> docCount++
                }
                if (directFiles.size < MAX_PEEK_SCAN_ENTRIES) {
                    directFiles.add(child)
                }
            }
        }

        val peekCandidates = ArrayList<FolderPeekItem>(3)
        val prioritized = directFiles.sortedWith(
            compareBy<File> { filePriority(FileFormatting.categorizeFile(it.name, FileFormatting.guessMimeType(it.name))) }
                .thenByDescending { it.lastModified() }
        )

        for (f in prioritized.take(3)) {
            peekCandidates.add(buildLocalPeekItem(f))
        }

        // Peek up to 2 levels deeper (bounded) if we have fewer than 3 direct file peek items
        if (peekCandidates.size < 3 && nestedDirs.isNotEmpty()) {
            val deepFiles = ArrayList<File>(16)
            val level2Dirs = ArrayList<File>(4)
            for (sub in nestedDirs.take(4)) {
                val subList = sub.listFiles() ?: continue
                var taken = 0
                for (sf in subList) {
                    if (sf.name.startsWith(".")) continue
                    if (sf.isFile) {
                        deepFiles.add(sf)
                        taken++
                        if (taken >= 10) break
                    } else if (sf.isDirectory && level2Dirs.size < 4 && sf.name != "Android") {
                        level2Dirs.add(sf)
                    }
                }
            }
            if (deepFiles.size < 3 - peekCandidates.size && level2Dirs.isNotEmpty()) {
                for (sub2 in level2Dirs) {
                    val sub2List = sub2.listFiles() ?: continue
                    var taken = 0
                    for (sf in sub2List) {
                        if (sf.isFile && !sf.name.startsWith(".")) {
                            deepFiles.add(sf)
                            taken++
                            if (taken >= 6) break
                        }
                    }
                }
            }
            deepFiles.sortWith(
                compareBy<File> { filePriority(FileFormatting.categorizeFile(it.name, FileFormatting.guessMimeType(it.name))) }
                    .thenByDescending { it.lastModified() }
            )
            for (f in deepFiles) {
                if (peekCandidates.size >= 3) break
                peekCandidates.add(buildLocalPeekItem(f))
            }
        }

        // If a parent folder mostly holds nested directories and still has < 3 peek cards,
        // fan out crisp subfolder peek cards so the user immediately sees what directories live inside!
        if (peekCandidates.size < 3 && nestedDirs.isNotEmpty()) {
            for (sub in nestedDirs) {
                if (peekCandidates.size >= 3) break
                peekCandidates.add(
                    FolderPeekItem(
                        id = localId(sub),
                        name = sub.name,
                        category = FileCategory.ALL,
                        localPath = sub.absolutePath,
                        isSubfolder = true
                    )
                )
            }
        }

        val tag = deriveFolderCategoryTag(dir.name, imgCount, pdfCount, tableCount, docCount, subCount)

        return FolderSummary(
            totalItems = totalVisible,
            subfolderCount = subCount,
            imageCount = imgCount,
            pdfCount = pdfCount,
            docCount = docCount,
            tableCount = tableCount,
            peekItems = peekCandidates,
            categoryTag = tag
        )
    }

    private fun buildLocalPeekItem(file: File): FolderPeekItem {
        val cat = FileFormatting.categorizeFile(file.name, FileFormatting.guessMimeType(file.name))
        val snippet: String? = when (cat) {
            FileCategory.WEB -> getCachedHtmlSnippet(file).take(120).ifBlank { null }
            FileCategory.TEXT -> formatCompactTextPeek(file.name, getCachedTextSnippet(file, 160))
            FileCategory.OFFICE -> getCachedOfficeSnippet(file).take(120).ifBlank { null }
            FileCategory.TABLE -> {
                val rows = getCachedTablePreview(file)
                val firstRow = rows.firstOrNull { r -> r.any { it.isNotBlank() } }
                firstRow?.filter { it.isNotBlank() }?.take(4)?.joinToString(" · ")?.take(90)
            }
            FileCategory.CAD -> getCachedCadSnippet(file).take(90).ifBlank { null }
            FileCategory.ARCHIVE -> getCachedArchiveSnippet(file).ifBlank { null }
            FileCategory.OTHER -> readSmallPrintableSnippetIfTextLike(file)
            else -> null
        }
        return FolderPeekItem(
            id = localId(file),
            name = file.name,
            category = cat,
            localPath = file.absolutePath,
            snippet = snippet,
            sizeBytes = file.length()
        )
    }

    private fun formatCompactTextPeek(fileName: String, raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext == "json") {
            val compact = trimmed
                .replace(Regex("[\\r\\n\\t]+"), " ")
                .replace(Regex("\\s{2,}"), " ")
                .trimStart('{', '[', ' ')
                .trim()
            return compact.take(110).ifBlank { trimmed.take(110) }
        }
        return trimmed
            .lines()
            .map { it.trim().replace(Regex("^#{1,6}\\s*"), "") }
            .filter { it.isNotEmpty() }
            .take(4)
            .joinToString("\n")
            .take(120)
    }

    private fun getCachedArchiveSnippet(file: File): String {
        val key = "arc:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        snippetCache[key]?.let { return it }
        val summary = try {
            ZipFile(file).use { zf ->
                var total = 0
                val sampleNames = ArrayList<String>(3)
                val entries = zf.entries()
                while (entries.hasMoreElements() && total < 200) {
                    val e = entries.nextElement()
                    if (e.name.startsWith("__MACOSX/")) continue
                    total++
                    if (!e.isDirectory && sampleNames.size < 3) {
                        val leaf = e.name.substringAfterLast('/').ifBlank { e.name }
                        if (leaf.isNotBlank()) sampleNames.add(leaf)
                    }
                }
                when {
                    total == 0 -> ""
                    sampleNames.isEmpty() -> "含 $total 项"
                    else -> "${total}项 · ${sampleNames.joinToString(", ")}"
                }
            }
        } catch (_: Exception) {
            ""
        }
        snippetCache[key] = summary
        return summary
    }

    private fun readSmallPrintableSnippetIfTextLike(file: File): String? {
        if (file.length() <= 0L || file.length() > 256_000L) return null
        val key = "other:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        snippetCache[key]?.let { return it.ifBlank { null } }
        val result = try {
            val bytes = ByteArray(140)
            val count = file.inputStream().use { it.read(bytes) }
            if (count <= 0) {
                ""
            } else {
                var nonPrintable = 0
                for (i in 0 until count) {
                    val b = bytes[i].toInt() and 0xFF
                    if (b == 0 || (b < 9) || (b in 14..31)) nonPrintable++
                }
                if (nonPrintable * 10 > count) {
                    ""
                } else {
                    String(bytes, 0, count, Charsets.UTF_8)
                        .replace(Regex("[\\r\\n\\t]+"), " ")
                        .replace(Regex("\\s{2,}"), " ")
                        .trim()
                        .take(90)
                }
            }
        } catch (_: Exception) {
            ""
        }
        snippetCache[key] = result
        return result.ifBlank { null }
    }

    private fun documentToNode(
        doc: DocumentFile,
        includeSummary: Boolean,
        overrideName: String? = null
    ): FileNode {
        val name = overrideName ?: doc.name ?: "未命名"
        val isDir = doc.isDirectory
        val mime = if (isDir) "vnd.android.document/directory" else (doc.type ?: FileFormatting.guessMimeType(name))
        val cat = if (isDir) FileCategory.ALL else FileFormatting.categorizeFile(name, mime)
        val summary = if (isDir && includeSummary) buildSafFolderSummary(doc) else null
        val snippet = when {
            isDir -> null
            cat == FileCategory.WEB -> HtmlContentLoader.extractReadableSnippet(readShortSafSnippet(doc.uri, 2048), 160).ifBlank { null }
            cat == FileCategory.TEXT -> readShortSafSnippet(doc.uri)
            else -> null
        }
        val tableRows = if (!isDir && cat == FileCategory.TABLE) readShortSafTablePreview(doc.uri, name) else null

        val parentDoc = doc.parentFile
        return FileNode(
            id = safId(doc.uri),
            name = name,
            isDirectory = isDir,
            category = cat,
            mimeType = mime,
            sizeBytes = if (isDir) 0L else doc.length(),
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
        val key = "saf:${dir.uri}:${dir.lastModified()}"
        summaryCache[key]?.let { return it }

        val children = dir.listFiles().filter { !(it.name ?: "").startsWith(".") }
        var subCount = 0
        var imgCount = 0
        var pdfCount = 0
        var docCount = 0
        var tableCount = 0
        val files = ArrayList<DocumentFile>(16)

        val subDirs = ArrayList<DocumentFile>(4)
        for (child in children.take(MAX_PEEK_SCAN_ENTRIES)) {
            if (child.isDirectory) {
                subCount++
                if (subDirs.size < 4) subDirs.add(child)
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

        val peekItems = ArrayList<FolderPeekItem>(3)
        files
            .sortedWith(
                compareBy<DocumentFile> { filePriority(FileFormatting.categorizeFile(it.name ?: "", it.type ?: "")) }
                    .thenByDescending { it.lastModified() }
            )
            .take(3)
            .forEach { f ->
                val fName = f.name ?: "文件"
                val cat = FileFormatting.categorizeFile(fName, f.type ?: "")
                val snippet = when (cat) {
                    FileCategory.TEXT -> formatCompactTextPeek(fName, readShortSafSnippet(f.uri, 140))
                    FileCategory.TABLE -> readShortSafTablePreview(f.uri, fName)
                        .firstOrNull { r -> r.any { it.isNotBlank() } }
                        ?.filter { it.isNotBlank() }?.take(3)?.joinToString(" · ")
                    else -> null
                }
                peekItems.add(
                    FolderPeekItem(
                        id = safId(f.uri),
                        name = fName,
                        category = cat,
                        contentUri = f.uri,
                        snippet = snippet,
                        sizeBytes = f.length()
                    )
                )
            }
        if (peekItems.size < 3 && subDirs.isNotEmpty()) {
            for (sub in subDirs) {
                if (peekItems.size >= 3) break
                peekItems.add(
                    FolderPeekItem(
                        id = safId(sub.uri),
                        name = sub.name ?: "子目录",
                        category = FileCategory.ALL,
                        contentUri = sub.uri,
                        isSubfolder = true
                    )
                )
            }
        }

        val tag = deriveFolderCategoryTag(dir.name ?: "", imgCount, pdfCount, tableCount, docCount, subCount)
        val summary = FolderSummary(
            totalItems = children.size,
            subfolderCount = subCount,
            imageCount = imgCount,
            pdfCount = pdfCount,
            docCount = docCount,
            tableCount = tableCount,
            peekItems = peekItems,
            categoryTag = tag
        )
        summaryCache[key] = summary
        return summary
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
            name.contains("效果") || name.contains("渲染") || name.contains("实拍") || name.equals("DCIM", true) || name.equals("Pictures", true) -> "图集"
            name.contains("材质") || name.contains("石材") -> "材质"
            name.contains("PDF", true) || name.contains("汇报") -> "PDF"
            name.contains("施工") || name.contains("节点") -> "施工"
            name.equals("Download", true) || name.contains("下载") -> "下载"
            name.equals("Documents", true) || name.contains("文档") -> "文档"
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
        FileCategory.MEDIA -> 1
        FileCategory.PDF -> 2
        FileCategory.OFFICE -> 3
        FileCategory.CAD -> 4
        FileCategory.TABLE -> 5
        FileCategory.TEXT -> 6
        FileCategory.ARCHIVE -> 7
        else -> 8
    }

    private fun computeLocalRelativePath(canonical: String, wsCanonical: String, devCanonical: String): String {
        if (canonical == wsCanonical) return "项目工作区"
        if (canonical.startsWith(wsCanonical)) {
            val rel = canonical.removePrefix(wsCanonical).removePrefix("/")
            return "项目工作区 / ${rel.replace("/", " / ")}"
        }
        if (canonical == devCanonical) return "内部存储"
        if (canonical.startsWith(devCanonical)) {
            val rel = canonical.removePrefix(devCanonical).removePrefix("/")
            return "内部存储 / ${rel.replace("/", " / ")}"
        }
        return canonical
    }

    private fun getCachedHtmlSnippet(file: File): String {
        val key = "html:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        snippetCache[key]?.let { return it }
        val text = try {
            val buf = ByteArray(16384)
            val count = file.inputStream().use { it.read(buf) }
            if (count > 0) {
                val decoded = HtmlContentLoader.decodeHtmlBytes(buf.copyOf(count), file.name)
                HtmlContentLoader.extractReadableSnippet(decoded, 160)
            } else ""
        } catch (_: Exception) {
            ""
        }
        snippetCache[key] = text
        return text
    }

    private fun getCachedTextSnippet(file: File, maxChars: Int = 220): String {
        val key = "${file.absolutePath}:${file.lastModified()}:${file.length()}:$maxChars"
        snippetCache[key]?.let { return it }
        val text = try {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(maxChars)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n).trim() else ""
            }
        } catch (_: Exception) {
            ""
        }
        snippetCache[key] = text
        return text
    }

    private fun getCachedOfficeSnippet(file: File): String {
        val key = "office:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        snippetCache[key]?.let { return it }
        val text = OfficeAndCadParser.extractOfficeSnippet(file)
        snippetCache[key] = text
        return text
    }

    private fun getCachedCadSnippet(file: File): String {
        val key = "cad:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        snippetCache[key]?.let { return it }
        val text = OfficeAndCadParser.extractCadSnippet(file)
        snippetCache[key] = text
        return text
    }

    private fun getCachedTablePreview(file: File): List<List<String>> {
        val key = "tbl:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        tablePreviewCache[key]?.let { return it }
        val rows = if (FileFormatting.isExcelFile(file.name)) {
            OfficeAndCadParser.parseXlsx(
                context = context,
                localPath = file.absolutePath,
                contentUri = null,
                maxSheets = 1,
                maxRowsPerSheet = 4
            ).firstOrNull()?.rows ?: emptyList()
        } else {
            val snippet = getCachedTextSnippet(file, 450)
            parseDelimitedRows(snippet, isTsv = file.extension.equals("tsv", true), maxRows = 4)
        }
        tablePreviewCache[key] = rows
        return rows
    }

    private fun readShortSafSnippet(uri: Uri, maxChars: Int = 180): String {
        val key = "saf:$uri:$maxChars"
        snippetCache[key]?.let { return it }
        val text = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buf = CharArray(maxChars)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n).trim() else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
        snippetCache[key] = text
        return text
    }

    private fun readShortSafTablePreview(uri: Uri, name: String): List<List<String>> {
        val key = "saftbl:$uri"
        tablePreviewCache[key]?.let { return it }
        val snippet = readShortSafSnippet(uri, 420)
        val rows = parseDelimitedRows(snippet, isTsv = name.endsWith(".tsv", true), maxRows = 4)
        tablePreviewCache[key] = rows
        return rows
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

    /**
     * Fast direct subfolders list for breadcrumb popover quick-jumping across branches.
     */
    suspend fun listSubfoldersOf(
        folderId: String,
        mountedFolders: List<MountedFolder>,
        showHidden: Boolean = false
    ): List<FileNode> = withContext(Dispatchers.IO) {
        if (isLocalId(folderId)) {
            val dir = File(pathFromLocalId(folderId))
            dir.listFiles()
                ?.asSequence()
                ?.filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) && it.name != "Android" }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?.take(36)
                ?.map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }
                ?.toList()
                ?: emptyList()
        } else if (isSafId(folderId)) {
            val doc = resolveSafDocument(uriFromSafId(folderId), mountedFolders) ?: return@withContext emptyList()
            doc.listFiles()
                .asSequence()
                .filter { it.isDirectory && (showHidden || !(it.name ?: "").startsWith(".")) }
                .sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }
                .take(24)
                .map { documentToNode(it, includeSummary = false) }
                .toList()
        } else {
            emptyList()
        }
    }

    /**
     * Lists entries inside ZIP / APK / JAR / 7Z / TAR / TAR.GZ / TGZ / GZ / RAR archives
     * with automatic Windows GBK charset fallback and encryption detection.
     */
    suspend fun listArchiveEntries(
        node: FileNode,
        password: String? = null
    ): ArchiveListingResult = ArchiveManager.listArchiveEntries(context, node, password)

    suspend fun listZipEntries(node: FileNode): List<ZipEntryInfo> =
        ArchiveManager.listArchiveEntries(context, node).entries

    /**
     * Extracts a single entry inside an archive into a cache file and wraps it as a previewable FileNode.
     */
    suspend fun extractSingleArchiveEntryToNode(
        archiveNode: FileNode,
        entryName: String,
        password: String? = null
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        val res = ArchiveManager.extractSingleEntryToCache(context, archiveNode, entryName, password)
        res.map { tempFile ->
            val leafName = entryName.substringAfterLast('/')
            val mime = FileFormatting.guessMimeType(leafName)
            val cat = FileFormatting.categorizeFile(leafName, mime)
            FileNode(
                id = "archive_entry:${archiveNode.id}::$entryName",
                name = leafName,
                isDirectory = false,
                category = cat,
                mimeType = mime,
                sizeBytes = tempFile.length(),
                lastModified = tempFile.lastModified(),
                source = StorageSource.WORKSPACE,
                localPath = tempFile.absolutePath,
                contentUri = null,
                parentId = archiveNode.parentId,
                relativePath = "${archiveNode.name} / $entryName"
            )
        }
    }

    /**
     * Extracts any supported archive (ZIP/7Z/TAR/GZ/RAR) using the chosen ExtractMode.
     */
    suspend fun extractArchive(
        node: FileNode,
        mode: ExtractMode = ExtractMode.SUBFOLDER,
        destinationFolderId: String? = null,
        password: String? = null
    ): Result<Pair<File, Int>> = withContext(Dispatchers.IO) {
        try {
            val baseDir = when {
                destinationFolderId != null && isLocalId(destinationFolderId) -> File(pathFromLocalId(destinationFolderId))
                node.localPath != null -> File(node.localPath).parentFile ?: workspaceRootFile
                else -> workspaceRootFile
            }
            val destRoot = when (mode) {
                ExtractMode.CURRENT_DIR -> baseDir
                ExtractMode.SUBFOLDER, ExtractMode.PICK_DESTINATION -> {
                    val baseName = node.name
                        .removeSuffix(".tar.gz").removeSuffix(".TAR.GZ")
                        .removeSuffix(".tar.bz2").removeSuffix(".tar.xz")
                        .substringBeforeLast('.')
                        .ifBlank { "解压文件夹" }
                    if (mode == ExtractMode.PICK_DESTINATION && destinationFolderId != null) {
                        baseDir
                    } else {
                        uniqueLocalFile(baseDir, baseName, isDir = true)
                    }
                }
            }
            val res = ArchiveManager.extractArchiveToDirectory(context, node, destRoot, password)
            if (res.isSuccess) {
                invalidateCaches()
                Result.success(destRoot to (res.getOrNull() ?: 0))
            } else {
                Result.failure(res.exceptionOrNull() ?: IllegalStateException("解压失败"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractZipArchive(node: FileNode): Result<File> =
        extractArchive(node, ExtractMode.SUBFOLDER).map { it.first }

    /**
     * Compresses one or more files/folders into a .zip archive in targetFolderId (with optional password).
     */
    suspend fun compressNodes(
        nodes: List<FileNode>,
        targetFolderId: String,
        archiveBaseName: String,
        password: String? = null
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        val destDir = if (isLocalId(targetFolderId)) {
            File(pathFromLocalId(targetFolderId))
        } else {
            workspaceRootFile
        }
        val res = ArchiveManager.compressNodesToZip(context, nodes, destDir, archiveBaseName, password)
        res.map { zipFile ->
            invalidateCaches()
            fileToNode(zipFile, includeSummary = false)
        }
    }

    /**
     * Soft-deletes a local file/folder into the 7-day recycle bin (falls back to permanent delete for SAF).
     */
    suspend fun moveNodeToTrash(
        node: FileNode,
        mountedFolders: List<MountedFolder>
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (node.localPath != null) {
            val f = File(node.localPath)
            val cPath = f.canonicalPath
            if (cPath == workspaceRootFile.canonicalPath || cPath == deviceStorageRootFile.canonicalPath) {
                return@withContext Result.failure(IllegalStateException("无法删除根目录"))
            }
            val res = trashManager.moveToTrash(f)
            invalidateCaches()
            return@withContext res.map { true }
        }
        deleteNode(node, mountedFolders).map { false }
    }

    suspend fun listTrashItems(): List<TrashItem> = trashManager.listTrashItems()

    suspend fun restoreTrashItem(itemId: String): Result<File> {
        val res = trashManager.restoreItem(itemId)
        if (res.isSuccess) invalidateCaches()
        return res
    }

    suspend fun deleteTrashItemPermanently(itemId: String): Result<Unit> =
        trashManager.deletePermanently(itemId)

    suspend fun emptyTrash(): Result<Int> = trashManager.emptyTrash()

    /**
     * Resolves an external ACTION_VIEW Uri (e.g. from WeChat, QQ, Browser, or system Files)
     * into a ready-to-preview FileNode.
     */
    suspend fun resolveIncomingViewUri(uri: Uri, mimeHint: String? = null): FileNode? = withContext(Dispatchers.IO) {
        try {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val path = uri.path ?: return@withContext null
                val file = File(path)
                if (file.exists() && file.canRead()) {
                    return@withContext fileToNode(file, includeSummary = file.isDirectory)
                }
            }
            val displayName = queryUriDisplayName(uri)
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "外部文件"
            val size = queryUriSize(uri)
            val mime = mimeHint?.takeIf { it.isNotBlank() && it != "*/*" }
                ?: context.contentResolver.getType(uri)
                ?: FileFormatting.guessMimeType(displayName)
            val cat = FileFormatting.categorizeFile(displayName, mime)

            // Copy to preview cache if readable so PDF/ZIP/Office/DWG/Video renderers have fast local seekable File access
            var cachedPath: String? = null
            if (size in 1L..(120L * 1024L * 1024L) || size == 0L) {
                val extDir = File(context.cacheDir, "external_open").apply { mkdirs() }
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
                val tmp = File(extDir, "${uri.toString().hashCode()}_$safeName")
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (tmp.exists() && tmp.length() > 0L) {
                        cachedPath = tmp.absolutePath
                    }
                }
            }

            FileNode(
                id = "external_view:${uri}",
                name = displayName,
                isDirectory = false,
                category = cat,
                mimeType = mime,
                sizeBytes = cachedPath?.let { File(it).length() } ?: size,
                lastModified = System.currentTimeMillis(),
                source = StorageSource.SAF_MOUNT,
                localPath = cachedPath,
                contentUri = uri,
                parentId = null,
                relativePath = "外部应用打开"
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Reads phone internal storage usage via StatFs for the Directory view storage bar.
     */
    fun getStorageUsageSummary(): StorageUsageSummary {
        return try {
            val target = if (deviceStorageRootFile.exists()) deviceStorageRootFile else workspaceRootFile
            val stat = StatFs(target.absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            StorageUsageSummary(totalBytes = total, usedBytes = used, freeBytes = free)
        } catch (_: Exception) {
            StorageUsageSummary(0L, 0L, 0L)
        }
    }

    /**
     * Scans accessible local storage for large files (>=10MB), duplicate files (size + SHA-256),
     * APK installers, and recent downloads so users can clean up clutter quickly.
     */
    suspend fun analyzeStorage(): StorageAnalysisResult = withContext(Dispatchers.IO) {
        val roots = buildList {
            if (hasAllFilesAccess() && deviceStorageRootFile.exists()) {
                add(deviceStorageRootFile)
            }
            if (workspaceRootFile.exists()) {
                add(workspaceRootFile)
            }
        }
        val allFiles = ArrayList<File>(512)
        val visited = HashSet<String>()
        val maxFilesToScan = 6000
        val folderTotals = HashMap<File, Pair<Long, Int>>()
        val candidateEmptyDirs = ArrayList<File>()
        val rootCanons = roots.mapNotNull { runCatching { it.canonicalPath }.getOrNull() }.toSet()

        // Returns (totalBytes, totalFileCount, containsAnyEntryEvenHidden)
        fun scanDir(dir: File, depth: Int): Triple<Long, Int, Boolean> {
            if (depth > 6 || allFiles.size >= maxFilesToScan) return Triple(0L, 0, true)
            val canon = runCatching { dir.canonicalPath }.getOrNull() ?: return Triple(0L, 0, true)
            if (!visited.add(canon)) return Triple(0L, 0, true)
            val list = dir.listFiles() ?: return Triple(0L, 0, true)
            if (list.isEmpty()) {
                if (depth >= 1 && canon !in rootCanons && candidateEmptyDirs.size < 80) {
                    candidateEmptyDirs.add(dir)
                }
                return Triple(0L, 0, false)
            }
            var dirBytes = 0L
            var dirFileCount = 0
            var hasNonEmptyChild = false
            for (f in list) {
                val name = f.name
                if (name.startsWith(".") || name == "Android") {
                    hasNonEmptyChild = true
                    continue
                }
                if (f.isDirectory) {
                    val (subBytes, subCount, subHasContent) = scanDir(f, depth + 1)
                    dirBytes += subBytes
                    dirFileCount += subCount
                    if (subHasContent) hasNonEmptyChild = true
                } else if (f.isFile) {
                    hasNonEmptyChild = true
                    val len = f.length()
                    dirBytes += len
                    dirFileCount++
                    if (allFiles.size < maxFilesToScan) {
                        allFiles.add(f)
                    }
                }
            }
            if (depth in 1..2 && dirBytes > 0L) {
                folderTotals[dir] = dirBytes to dirFileCount
            }
            if (depth >= 1 && !hasNonEmptyChild && list.all { it.isDirectory } && canon !in rootCanons && candidateEmptyDirs.size < 80) {
                // Only add strictly empty folders here; parent folders with empty subfolders can be cleaned after children
                if (list.isEmpty()) candidateEmptyDirs.add(dir)
            }
            return Triple(dirBytes, dirFileCount, hasNonEmptyChild)
        }
        roots.forEach { scanDir(it, 0) }

        val folderRanking = folderTotals.entries
            .sortedByDescending { it.value.first }
            .take(30)
            .map { (dir, stats) ->
                FolderSpaceStat(
                    node = fileToNode(dir, includeSummary = false, includeSnippets = false, useCacheOnly = true),
                    totalBytes = stats.first,
                    fileCount = stats.second
                )
            }

        val emptyFolders = candidateEmptyDirs
            .filter { dir -> dir.isDirectory && (dir.listFiles()?.isEmpty() == true) }
            .sortedByDescending { it.absolutePath.length }
            .take(60)
            .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }

        val tenMb = 10L * 1024L * 1024L
        val largeFiles = allFiles
            .filter { it.length() >= tenMb }
            .sortedByDescending { it.length() }
            .take(50)
            .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }

        val apkFiles = allFiles
            .filter { it.extension.equals("apk", ignoreCase = true) }
            .sortedByDescending { it.lastModified() }
            .take(50)
            .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }

        val downloadDir = File(deviceStorageRootFile, "Download")
        val downloadCanon = runCatching { downloadDir.canonicalPath }.getOrNull()
        val recentDownloads = if (downloadCanon != null && downloadDir.exists()) {
            allFiles
                .filter { it.absolutePath.startsWith(downloadCanon) }
                .sortedByDescending { it.lastModified() }
                .take(40)
                .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }
        } else {
            allFiles
                .sortedByDescending { it.lastModified() }
                .take(30)
                .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }
        }

        // Duplicate detection: group by exact size (> 4KB), then verify with fast head+tail+size SHA-256 fingerprint
        val bySize = allFiles
            .filter { it.length() > 4096L }
            .groupBy { it.length() }
            .filterValues { it.size >= 2 }

        val duplicateGroups = ArrayList<DuplicateGroup>()
        for ((sizeBytes, candidates) in bySize.entries.sortedByDescending { it.key * it.value.size }.take(80)) {
            val byHash = candidates.groupBy { computeQuickFileFingerprint(it) }
                .filterKeys { it != null }
                .filterValues { it.size >= 2 }
            for ((hash, dupFiles) in byHash) {
                duplicateGroups.add(
                    DuplicateGroup(
                        hashKey = hash!!,
                        sizeBytes = sizeBytes,
                        files = dupFiles
                            .sortedByDescending { it.lastModified() }
                            .map { fileToNode(it, includeSummary = false, includeSnippets = false, useCacheOnly = true) }
                    )
                )
            }
            if (duplicateGroups.size >= 30) break
        }

        StorageAnalysisResult(
            largeFiles = largeFiles,
            duplicateGroups = duplicateGroups.sortedByDescending { it.sizeBytes * (it.files.size - 1) },
            apkFiles = apkFiles,
            recentDownloads = recentDownloads,
            folderRanking = folderRanking,
            emptyFolders = emptyFolders,
            scannedFilesCount = allFiles.size
        )
    }

    /**
     * Safely deletes strictly empty directories after re-verifying each directory is still empty
     * and never deleting storage roots, hidden dot-directories, or system Android directories.
     */
    suspend fun cleanEmptyFolders(folders: List<FileNode>): Int = withContext(Dispatchers.IO) {
        val protectedPaths = setOf(wsCanonicalPath, devCanonicalPath)
        var removed = 0
        val sorted = folders
            .mapNotNull { it.localPath?.let(::File) }
            .sortedByDescending { it.absolutePath.length }
        for (dir in sorted) {
            val canon = runCatching { dir.canonicalPath }.getOrNull() ?: continue
            if (canon in protectedPaths) continue
            if (dir.name.startsWith(".") || dir.name == "Android") continue
            if (!dir.exists() || !dir.isDirectory) continue
            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir.delete()) {
                removed++
            }
        }
        if (removed > 0) {
            dirListingCache.clear()
            summaryCache.clear()
        }
        removed
    }

    private fun computeQuickFileFingerprint(file: File): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val len = file.length()
            md.update(len.toString().toByteArray())
            val buf = ByteArray(16384)
            file.inputStream().use { input ->
                val headRead = input.read(buf)
                if (headRead > 0) md.update(buf, 0, headRead)
                if (len > 32768L) {
                    val toSkip = len - headRead - 16384L
                    if (toSkip > 0L) input.skip(toSkip)
                    val tailRead = input.read(buf)
                    if (tailRead > 0) md.update(buf, 0, tailRead)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Global newly-appeared / recently-modified files discovery across the phone & workspace.
     * Combines a parameterized MediaStore.Files query (instant across deep directories) with
     * a direct filesystem scan (catches brand-new HTML/doc downloads before MediaScanner indexes them).
     */
    suspend fun scanRecentFiles(
        window: RecentTimeWindow,
        mountedFolders: List<MountedFolder>
    ): List<FileNode> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val cutoffMs = nowMs - window.durationMs
        val seenPaths = HashSet<String>(256)
        val collected = ArrayList<FileNode>(120)

        // 1. Parameterized MediaStore.Files query (instant even for deeply nested app download dirs)
        if (hasAllFilesAccess()) {
            val cutoffSec = (cutoffMs / 1000L).toString()
            val projection = arrayOf(
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.SIZE
            )
            val selection = "${MediaStore.Files.FileColumns.DATE_MODIFIED} >= ? AND ${MediaStore.Files.FileColumns.SIZE} > 0"
            val selectionArgs = arrayOf(cutoffSec)
            runCatching {
                context.contentResolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                    var rows = 0
                    while (cursor.moveToNext() && rows < 400) {
                        rows++
                        if (dataCol < 0) continue
                        val path = cursor.getString(dataCol) ?: continue
                        val file = File(path)
                        if (!file.isFile || !file.canRead()) continue
                        if (file.name.startsWith(".") || path.contains("/.folio_trash/") || path.contains("/Android/data/") || path.contains("/Android/obb/")) continue
                        val canon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                        if (seenPaths.add(canon)) {
                            collected.add(fileToNode(file, includeSummary = false, includeSnippets = false, useCacheOnly = true))
                        }
                    }
                }
            }
        }

        // 2. Direct filesystem scan so brand-new HTML / downloaded / saved files show up immediately
        val visitedDirs = HashSet<String>()
        var scannedCounter = 0
        val maxScan = 8000

        fun scanDirForRecent(dir: File, depth: Int, maxDepth: Int) {
            if (depth > maxDepth || scannedCounter >= maxScan) return
            val canonDir = runCatching { dir.canonicalPath }.getOrNull() ?: return
            if (!visitedDirs.add(canonDir)) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (scannedCounter >= maxScan) break
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (name == "Android") {
                        // Still peek into Android/media (where WeChat/WhatsApp/Telegram often drop new files!)
                        val mediaDir = File(f, "media")
                        if (mediaDir.exists() && mediaDir.isDirectory) {
                            scanDirForRecent(mediaDir, depth + 1, maxDepth)
                        }
                        continue
                    }
                    scanDirForRecent(f, depth + 1, maxDepth)
                } else if (f.isFile) {
                    scannedCounter++
                    if (f.lastModified() >= cutoffMs && f.length() > 0L) {
                        val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                        if (seenPaths.add(canon)) {
                            collected.add(fileToNode(f, includeSummary = false, includeSnippets = false, useCacheOnly = true))
                        }
                    }
                }
            }
        }

        if (hasAllFilesAccess() && deviceStorageRootFile.exists()) {
            // Prioritize the highest-frequency landing folders first so even massive storages never miss new downloads
            val priorityDirs = listOf("Download", "Documents", "Tencent", "WeiXin", "Browser", "Quark", "UC", "Pictures", "DCIM")
            for (pName in priorityDirs) {
                val pDir = File(deviceStorageRootFile, pName)
                if (pDir.exists() && pDir.isDirectory) {
                    scanDirForRecent(pDir, 0, 5)
                }
            }
            scanDirForRecent(deviceStorageRootFile, 0, 4)
        }
        if (workspaceRootFile.exists()) {
            scanDirForRecent(workspaceRootFile, 0, 5)
        }

        // 3. Also check mounted SAF folders (shallow depth 2)
        for (mount in mountedFolders.take(4)) {
            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(mount.uriString)) ?: continue
            fun scanSaf(doc: DocumentFile, depth: Int) {
                if (depth > 2) return
                for (child in doc.listFiles().take(80)) {
                    val name = child.name ?: continue
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
                        scanSaf(child, depth + 1)
                    } else if (child.lastModified() >= cutoffMs && child.length() > 0L) {
                        val key = child.uri.toString()
                        if (seenPaths.add(key)) {
                            collected.add(documentToNode(child, includeSummary = false))
                        }
                    }
                }
            }
            scanSaf(rootDoc, 0)
        }

        collected
            .sortedByDescending { it.lastModified }
            .take(150)
    }

    private fun queryUriSize(uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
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
