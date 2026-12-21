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
import com.example.model.FileCategory
import com.example.model.FileDetailsMeta
import com.example.model.FileNode
import com.example.model.LayoutMode
import com.example.model.MountedFolder
import com.example.model.NavDirection
import com.example.model.PickerConfig
import com.example.model.QuickFilter
import com.example.model.SearchScope
import com.example.model.SortOption
import com.example.model.StorageShortcut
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
    val showHiddenFiles: Boolean = false,
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val searchScope: SearchScope = SearchScope.CURRENT_PROJECT,
    val foldersSectionExpanded: Boolean = true,
    val selectedNodeIds: Set<String> = emptySet(),
    val previewFileIndex: Int? = null,
    val detailsTargetNode: FileNode? = null,
    val detailsMeta: FileDetailsMeta? = null,
    val renameTargetNode: FileNode? = null,
    val deleteTargetNodes: List<FileNode> = emptyList(),
    val transferTargetNodes: List<FileNode> = emptyList(),
    val transferIsMove: Boolean = true,
    val destinationFolders: List<Pair<FileNode, Int>> = emptyList(),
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
                    expandedTreeIds = initialExpanded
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
            if (_uiState.value.dockViewMode == DockViewMode.DIRECTORY) {
                refreshDirectoryTreeOnly()
            }
        }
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

    suspend fun listSubfoldersForBreadcrumb(folderId: String): List<FileNode> {
        return repository.listSubfoldersOf(folderId, _uiState.value.mountedFolders, _uiState.value.showHiddenFiles)
    }

    fun extractZipArchive(node: FileNode) {
        viewModelScope.launch {
            val res = repository.extractZipArchive(node)
            if (res.isSuccess) {
                val dir = res.getOrNull()
                showMessage("已解压到「${dir?.name ?: "目标目录"}」")
                refreshCurrentLocation()
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "解压失败")
            }
        }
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

    fun openDeleteConfirmation(nodes: List<FileNode>) {
        if (nodes.isEmpty()) return
        _uiState.update { it.copy(deleteTargetNodes = nodes) }
    }

    fun closeDeleteConfirmation() {
        _uiState.update { it.copy(deleteTargetNodes = emptyList()) }
    }

    fun confirmDelete() {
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
            showMessage("已删除 $successCount 项")
            refreshCurrentLocation()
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
                    selectedNodeIds = emptySet(),
                    previewFileIndex = if (isMove) null else it.previewFileIndex
                )
            }
            if (ok > 0) {
                showMessage(if (isMove) "已移动 $ok 项" else "已复制 $ok 项")
                refreshCurrentLocation()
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

            // Build directory tree ONLY when user is in Directory view!
            if (_uiState.value.dockViewMode == DockViewMode.DIRECTORY) {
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
        sortOption: SortOption
    ): Triple<List<FileNode>, List<FileNode>, Map<FileCategory, Int>> {
        val allFilesUnfiltered = ArrayList<FileNode>(rawNodes.size)
        val rawFolders = ArrayList<FileNode>()
        var imgCount = 0
        var pdfCount = 0
        var officeCount = 0
        var txtCount = 0
        var tblCount = 0
        var cadCount = 0
        var mediaCount = 0
        var archiveCount = 0

        for (node in rawNodes) {
            if (node.isDirectory) {
                if (categoryFilter == FileCategory.ALL && quickFilter == QuickFilter.NONE) rawFolders.add(node)
            } else {
                allFilesUnfiltered.add(node)
                when (node.category) {
                    FileCategory.IMAGE -> imgCount++
                    FileCategory.PDF -> pdfCount++
                    FileCategory.OFFICE -> officeCount++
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
            catOk && quickOk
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
