package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileRepository
import com.example.data.PreferencesRepository
import com.example.data.ThumbnailCache
import com.example.data.WorkspaceSeeder
import com.example.model.BreadcrumbSegment
import com.example.model.DirectoryTreeEntry
import com.example.model.DockViewMode
import com.example.model.ExtractMode
import com.example.model.FileCategory
import com.example.model.FileDetailsMeta
import com.example.model.FileNode
import com.example.model.FolioColorTag
import com.example.model.LayoutMode
import com.example.model.MountedFolder
import com.example.model.NavDirection
import com.example.model.PickerConfig
import com.example.model.QuickFilter
import com.example.model.RecentTimeWindow
import com.example.model.SearchScope
import com.example.model.SortOption
import com.example.model.StorageAnalysisResult
import com.example.model.StorageShortcut
import com.example.model.StorageUsageSummary
import com.example.model.TrashItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class FolioUiState(
    val isLoading: Boolean = true,
    val hasAllFilesAccess: Boolean = false,
    val deviceShortcuts: List<StorageShortcut> = emptyList(),
    val currentFolderId: String = "",
    val currentFolderNode: FileNode? = null,
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val siblingFolders: List<FileNode> = emptyList(),
    val subfolders: List<FileNode> = emptyList(),
    val files: List<FileNode> = emptyList(),
    val allCurrentFilesCountByCategory: Map<FileCategory, Int> = emptyMap(),
    val directoryTree: List<DirectoryTreeEntry> = emptyList(),
    val pinnedNodes: List<FileNode> = emptyList(),
    val recentNodes: List<FileNode> = emptyList(),
    val mountedFolders: List<MountedFolder> = emptyList(),
    val pinnedFolderIds: Set<String> = emptySet(),
    val expandedTreeIds: Set<String> = emptySet(),
    val dockViewMode: DockViewMode = DockViewMode.CONTENT,
    val navDirection: NavDirection = NavDirection.NONE,
    val directoryLocateSignal: Int = 0,
    val directoryScrollTopSignal: Int = 0,
    val contentScrollTopSignal: Int = 0,
    val layoutMode: LayoutMode = LayoutMode.GRID,
    val sortOption: SortOption = SortOption.NEWEST,
    val categoryFilter: FileCategory = FileCategory.ALL,
    val quickFilter: QuickFilter = QuickFilter.NONE,
    val colorTagFilter: FolioColorTag? = null,
    val nodeColorTags: Map<String, FolioColorTag> = emptyMap(),
    val showHiddenFiles: Boolean = false,
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val searchScope: SearchScope = SearchScope.CURRENT_PROJECT,
    val foldersSectionExpanded: Boolean = true,
    val selectedNodeIds: Set<String> = emptySet(),
    val previewFileIndex: Int? = null,
    val externalPreviewNode: FileNode? = null,
    val detailsTargetNode: FileNode? = null,
    val detailsMeta: FileDetailsMeta? = null,
    val renameTargetNode: FileNode? = null,
    val batchRenameTargets: List<FileNode> = emptyList(),
    val deleteTargetNodes: List<FileNode> = emptyList(),
    val transferTargetNodes: List<FileNode> = emptyList(),
    val transferIsMove: Boolean = true,
    val clipboardNodes: List<FileNode> = emptyList(),
    val clipboardIsCut: Boolean = false,
    val compressTargetNodes: List<FileNode> = emptyList(),
    val pendingExtractArchive: Pair<FileNode, String?>? = null,
    val pendingIncomingSaveUris: List<Uri> = emptyList(),
    val destinationFolders: List<Pair<FileNode, Int>> = emptyList(),
    val trashItems: List<TrashItem> = emptyList(),
    val showTrashSheet: Boolean = false,
    val storageUsage: StorageUsageSummary = StorageUsageSummary(0L, 0L, 0L),
    val storageAnalysis: StorageAnalysisResult? = null,
    val isAnalyzingStorage: Boolean = false,
    val showStorageAnalyzer: Boolean = false,
    val recentDiscoveredFiles: List<FileNode> = emptyList(),
    val recentFilesWindow: RecentTimeWindow = RecentTimeWindow.TODAY,
    val isScanningRecentFiles: Boolean = false,
    val showRecentFilesSheet: Boolean = false,
    val showCreateSheet: Boolean = false,
    val showCreateFolderDialog: Boolean = false,
    val showCreateNoteDialog: Boolean = false,
    val pickerConfig: PickerConfig = PickerConfig(),
    val snackbarMessage: String? = null
) {
    val isMultiSelecting: Boolean get() = selectedNodeIds.isNotEmpty()
    val isCurrentPinned: Boolean get() = currentFolderId in pinnedFolderIds
    val canNavigateUp: Boolean get() = breadcrumbs.size > 1
    val isSearchingOrCrossFolder: Boolean
        get() = (searchActive && searchQuery.isNotBlank()) ||
            (searchScope != SearchScope.CURRENT_FOLDER && categoryFilter != FileCategory.ALL)
}

class FolioViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    private val prefs = PreferencesRepository(application)

    private val _uiState = MutableStateFlow(FolioUiState())
    val uiState: StateFlow<FolioUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private var enrichJob: Job? = null
    private var treeJob: Job? = null
    private var recentScanJob: Job? = null

    init {
        viewModelScope.launch {
            val defaultPins = WorkspaceSeeder.ensureSeeded(getApplication())
            prefs.setDefaultPinsIfUnset(defaultPins)

            val hasAllAccess = repository.hasAllFilesAccess()
            val shortcuts = repository.getDeviceStorageShortcuts()
            val initialMounted = prefs.mountedFolders.first()
            val initialSort = prefs.sortOption.first()
            val initialLayout = prefs.layoutMode.first()
            val initialShowHidden = prefs.showHiddenFiles.first()
            val initialPins = prefs.pinnedFolderIds.first()
            val initialRecents = prefs.recentFolderIds.first()
            val savedLocation = prefs.lastLocationId.first()

            val featuredProject = File(repository.workspaceRootFile, "01_静安艺术馆")
            val defaultStartId = when {
                hasAllAccess && repository.deviceStorageRootFile.exists() -> repository.deviceStorageRootId
                featuredProject.exists() -> FileRepository.localId(featuredProject)
                else -> repository.workspaceRootId
            }

            val startId = if (savedLocation != null && repository.getNodeById(savedLocation, initialMounted, includeSummary = false) != null) {
                savedLocation
            } else {
                defaultStartId
            }

            val initialExpanded = buildSet {
                add(repository.workspaceRootId)
                add(startId)
                if (hasAllAccess) add(repository.deviceStorageRootId)
                if (featuredProject.exists()) add(FileRepository.localId(featuredProject))
            }

            val initialColorTags = parseColorTagMap(prefs.nodeColorTags.first())
            val initialStorageUsage = repository.getStorageUsageSummary()
            val initialTrash = repository.listTrashItems()

            _uiState.update {
                it.copy(
                    hasAllFilesAccess = hasAllAccess,
                    deviceShortcuts = shortcuts,
                    currentFolderId = startId,
                    mountedFolders = initialMounted,
                    pinnedFolderIds = initialPins,
                    sortOption = initialSort,
                    layoutMode = initialLayout,
                    showHiddenFiles = initialShowHidden,
                    expandedTreeIds = initialExpanded,
                    nodeColorTags = initialColorTags,
                    storageUsage = initialStorageUsage,
                    trashItems = initialTrash
                )
            }
            refreshPinnedAndRecent(initialPins, initialRecents, initialMounted)
            refreshCurrentLocation()

            // Observe ONLY preferences that actually change sort/layout/mounts/hidden
            launch {
                combine(
                    prefs.mountedFolders,
                    prefs.sortOption,
                    prefs.layoutMode,
                    prefs.showHiddenFiles
                ) { mounted, sort, layout, showHidden ->
                    Quad(mounted, sort, layout, showHidden)
                }
                    .distinctUntilChanged()
                    .collect { (mounted, sort, layout, showHidden) ->
                        val prev = _uiState.value
                        val changed = prev.mountedFolders != mounted ||
                            prev.sortOption != sort ||
                            prev.layoutMode != layout ||
                            prev.showHiddenFiles != showHidden
                        if (changed) {
                            _uiState.update {
                                it.copy(
                                    mountedFolders = mounted,
                                    sortOption = sort,
                                    layoutMode = layout,
                                    showHiddenFiles = showHidden
                                )
                            }
                            refreshCurrentLocation()
                        }
                    }
            }

            launch {
                combine(
                    prefs.pinnedFolderIds,
                    prefs.recentFolderIds,
                    prefs.mountedFolders
                ) { pins, recents, mounted -> Triple(pins, recents, mounted) }
                    .distinctUntilChanged()
                    .collect { (pins, recents, mounted) ->
                        _uiState.update { it.copy(pinnedFolderIds = pins) }
                        refreshPinnedAndRecent(pins, recents, mounted)
                    }
            }

            launch {
                prefs.nodeColorTags
                    .distinctUntilChanged()
                    .collect { rawTags ->
                        val parsed = parseColorTagMap(rawTags)
                        val prev = _uiState.value.nodeColorTags
                        if (parsed != prev) {
                            _uiState.update { it.copy(nodeColorTags = parsed) }
                            if (_uiState.value.colorTagFilter != null) {
                                refreshCurrentLocation()
                            }
                        }
                    }
            }
        }
    }

    private fun parseColorTagMap(raw: Map<String, String>): Map<String, FolioColorTag> {
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, FolioColorTag>(raw.size)
        for ((k, v) in raw) {
            FolioColorTag.entries.firstOrNull { it.name == v }?.let { out[k] = it }
        }
        return out
    }

    private var dualPaneActive: Boolean = false

    fun setDualPaneActive(active: Boolean) {
        if (dualPaneActive == active) return
        dualPaneActive = active
        if (active) {
            ensureDirectoryTreeLoaded()
        }
    }

    fun ensureDirectoryTreeLoaded() {
        val state = _uiState.value
        if (state.currentFolderId.isNotBlank()) {
            _uiState.update { cur ->
                val ancestorIds = cur.breadcrumbs.map { it.id }
                cur.copy(expandedTreeIds = cur.expandedTreeIds + ancestorIds + cur.currentFolderId)
            }
            refreshDirectoryTreeOnly(locateOnComplete = true)
        }
    }

    fun refreshStoragePermissionState() {
        val granted = repository.hasAllFilesAccess()
        val shortcuts = repository.getDeviceStorageShortcuts()
        val prev = _uiState.value.hasAllFilesAccess
        if (granted != prev || shortcuts != _uiState.value.deviceShortcuts) {
            _uiState.update {
                it.copy(
                    hasAllFilesAccess = granted,
                    deviceShortcuts = shortcuts,
                    expandedTreeIds = if (granted) it.expandedTreeIds + repository.deviceStorageRootId else it.expandedTreeIds
                )
            }
            if (granted && !prev) {
                showMessage("已解锁手机内部存储与 Download 根目录")
                if (repository.deviceStorageRootFile.exists()) {
                    navigateToFolder(repository.deviceStorageRootId, switchToContent = true)
                    return
                }
            }
            refreshCurrentLocation()
            if (_uiState.value.dockViewMode == DockViewMode.DIRECTORY || dualPaneActive) {
                refreshDirectoryTreeOnly()
            }
        }
        refreshStorageUsage()
    }

    fun configurePickerMode(config: PickerConfig) {
        _uiState.update { state ->
            val autoCategory = when {
                config.mimeTypeFilter.startsWith("image/") -> FileCategory.IMAGE
                config.mimeTypeFilter == "application/pdf" -> FileCategory.PDF
                config.mimeTypeFilter.startsWith("text/csv") -> FileCategory.TABLE
                config.mimeTypeFilter.startsWith("text/") -> FileCategory.TEXT
                else -> state.categoryFilter
            }
            state.copy(
                pickerConfig = config,
                categoryFilter = if (config.isPickerMode) autoCategory else state.categoryFilter
            )
        }
        refreshCurrentLocation()
    }

    fun setDockViewMode(mode: DockViewMode) {
        if (mode == DockViewMode.DIRECTORY) {
            _uiState.update { state ->
                val ancestorIds = state.breadcrumbs.map { it.id }
                val patchedTree = state.directoryTree.map { entry ->
                    entry.copy(isCurrent = entry.node.id == state.currentFolderId)
                }
                state.copy(
                    dockViewMode = mode,
                    expandedTreeIds = state.expandedTreeIds + ancestorIds + state.currentFolderId,
                    directoryTree = patchedTree
                )
            }
            refreshDirectoryTreeOnly(locateOnComplete = true)
        } else {
            _uiState.update { it.copy(dockViewMode = mode) }
        }
    }

    fun requestScrollToTop(mode: DockViewMode) {
        _uiState.update { state ->
            when (mode) {
                DockViewMode.DIRECTORY -> state.copy(directoryScrollTopSignal = state.directoryScrollTopSignal + 1)
                DockViewMode.CONTENT -> state.copy(contentScrollTopSignal = state.contentScrollTopSignal + 1)
            }
        }
    }

    fun navigateToFolder(
        folderId: String,
        switchToContent: Boolean = false,
        direction: NavDirection? = null
    ) {
        val state = _uiState.value
        if (folderId == state.currentFolderId && (!switchToContent || state.dockViewMode == DockViewMode.CONTENT)) {
            return
        }
        val inferredDirection = direction ?: inferNavDirection(
            fromId = state.currentFolderId,
            toId = folderId,
            breadcrumbs = state.breadcrumbs
        )
        val nextMode = if (switchToContent) DockViewMode.CONTENT else state.dockViewMode

        // Instant O(1) RAM cache hit -> zero-frame latency transition!
        val cachedNodes = if (!state.isSearchingOrCrossFolder) {
            repository.getCachedListingSync(folderId, state.showHiddenFiles)
        } else null

        val quickTitleNode = (state.subfolders + state.siblingFolders + state.pinnedNodes + state.recentNodes)
            .firstOrNull { it.id == folderId }

        _uiState.update { current ->
            if (cachedNodes != null) {
                val (folders, files, counts) = partitionAndSort(
                    cachedNodes,
                    current.categoryFilter,
                    current.quickFilter,
                    current.colorTagFilter,
                    current.nodeColorTags,
                    current.sortOption
                )
                current.copy(
                    currentFolderId = folderId,
                    currentFolderNode = quickTitleNode ?: current.currentFolderNode,
                    subfolders = folders,
                    files = files,
                    allCurrentFilesCountByCategory = counts,
                    selectedNodeIds = emptySet(),
                    previewFileIndex = null,
                    dockViewMode = nextMode,
                    navDirection = inferredDirection
                )
            } else {
                current.copy(
                    currentFolderId = folderId,
                    currentFolderNode = quickTitleNode ?: current.currentFolderNode,
                    selectedNodeIds = emptySet(),
                    previewFileIndex = null,
                    dockViewMode = nextMode,
                    navDirection = inferredDirection
                )
            }
        }

        // Fire recent-folder persistence in background (never block folder transition!)
        viewModelScope.launch {
            prefs.recordRecentFolder(folderId)
        }
        refreshCurrentLocation()
    }

    private fun inferNavDirection(
        fromId: String,
        toId: String,
        breadcrumbs: List<BreadcrumbSegment>
    ): NavDirection {
        if (fromId.isBlank() || fromId == toId) return NavDirection.NONE
        val crumbIdx = breadcrumbs.indexOfFirst { it.id == toId }
        if (crumbIdx in 0 until breadcrumbs.lastIndex) return NavDirection.EXIT
        if (FileRepository.isLocalId(fromId) && FileRepository.isLocalId(toId)) {
            val fromPath = FileRepository.pathFromLocalId(fromId).trimEnd('/')
            val toPath = FileRepository.pathFromLocalId(toId).trimEnd('/')
            if (toPath.startsWith("$fromPath/")) return NavDirection.ENTER
            if (fromPath.startsWith("$toPath/")) return NavDirection.EXIT
        }
        return NavDirection.LATERAL
    }

    fun navigateUp(): Boolean {
        val crumbs = _uiState.value.breadcrumbs
        if (crumbs.size <= 1) return false
        val parent = crumbs[crumbs.size - 2]
        navigateToFolder(parent.id, direction = NavDirection.EXIT)
        return true
    }

    fun toggleTreeNodeExpand(folderId: String) {
        _uiState.update { state ->
            val updated = if (folderId in state.expandedTreeIds) {
                state.expandedTreeIds - folderId
            } else {
                state.expandedTreeIds + folderId
            }
            state.copy(expandedTreeIds = updated)
        }
        refreshDirectoryTreeOnly()
    }

    fun toggleFoldersSectionExpanded() {
        _uiState.update { it.copy(foldersSectionExpanded = !it.foldersSectionExpanded) }
    }

    fun setCategoryFilter(category: FileCategory) {
        _uiState.update { it.copy(categoryFilter = category, previewFileIndex = null) }
        refreshCurrentLocation()
    }

    fun setQuickFilter(filter: QuickFilter) {
        val next = if (_uiState.value.quickFilter == filter) QuickFilter.NONE else filter
        _uiState.update { it.copy(quickFilter = next, previewFileIndex = null) }
        refreshCurrentLocation()
    }

    fun setColorTagFilter(tag: FolioColorTag?) {
        val next = if (_uiState.value.colorTagFilter == tag) null else tag
        _uiState.update { it.copy(colorTagFilter = next, previewFileIndex = null) }
        refreshCurrentLocation()
    }

    fun setNodeColorTag(nodeId: String, tag: FolioColorTag?) {
        _uiState.update { state ->
            val updated = state.nodeColorTags.toMutableMap()
            if (tag == null) updated.remove(nodeId) else updated[nodeId] = tag
            state.copy(nodeColorTags = updated)
        }
        viewModelScope.launch {
            prefs.setNodeColorTag(nodeId, tag?.name)
            if (_uiState.value.colorTagFilter != null) {
                refreshCurrentLocation()
            }
        }
    }

    fun toggleShowHiddenFiles() {
        val next = !_uiState.value.showHiddenFiles
        _uiState.update { it.copy(showHiddenFiles = next) }
        viewModelScope.launch {
            prefs.setShowHiddenFiles(next)
        }
        refreshCurrentLocation()
    }

    fun setSearchScope(scope: SearchScope) {
        _uiState.update { it.copy(searchScope = scope, previewFileIndex = null) }
        refreshCurrentLocation()
    }

    fun toggleSearchActive(active: Boolean? = null) {
        _uiState.update { state ->
            val next = active ?: !state.searchActive
            state.copy(
                searchActive = next,
                searchQuery = if (!next) "" else state.searchQuery,
                dockViewMode = if (next) DockViewMode.CONTENT else state.dockViewMode
            )
        }
        refreshCurrentLocation()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, previewFileIndex = null) }
        refreshCurrentLocation()
    }

    fun setSortOption(option: SortOption) {
        // Immediately re-sort in memory for zero-latency UI response, then persist
        _uiState.update { state ->
            state.copy(
                sortOption = option,
                subfolders = sortNodes(state.subfolders, option),
                files = sortNodes(state.files, option)
            )
        }
        viewModelScope.launch {
            prefs.setSortOption(option)
        }
    }

    fun toggleLayoutMode() {
        val next = if (_uiState.value.layoutMode == LayoutMode.GRID) LayoutMode.LIST else LayoutMode.GRID
        _uiState.update { it.copy(layoutMode = next) }
        viewModelScope.launch {
            prefs.setLayoutMode(next)
        }
    }

    fun togglePinFolder(folderId: String) {
        viewModelScope.launch {
            prefs.togglePin(folderId)
        }
    }

    fun registerMountedFolder(uri: Uri) {
        viewModelScope.launch {
            val doc = DocumentFile.fromTreeUri(getApplication(), uri)
            val name = doc?.name?.takeIf { it.isNotBlank() } ?: "本机目录"
            prefs.addMountedFolder(uri.toString(), name)
            val newId = FileRepository.safId(doc?.uri ?: uri)
            showMessage("已挂载目录：$name")
            navigateToFolder(newId, switchToContent = true)
        }
    }

    fun unmountFolder(uriString: String) {
        viewModelScope.launch {
            prefs.removeMountedFolder(uriString)
            if (_uiState.value.currentFolderId.contains(uriString)) {
                navigateToFolder(repository.workspaceRootId)
            }
            showMessage("已移除挂载目录")
        }
    }

    fun openFilePreview(fileNode: FileNode) {
        val index = _uiState.value.files.indexOfFirst { it.id == fileNode.id }
        if (index >= 0) {
            _uiState.update { it.copy(previewFileIndex = index) }
        }
    }

    fun closeFilePreview() {
        _uiState.update { it.copy(previewFileIndex = null) }
    }

    fun updatePreviewIndex(index: Int) {
        _uiState.update { it.copy(previewFileIndex = index.coerceIn(0, (it.files.size - 1).coerceAtLeast(0))) }
    }

    fun toggleSelection(nodeId: String) {
        _uiState.update { state ->
            val updated = if (nodeId in state.selectedNodeIds) {
                state.selectedNodeIds - nodeId
            } else {
                state.selectedNodeIds + nodeId
            }
            state.copy(selectedNodeIds = updated)
        }
    }

    fun addSelection(nodeId: String): Boolean {
        if (nodeId in _uiState.value.selectedNodeIds) return false
        _uiState.update { it.copy(selectedNodeIds = it.selectedNodeIds + nodeId) }
        return true
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedNodeIds = emptySet()) }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val pool = if (state.files.isNotEmpty()) state.files else state.subfolders
            state.copy(selectedNodeIds = pool.map { it.id }.toSet())
        }
    }

    fun invertSelection() {
        _uiState.update { state ->
            val poolIds = (if (state.files.isNotEmpty()) state.files else state.subfolders).map { it.id }.toSet()
            state.copy(selectedNodeIds = poolIds - state.selectedNodeIds)
        }
    }

    suspend fun listSubfoldersForBreadcrumb(folderId: String): List<FileNode> {
        return repository.listSubfoldersOf(folderId, _uiState.value.mountedFolders, _uiState.value.showHiddenFiles)
    }

    fun openExternalPreview(node: FileNode) {
        _uiState.update { it.copy(externalPreviewNode = node) }
    }

    fun closeExternalPreview() {
        _uiState.update { it.copy(externalPreviewNode = null) }
    }

    fun handleIncomingViewUri(uri: Uri, mimeHint: String?) {
        viewModelScope.launch {
            val resolved = repository.resolveIncomingViewUri(uri, mimeHint)
            if (resolved == null) {
                showMessage("无法打开该外部文件")
                return@launch
            }
            if (resolved.isDirectory) {
                navigateToFolder(resolved.id, switchToContent = true)
            } else {
                _uiState.update { it.copy(externalPreviewNode = resolved) }
            }
        }
    }

    fun handleIncomingShareUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val destinations = repository.listAllDestinationFolders(_uiState.value.mountedFolders)
            _uiState.update {
                it.copy(
                    pendingIncomingSaveUris = uris,
                    destinationFolders = destinations
                )
            }
        }
    }

    fun confirmSaveIncomingShares(destinationFolderId: String) {
        val uris = _uiState.value.pendingIncomingSaveUris
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            for (uri in uris) {
                val res = repository.importUriToFolder(uri, destinationFolderId, _uiState.value.mountedFolders)
                if (res.isSuccess) count++
            }
            _uiState.update { it.copy(pendingIncomingSaveUris = emptyList()) }
            if (count > 0) {
                showMessage("已保存 $count 个分享文件")
                navigateToFolder(destinationFolderId, switchToContent = true)
                refreshCurrentLocation()
            } else {
                showMessage("保存分享文件失败")
            }
        }
    }

    fun closeIncomingSharePicker() {
        _uiState.update { it.copy(pendingIncomingSaveUris = emptyList()) }
    }

    fun openCompressDialog(nodes: List<FileNode>) {
        if (nodes.isEmpty()) return
        _uiState.update { it.copy(compressTargetNodes = nodes) }
    }

    fun closeCompressDialog() {
        _uiState.update { it.copy(compressTargetNodes = emptyList()) }
    }

    fun confirmCompress(archiveName: String, password: String?) {
        val targets = _uiState.value.compressTargetNodes
        val destFolderId = _uiState.value.currentFolderId
        if (targets.isEmpty() || destFolderId.isBlank()) return
        _uiState.update { it.copy(compressTargetNodes = emptyList(), selectedNodeIds = emptySet()) }
        showMessage("正在压缩 ${targets.size} 个项目…")
        viewModelScope.launch {
            val res = repository.compressNodes(targets, destFolderId, archiveName, password)
            if (res.isSuccess) {
                val created = res.getOrNull()
                val encHint = if (!password.isNullOrEmpty()) "（已加密）" else ""
                showMessage("已压缩为「${created?.name ?: "$archiveName.zip"}」$encHint")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "压缩失败")
            }
        }
    }

    fun extractArchive(node: FileNode, mode: ExtractMode, password: String? = null) {
        if (mode == ExtractMode.PICK_DESTINATION) {
            viewModelScope.launch {
                val destinations = repository.listAllDestinationFolders(_uiState.value.mountedFolders)
                _uiState.update {
                    it.copy(
                        pendingExtractArchive = node to password,
                        destinationFolders = destinations
                    )
                }
            }
            return
        }
        viewModelScope.launch {
            showMessage("正在解压「${node.name}」…")
            val res = repository.extractArchive(
                node = node,
                mode = mode,
                destinationFolderId = if (mode == ExtractMode.CURRENT_DIR) _uiState.value.currentFolderId else null,
                password = password
            )
            if (res.isSuccess) {
                val (dir, count) = res.getOrThrow()
                showMessage("已解压 $count 个文件到「${dir.name}」")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "解压失败")
            }
        }
    }

    fun executeExtractToDestination(destinationFolderId: String) {
        val pending = _uiState.value.pendingExtractArchive ?: return
        val (node, password) = pending
        _uiState.update { it.copy(pendingExtractArchive = null) }
        viewModelScope.launch {
            showMessage("正在解压「${node.name}」…")
            val res = repository.extractArchive(
                node = node,
                mode = ExtractMode.PICK_DESTINATION,
                destinationFolderId = destinationFolderId,
                password = password
            )
            if (res.isSuccess) {
                val (dir, count) = res.getOrThrow()
                showMessage("已解压 $count 个文件到「${dir.name}」")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "解压失败")
            }
        }
    }

    fun closePendingExtractPicker() {
        _uiState.update { it.copy(pendingExtractArchive = null) }
    }

    // Floating macOS-style Clipboard Tray (Cut / Copy across folders)
    fun stageToClipboard(nodes: List<FileNode>, isCut: Boolean) {
        if (nodes.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboardNodes = nodes,
                clipboardIsCut = isCut,
                selectedNodeIds = emptySet()
            )
        }
        showMessage(if (isCut) "已剪切 ${nodes.size} 项，前往目标目录即可粘贴" else "已复制 ${nodes.size} 项，前往目标目录即可粘贴")
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboardNodes = emptyList()) }
    }

    fun pasteClipboardToCurrentFolder() {
        val nodes = _uiState.value.clipboardNodes
        val isCut = _uiState.value.clipboardIsCut
        val destId = _uiState.value.currentFolderId
        if (nodes.isEmpty() || destId.isBlank()) return
        viewModelScope.launch {
            var ok = 0
            var lastError: String? = null
            for (node in nodes) {
                val res = if (isCut) {
                    repository.moveNode(node, destId, _uiState.value.mountedFolders)
                } else {
                    repository.copyNode(node, destId, _uiState.value.mountedFolders)
                }
                if (res.isSuccess) ok++ else lastError = res.exceptionOrNull()?.message
            }
            _uiState.update {
                it.copy(
                    clipboardNodes = if (ok > 0 && isCut) emptyList() else it.clipboardNodes,
                    previewFileIndex = if (isCut && ok > 0) null else it.previewFileIndex
                )
            }
            if (ok > 0) {
                showMessage(if (isCut) "已移动 $ok 项到当前目录" else "已粘贴 $ok 项到当前目录")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(lastError ?: "粘贴失败")
            }
        }
    }

    fun openTransferPickerFromClipboard() {
        val nodes = _uiState.value.clipboardNodes
        if (nodes.isEmpty()) return
        openTransferPicker(nodes, isMove = _uiState.value.clipboardIsCut)
    }

    fun getSelectedNodes(): List<FileNode> {
        val ids = _uiState.value.selectedNodeIds
        return (_uiState.value.subfolders + _uiState.value.files).filter { it.id in ids }
    }

    fun openDetails(node: FileNode) {
        _uiState.update { it.copy(detailsTargetNode = node, detailsMeta = null) }
        viewModelScope.launch {
            val meta = repository.loadFileDetailsMeta(node)
            _uiState.update { state ->
                if (state.detailsTargetNode?.id == node.id) state.copy(detailsMeta = meta) else state
            }
        }
    }

    fun closeDetails() {
        _uiState.update { it.copy(detailsTargetNode = null, detailsMeta = null) }
    }

    fun openRenameDialog(node: FileNode) {
        _uiState.update { it.copy(renameTargetNode = node) }
    }

    fun closeRenameDialog() {
        _uiState.update { it.copy(renameTargetNode = null) }
    }

    fun confirmRename(newName: String) {
        val target = _uiState.value.renameTargetNode ?: return
        viewModelScope.launch {
            val result = repository.renameNode(target, newName, _uiState.value.mountedFolders)
            _uiState.update { it.copy(renameTargetNode = null) }
            if (result.isSuccess) {
                ThumbnailCache.evictAll()
                showMessage("已重命名为「$newName」")
                refreshCurrentLocation()
            } else {
                showMessage(result.exceptionOrNull()?.message ?: "重命名失败")
            }
        }
    }

    fun openBatchRenameDialog(nodes: List<FileNode>) {
        if (nodes.isEmpty()) return
        _uiState.update { it.copy(batchRenameTargets = nodes) }
    }

    fun closeBatchRenameDialog() {
        _uiState.update { it.copy(batchRenameTargets = emptyList()) }
    }

    fun confirmBatchRename(renamePairs: List<Pair<FileNode, String>>) {
        val changes = renamePairs.filter { (node, newName) -> newName.isNotBlank() && node.name != newName }
        _uiState.update { it.copy(batchRenameTargets = emptyList()) }
        if (changes.isEmpty()) return
        viewModelScope.launch {
            val mounted = _uiState.value.mountedFolders
            var renamedCount = 0
            // Two-pass staging when a target name collides with another source in the same batch
            val sourceNames = changes.map { it.first.name }.toSet()
            val stagedNodes = ArrayList<Pair<FileNode, String>>(changes.size)
            val stamp = System.currentTimeMillis()
            for ((idx, pair) in changes.withIndex()) {
                val (node, targetName) = pair
                if (targetName in sourceNames && node.localPath != null) {
                    val tempName = ".folio_br_${stamp}_${idx}_${node.name}"
                    val stageRes = repository.renameNode(node, tempName, mounted)
                    if (stageRes.isSuccess) {
                        stagedNodes.add(stageRes.getOrThrow() to targetName)
                    }
                } else {
                    stagedNodes.add(node to targetName)
                }
            }
            for ((node, targetName) in stagedNodes) {
                val res = repository.renameNode(node, targetName, mounted)
                if (res.isSuccess) renamedCount++
            }
            _uiState.update { it.copy(selectedNodeIds = emptySet()) }
            if (renamedCount > 0) {
                ThumbnailCache.evictAll()
                showMessage("已批量重命名 $renamedCount 个项目")
                refreshCurrentLocation()
            } else {
                showMessage("批量重命名失败，可能存在同名文件冲突")
            }
        }
    }

    fun openDeleteConfirmation(nodes: List<FileNode>) {
        if (nodes.isEmpty()) return
        _uiState.update { it.copy(deleteTargetNodes = nodes) }
    }

    fun closeDeleteConfirmation() {
        _uiState.update { it.copy(deleteTargetNodes = emptyList()) }
    }

    fun confirmMoveToTrash() {
        val targets = _uiState.value.deleteTargetNodes
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var trashedCount = 0
            var deletedCount = 0
            for (node in targets) {
                val res = repository.moveNodeToTrash(node, _uiState.value.mountedFolders)
                if (res.isSuccess) {
                    if (res.getOrNull() == true) trashedCount++ else deletedCount++
                }
            }
            val updatedTrash = repository.listTrashItems()
            _uiState.update {
                it.copy(
                    deleteTargetNodes = emptyList(),
                    selectedNodeIds = emptySet(),
                    previewFileIndex = null,
                    trashItems = updatedTrash
                )
            }
            when {
                trashedCount > 0 -> showMessage("已移入回收站 $trashedCount 项（7 天内可还原）")
                deletedCount > 0 -> showMessage("已永久删除 $deletedCount 项")
                else -> showMessage("删除失败")
            }
            refreshCurrentLocation()
            refreshStorageUsage()
        }
    }

    fun confirmPermanentDelete() {
        val targets = _uiState.value.deleteTargetNodes
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var successCount = 0
            for (node in targets) {
                if (repository.deleteNode(node, _uiState.value.mountedFolders).isSuccess) {
                    successCount++
                }
            }
            _uiState.update {
                it.copy(
                    deleteTargetNodes = emptyList(),
                    selectedNodeIds = emptySet(),
                    previewFileIndex = null
                )
            }
            showMessage("已彻底删除 $successCount 项")
            refreshCurrentLocation()
            refreshStorageUsage()
        }
    }

    fun openTrashSheet() {
        _uiState.update { it.copy(showTrashSheet = true) }
        refreshTrashList()
    }

    fun closeTrashSheet() {
        _uiState.update { it.copy(showTrashSheet = false) }
    }

    fun refreshTrashList() {
        viewModelScope.launch {
            val items = repository.listTrashItems()
            _uiState.update { it.copy(trashItems = items) }
        }
    }

    fun restoreTrashItem(item: TrashItem) {
        viewModelScope.launch {
            val res = repository.restoreTrashItem(item.id)
            val updated = repository.listTrashItems()
            _uiState.update { it.copy(trashItems = updated) }
            if (res.isSuccess) {
                showMessage("已还原「${item.originalName}」")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "还原失败")
            }
        }
    }

    fun deleteTrashItemPermanently(item: TrashItem) {
        viewModelScope.launch {
            val res = repository.deleteTrashItemPermanently(item.id)
            val updated = repository.listTrashItems()
            _uiState.update { it.copy(trashItems = updated) }
            if (res.isSuccess) {
                showMessage("已彻底删除「${item.originalName}」")
                refreshStorageUsage()
            } else {
                showMessage("彻底删除失败")
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val res = repository.emptyTrash()
            val updated = repository.listTrashItems()
            _uiState.update { it.copy(trashItems = updated) }
            if (res.isSuccess) {
                showMessage("已清空回收站（共释放 ${res.getOrNull() ?: 0} 项）")
                refreshStorageUsage()
            } else {
                showMessage("清空回收站失败")
            }
        }
    }

    fun refreshStorageUsage() {
        val summary = repository.getStorageUsageSummary()
        _uiState.update { it.copy(storageUsage = summary) }
    }

    fun openStorageAnalyzer() {
        refreshStorageUsage()
        _uiState.update { it.copy(showStorageAnalyzer = true) }
        if (_uiState.value.storageAnalysis == null && !_uiState.value.isAnalyzingStorage) {
            runStorageAnalysis()
        }
    }

    fun closeStorageAnalyzer() {
        _uiState.update { it.copy(showStorageAnalyzer = false) }
    }

    fun runStorageAnalysis() {
        if (_uiState.value.isAnalyzingStorage) return
        _uiState.update { it.copy(isAnalyzingStorage = true) }
        viewModelScope.launch {
            val usage = repository.getStorageUsageSummary()
            val result = repository.analyzeStorage()
            _uiState.update {
                it.copy(
                    storageUsage = usage,
                    storageAnalysis = result,
                    isAnalyzingStorage = false
                )
            }
        }
    }

    fun openRecentFilesSheet() {
        _uiState.update { it.copy(showRecentFilesSheet = true) }
        scanRecentFiles()
    }

    fun closeRecentFilesSheet() {
        _uiState.update { it.copy(showRecentFilesSheet = false) }
    }

    fun setRecentFilesWindow(window: RecentTimeWindow) {
        if (_uiState.value.recentFilesWindow == window && _uiState.value.recentDiscoveredFiles.isNotEmpty()) {
            return
        }
        _uiState.update { it.copy(recentFilesWindow = window) }
        scanRecentFiles(window)
    }

    fun scanRecentFiles(window: RecentTimeWindow = _uiState.value.recentFilesWindow) {
        recentScanJob?.cancel()
        _uiState.update { it.copy(isScanningRecentFiles = true) }
        recentScanJob = viewModelScope.launch {
            val results = repository.scanRecentFiles(
                window = window,
                mountedFolders = _uiState.value.mountedFolders
            )
            _uiState.update { state ->
                if (state.recentFilesWindow == window) {
                    state.copy(
                        recentDiscoveredFiles = results,
                        isScanningRecentFiles = false
                    )
                } else {
                    state
                }
            }
        }
    }

    fun locateFileFolder(node: FileNode) {
        val parentId = node.parentId
        _uiState.update { it.copy(showRecentFilesSheet = false) }
        if (!parentId.isNullOrBlank()) {
            navigateToFolder(parentId, switchToContent = true)
            showMessage("已定位到「${node.name}」所在目录")
        }
    }

    fun trashNodeFromAnalyzer(node: FileNode) {
        viewModelScope.launch {
            val res = repository.moveNodeToTrash(node, _uiState.value.mountedFolders)
            if (res.isSuccess) {
                val updatedTrash = repository.listTrashItems()
                _uiState.update { state ->
                    val prev = state.storageAnalysis
                    val patchedAnalysis = prev?.copy(
                        largeFiles = prev.largeFiles.filterNot { it.id == node.id },
                        apkFiles = prev.apkFiles.filterNot { it.id == node.id },
                        recentDownloads = prev.recentDownloads.filterNot { it.id == node.id },
                        duplicateGroups = prev.duplicateGroups.mapNotNull { g ->
                            val rem = g.files.filterNot { it.id == node.id }
                            if (rem.size >= 2) g.copy(files = rem) else null
                        }
                    )
                    state.copy(
                        trashItems = updatedTrash,
                        storageAnalysis = patchedAnalysis,
                        storageUsage = repository.getStorageUsageSummary()
                    )
                }
                showMessage("已将「${node.name}」移入回收站")
                refreshCurrentLocation()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "移除失败")
            }
        }
    }

    fun openFolderFromAnalyzer(folder: FileNode) {
        _uiState.update { it.copy(showStorageAnalyzer = false) }
        navigateToFolder(folder.id, switchToContent = true)
    }

    fun cleanEmptyFoldersFromAnalyzer(folders: List<FileNode>) {
        if (folders.isEmpty()) return
        viewModelScope.launch {
            val removed = repository.cleanEmptyFolders(folders)
            if (removed > 0) {
                val removedIds = folders.map { it.id }.toSet()
                _uiState.update { state ->
                    val prev = state.storageAnalysis
                    val patched = prev?.copy(
                        emptyFolders = prev.emptyFolders.filterNot { it.id in removedIds }
                    )
                    state.copy(
                        storageAnalysis = patched,
                        storageUsage = repository.getStorageUsageSummary()
                    )
                }
                showMessage("已清理 $removed 个空文件夹")
                refreshCurrentLocation()
            } else {
                showMessage("未发现可清理的空文件夹")
            }
        }
    }

    fun openTransferPicker(nodes: List<FileNode>, isMove: Boolean) {
        if (nodes.isEmpty()) return
        viewModelScope.launch {
            val destinations = repository.listAllDestinationFolders(_uiState.value.mountedFolders)
            _uiState.update {
                it.copy(
                    transferTargetNodes = nodes,
                    transferIsMove = isMove,
                    destinationFolders = destinations
                )
            }
        }
    }

    fun closeTransferPicker() {
        _uiState.update { it.copy(transferTargetNodes = emptyList()) }
    }

    fun executeTransfer(destinationFolderId: String) {
        val targets = _uiState.value.transferTargetNodes
        val isMove = _uiState.value.transferIsMove
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            var lastError: String? = null
            for (node in targets) {
                val res = if (isMove) {
                    repository.moveNode(node, destinationFolderId, _uiState.value.mountedFolders)
                } else {
                    repository.copyNode(node, destinationFolderId, _uiState.value.mountedFolders)
                }
                if (res.isSuccess) ok++ else lastError = res.exceptionOrNull()?.message
            }
            _uiState.update {
                it.copy(
                    transferTargetNodes = emptyList(),
                    clipboardNodes = if (ok > 0 && isMove) emptyList() else it.clipboardNodes,
                    selectedNodeIds = emptySet(),
                    previewFileIndex = if (isMove) null else it.previewFileIndex
                )
            }
            if (ok > 0) {
                showMessage(if (isMove) "已移动 $ok 项" else "已复制 $ok 项")
                refreshCurrentLocation()
                refreshStorageUsage()
            } else {
                showMessage(lastError ?: "操作失败")
            }
        }
    }

    fun setShowCreateSheet(show: Boolean) {
        _uiState.update { it.copy(showCreateSheet = show) }
    }

    fun setShowCreateFolderDialog(show: Boolean) {
        _uiState.update { it.copy(showCreateFolderDialog = show, showCreateSheet = false) }
    }

    fun setShowCreateNoteDialog(show: Boolean) {
        _uiState.update { it.copy(showCreateNoteDialog = show, showCreateSheet = false) }
    }

    fun createNewFolder(name: String) {
        viewModelScope.launch {
            val res = repository.createFolder(_uiState.value.currentFolderId, name, _uiState.value.mountedFolders)
            _uiState.update { it.copy(showCreateFolderDialog = false) }
            if (res.isSuccess) {
                showMessage("已新建文件夹「${res.getOrNull()?.name ?: name}」")
                refreshCurrentLocation()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "新建文件夹失败")
            }
        }
    }

    fun createNewNote(name: String, content: String) {
        viewModelScope.launch {
            val res = repository.createTextFile(
                _uiState.value.currentFolderId,
                name,
                content,
                _uiState.value.mountedFolders
            )
            _uiState.update { it.copy(showCreateNoteDialog = false) }
            if (res.isSuccess) {
                showMessage("已创建文档「${res.getOrNull()?.name ?: name}」")
                refreshCurrentLocation()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "新建文档失败")
            }
        }
    }

    fun importExternalUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            for (uri in uris) {
                val res = repository.importUriToFolder(uri, _uiState.value.currentFolderId, _uiState.value.mountedFolders)
                if (res.isSuccess) count++
            }
            if (count > 0) {
                showMessage("已导入 $count 个文件到当前目录")
                refreshCurrentLocation()
            } else {
                showMessage("导入文件失败")
            }
        }
    }

    fun saveEditedText(node: FileNode, newContent: String) {
        viewModelScope.launch {
            val res = repository.saveTextContent(node, newContent)
            if (res.isSuccess) {
                showMessage("已保存文档修改")
                refreshCurrentLocation()
            } else {
                showMessage("保存失败")
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    private fun refreshPinnedAndRecent(
        pins: Set<String>,
        recents: List<String>,
        mounted: List<MountedFolder>
    ) {
        viewModelScope.launch {
            val pinNodes = pins.mapNotNull { repository.getNodeById(it, mounted, includeSummary = true) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
            val recentNodes = recents.mapNotNull { repository.getNodeById(it, mounted, includeSummary = false) }.take(6)
            _uiState.update { it.copy(pinnedNodes = pinNodes, recentNodes = recentNodes) }
        }
    }

    private fun refreshDirectoryTreeOnly(locateOnComplete: Boolean = false) {
        treeJob?.cancel()
        treeJob = viewModelScope.launch {
            val state = _uiState.value
            val targetId = state.currentFolderId
            val tree = repository.buildDirectoryTree(
                expandedIds = state.expandedTreeIds,
                currentFolderId = targetId,
                pinnedIds = state.pinnedFolderIds,
                mountedFolders = state.mountedFolders,
                showHidden = state.showHiddenFiles
            )
            _uiState.update { current ->
                current.copy(
                    directoryTree = tree,
                    directoryLocateSignal = if (locateOnComplete && current.currentFolderId == targetId) {
                        current.directoryLocateSignal + 1
                    } else {
                        current.directoryLocateSignal
                    }
                )
            }
        }
    }

    fun refreshCurrentLocation() {
        refreshJob?.cancel()
        enrichJob?.cancel()
        refreshJob = viewModelScope.launch {
            val state = _uiState.value
            val targetFolderId = state.currentFolderId
            if (targetFolderId.isBlank()) return@launch
            val mounted = state.mountedFolders
            val showHidden = state.showHiddenFiles

            val isScopedSearchOrFilter = (state.searchActive && state.searchQuery.isNotBlank()) ||
                (state.searchScope != SearchScope.CURRENT_FOLDER && state.categoryFilter != FileCategory.ALL)

            // Phase 1: Parallel ultra-fast metadata load (~3-8ms) so transition starts immediately
            val (currentNode, breadcrumbs, siblings, rawNodes, needsEnrichment) = coroutineScope {
                val nodeDeferred = async { repository.getNodeById(targetFolderId, mounted, includeSummary = false) }
                val crumbsDeferred = async { repository.getBreadcrumbs(targetFolderId, mounted) }
                val siblingsDeferred = async { repository.listSiblingFolders(targetFolderId, mounted) }
                val listDeferred = async {
                    if (isScopedSearchOrFilter) {
                        repository.searchNodes(
                            query = state.searchQuery,
                            scope = state.searchScope,
                            currentFolderId = targetFolderId,
                            categoryFilter = FileCategory.ALL,
                            mountedFolders = mounted
                        ) to false
                    } else {
                        repository.listChildrenFast(targetFolderId, mounted, showHidden = showHidden)
                    }
                }
                val (nodes, enrich) = listDeferred.await()
                FiveTuple(
                    nodeDeferred.await(),
                    crumbsDeferred.await(),
                    siblingsDeferred.await(),
                    nodes,
                    enrich
                )
            }

            if (_uiState.value.currentFolderId != targetFolderId) return@launch
            val latestState = _uiState.value
            val (sortedFolders, sortedFiles, countsByCategory) = partitionAndSort(
                rawNodes,
                latestState.categoryFilter,
                latestState.quickFilter,
                latestState.colorTagFilter,
                latestState.nodeColorTags,
                latestState.sortOption
            )

            _uiState.update {
                it.copy(
                    isLoading = false,
                    currentFolderNode = currentNode,
                    breadcrumbs = breadcrumbs,
                    expandedTreeIds = it.expandedTreeIds + breadcrumbs.map { b -> b.id } + targetFolderId,
                    siblingFolders = siblings,
                    subfolders = sortedFolders,
                    files = sortedFiles,
                    allCurrentFilesCountByCategory = countsByCategory
                )
            }

            // Keep directory tree synced when user is in Directory view OR Wide-screen Dual-Pane split!
            if (_uiState.value.dockViewMode == DockViewMode.DIRECTORY || dualPaneActive) {
                refreshDirectoryTreeOnly(locateOnComplete = true)
            }

            // Phase 2: Non-blocking background enrichment for frosted folder peeks & text excerpts
            if (needsEnrichment && !isScopedSearchOrFilter) {
                enrichJob = viewModelScope.launch {
                    val enriched = repository.enrichChildren(targetFolderId, rawNodes, mounted, showHidden = showHidden)
                    val cur = _uiState.value
                    if (cur.currentFolderId != targetFolderId) return@launch
                    val (enrFolders, enrFiles, enrCounts) = partitionAndSort(
                        enriched,
                        cur.categoryFilter,
                        cur.quickFilter,
                        cur.colorTagFilter,
                        cur.nodeColorTags,
                        cur.sortOption
                    )
                    _uiState.update {
                        it.copy(
                            subfolders = enrFolders,
                            files = enrFiles,
                            allCurrentFilesCountByCategory = enrCounts
                        )
                    }
                }
            }
        }
    }

    private fun partitionAndSort(
        rawNodes: List<FileNode>,
        categoryFilter: FileCategory,
        quickFilter: QuickFilter,
        colorTagFilter: FolioColorTag?,
        nodeColorTags: Map<String, FolioColorTag>,
        sortOption: SortOption
    ): Triple<List<FileNode>, List<FileNode>, Map<FileCategory, Int>> {
        val allFilesUnfiltered = ArrayList<FileNode>(rawNodes.size)
        val rawFolders = ArrayList<FileNode>()
        var imgCount = 0
        var pdfCount = 0
        var officeCount = 0
        var webCount = 0
        var ebookCount = 0
        var txtCount = 0
        var tblCount = 0
        var cadCount = 0
        var mediaCount = 0
        var archiveCount = 0

        for (node in rawNodes) {
            if (node.isDirectory) {
                val colorOk = colorTagFilter == null || nodeColorTags[node.id] == colorTagFilter
                if (categoryFilter == FileCategory.ALL && quickFilter == QuickFilter.NONE && colorOk) {
                    rawFolders.add(node)
                }
            } else {
                allFilesUnfiltered.add(node)
                when (node.category) {
                    FileCategory.IMAGE -> imgCount++
                    FileCategory.PDF -> pdfCount++
                    FileCategory.OFFICE -> officeCount++
                    FileCategory.WEB -> webCount++
                    FileCategory.EBOOK -> ebookCount++
                    FileCategory.TEXT -> txtCount++
                    FileCategory.TABLE -> tblCount++
                    FileCategory.CAD -> cadCount++
                    FileCategory.MEDIA -> mediaCount++
                    FileCategory.ARCHIVE -> archiveCount++
                    else -> {}
                }
            }
        }

        val countsByCategory = mapOf(
            FileCategory.ALL to allFilesUnfiltered.size,
            FileCategory.IMAGE to imgCount,
            FileCategory.PDF to pdfCount,
            FileCategory.OFFICE to officeCount,
            FileCategory.WEB to webCount,
            FileCategory.EBOOK to ebookCount,
            FileCategory.TEXT to txtCount,
            FileCategory.TABLE to tblCount,
            FileCategory.CAD to cadCount,
            FileCategory.MEDIA to mediaCount,
            FileCategory.ARCHIVE to archiveCount
        )

        val nowMs = System.currentTimeMillis()
        val sevenDaysAgoMs = nowMs - 7L * 24L * 60L * 60L * 1000L
        val tenMbBytes = 10L * 1024L * 1024L

        val filteredFiles = allFilesUnfiltered.filter { file ->
            val catOk = categoryFilter == FileCategory.ALL || file.category == categoryFilter
            val quickOk = when (quickFilter) {
                QuickFilter.NONE -> true
                QuickFilter.RECENT_7D -> file.lastModified >= sevenDaysAgoMs
                QuickFilter.LARGE_10MB -> file.sizeBytes >= tenMbBytes
            }
            val colorOk = colorTagFilter == null || nodeColorTags[file.id] == colorTagFilter
            catOk && quickOk && colorOk
        }

        return Triple(
            sortNodes(rawFolders, sortOption),
            sortNodes(filteredFiles, sortOption),
            countsByCategory
        )
    }

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private data class FiveTuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private fun sortNodes(nodes: List<FileNode>, option: SortOption): List<FileNode> {
        return when (option) {
            SortOption.NEWEST -> nodes.sortedByDescending { it.lastModified }
            SortOption.OLDEST -> nodes.sortedBy { it.lastModified }
            SortOption.NAME_ASC -> nodes.sortedBy { it.name.lowercase(Locale.ROOT) }
            SortOption.NAME_DESC -> nodes.sortedByDescending { it.name.lowercase(Locale.ROOT) }
            SortOption.SIZE_DESC -> nodes.sortedByDescending { it.sizeBytes }
        }
    }
}
