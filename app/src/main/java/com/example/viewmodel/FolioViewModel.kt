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
import com.example.model.PickerConfig
import com.example.model.SearchScope
import com.example.model.SortOption
import com.example.model.StorageShortcut
import kotlinx.coroutines.Job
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
    val layoutMode: LayoutMode = LayoutMode.GRID,
    val sortOption: SortOption = SortOption.NEWEST,
    val categoryFilter: FileCategory = FileCategory.ALL,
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
            val initialPins = prefs.pinnedFolderIds.first()
            val initialRecents = prefs.recentFolderIds.first()
            val savedLocation = prefs.lastLocationId.first()

            val featuredProject = File(repository.workspaceRootFile, "01_静安艺术馆")
            val defaultStartId = if (featuredProject.exists()) {
                FileRepository.localId(featuredProject)
            } else {
                repository.workspaceRootId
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
                    expandedTreeIds = initialExpanded
                )
            }
            refreshPinnedAndRecent(initialPins, initialRecents, initialMounted)
            refreshCurrentLocation()

            // Observe ONLY preferences that actually change sort/layout/mounts/pins (never trigger full reload on recentIds!)
            launch {
                combine(
                    prefs.mountedFolders,
                    prefs.sortOption,
                    prefs.layoutMode
                ) { mounted, sort, layout -> Triple(mounted, sort, layout) }
                    .distinctUntilChanged()
                    .collect { (mounted, sort, layout) ->
                        val prev = _uiState.value
                        val changed = prev.mountedFolders != mounted || prev.sortOption != sort || prev.layoutMode != layout
                        if (changed) {
                            _uiState.update {
                                it.copy(mountedFolders = mounted, sortOption = sort, layoutMode = layout)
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
                showMessage("已开启本机全盘访问，可直接浏览手机所有文件夹")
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
        _uiState.update { it.copy(dockViewMode = mode) }
        if (mode == DockViewMode.DIRECTORY) {
            refreshDirectoryTreeOnly()
        }
    }

    fun navigateToFolder(folderId: String, switchToContent: Boolean = false) {
        val state = _uiState.value
        val nextMode = if (switchToContent) DockViewMode.CONTENT else state.dockViewMode
        _uiState.update {
            it.copy(
                currentFolderId = folderId,
                selectedNodeIds = emptySet(),
                previewFileIndex = null,
                dockViewMode = nextMode
            )
        }
        viewModelScope.launch {
            val breadcrumbs = repository.getBreadcrumbs(folderId, _uiState.value.mountedFolders)
            _uiState.update {
                it.copy(
                    breadcrumbs = breadcrumbs,
                    expandedTreeIds = it.expandedTreeIds + breadcrumbs.map { b -> b.id } + folderId
                )
            }
            prefs.recordRecentFolder(folderId)
            refreshCurrentLocation()
        }
    }

    fun navigateUp(): Boolean {
        val crumbs = _uiState.value.breadcrumbs
        if (crumbs.size <= 1) return false
        val parent = crumbs[crumbs.size - 2]
        navigateToFolder(parent.id)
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

    fun clearSelection() {
        _uiState.update { it.copy(selectedNodeIds = emptySet()) }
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

    private fun refreshDirectoryTreeOnly() {
        treeJob?.cancel()
        treeJob = viewModelScope.launch {
            val state = _uiState.value
            val tree = repository.buildDirectoryTree(
                expandedIds = state.expandedTreeIds,
                currentFolderId = state.currentFolderId,
                pinnedIds = state.pinnedFolderIds,
                mountedFolders = state.mountedFolders
            )
            _uiState.update { it.copy(directoryTree = tree) }
        }
    }

    fun refreshCurrentLocation() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.currentFolderId.isBlank()) return@launch

            val currentNode = repository.getNodeById(state.currentFolderId, state.mountedFolders, includeSummary = false)
            val breadcrumbs = repository.getBreadcrumbs(state.currentFolderId, state.mountedFolders)
            val siblings = repository.listSiblingFolders(state.currentFolderId, state.mountedFolders)

            val isScopedSearchOrFilter = (state.searchActive && state.searchQuery.isNotBlank()) ||
                (state.searchScope != SearchScope.CURRENT_FOLDER && state.categoryFilter != FileCategory.ALL)

            val rawNodes = if (isScopedSearchOrFilter) {
                repository.searchNodes(
                    query = state.searchQuery,
                    scope = state.searchScope,
                    currentFolderId = state.currentFolderId,
                    categoryFilter = FileCategory.ALL,
                    mountedFolders = state.mountedFolders
                )
            } else {
                repository.listChildren(state.currentFolderId, state.mountedFolders, includeSubfolderSummary = true)
            }

            val allFilesUnfiltered = rawNodes.filter { !it.isDirectory }
            val countsByCategory = buildMap {
                put(FileCategory.ALL, allFilesUnfiltered.size)
                put(FileCategory.IMAGE, allFilesUnfiltered.count { it.category == FileCategory.IMAGE })
                put(FileCategory.PDF, allFilesUnfiltered.count { it.category == FileCategory.PDF })
                put(FileCategory.TEXT, allFilesUnfiltered.count { it.category == FileCategory.TEXT })
                put(FileCategory.TABLE, allFilesUnfiltered.count { it.category == FileCategory.TABLE })
            }

            val rawFolders = if (state.categoryFilter == FileCategory.ALL) {
                rawNodes.filter { it.isDirectory }
            } else {
                emptyList()
            }

            val filteredFiles = if (state.categoryFilter == FileCategory.ALL) {
                allFilesUnfiltered
            } else {
                allFilesUnfiltered.filter { it.category == state.categoryFilter }
            }

            val sortedFolders = sortNodes(rawFolders, state.sortOption)
            val sortedFiles = sortNodes(filteredFiles, state.sortOption)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    currentFolderNode = currentNode,
                    breadcrumbs = breadcrumbs,
                    siblingFolders = siblings,
                    subfolders = sortedFolders,
                    files = sortedFiles,
                    allCurrentFilesCountByCategory = countsByCategory
                )
            }

            // Build directory tree ONLY when user is in Directory view!
            if (_uiState.value.dockViewMode == DockViewMode.DIRECTORY) {
                refreshDirectoryTreeOnly()
            }
        }
    }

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
