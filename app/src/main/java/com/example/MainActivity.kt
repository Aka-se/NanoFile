package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DockViewMode
import com.example.model.FileNode
import com.example.model.PickerConfig
import com.example.ui.components.BatchRenameDialog
import com.example.ui.components.CompressArchiveDialog
import com.example.ui.components.CreateAndImportSheet
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.CreateNoteDialog
import com.example.ui.components.DeleteConfirmationDialog
import com.example.ui.components.DestinationFolderPickerSheet
import com.example.ui.components.FileDetailsSheet
import com.example.ui.components.FloatingBottomDock
import com.example.ui.components.FloatingClipboardTray
import com.example.ui.components.FolioTopHeader
import com.example.ui.components.NodeActionBottomSheet
import com.example.ui.components.RecentFilesSheet
import com.example.ui.components.RenameNodeDialog
import com.example.ui.components.StorageAnalyzerSheet
import com.example.ui.components.TrashBottomSheet
import com.example.ui.screens.ContentView
import com.example.ui.screens.DirectoryView
import com.example.ui.screens.FilePreviewOverlay
import com.example.ui.theme.FolioTheme
import com.example.ui.theme.LocalFolioColors
import com.example.viewmodel.FolioViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FolioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        handleIncomingIntent(intent)

        setContent {
            FolioTheme {
                FolioApp(
                    viewModel = viewModel,
                    onRequestAllFilesAccess = ::requestAllFilesAccessPermission,
                    onOpenExternal = ::openFileWithExternalApp,
                    onShareNodes = ::shareNodesWithExternalApp,
                    onReturnPickedFiles = ::returnPickedAttachments,
                    onCancelPicker = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshStoragePermissionState()
    }

    private fun requestAllFilesAccessPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                }
            }
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                1001
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        val pickerConfig = parsePickerIntent(intent)
        viewModel.configurePickerMode(pickerConfig)
        if (intent == null) return

        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                viewModel.handleIncomingViewUri(uri, intent.type)
            }
            Intent.ACTION_SEND -> {
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) {
                    viewModel.handleIncomingShareUris(listOf(streamUri))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
                if (streamUris.isNotEmpty()) {
                    viewModel.handleIncomingShareUris(streamUris)
                }
            }
        }
    }

    private fun parsePickerIntent(intent: Intent?): PickerConfig {
        val action = intent?.action
        val isPicker = action == Intent.ACTION_GET_CONTENT || action == Intent.ACTION_PICK
        val allowMultiple = intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true
        val mime = intent?.type ?: "*/*"
        return PickerConfig(
            isPickerMode = isPicker,
            allowMultiple = allowMultiple,
            mimeTypeFilter = mime
        )
    }

    private fun openFileWithExternalApp(node: FileNode): Boolean {
        val uri = viewModel.repository.getShareableUri(node) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, node.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            startActivity(Intent.createChooser(intent, "选择打开方式"))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun shareNodesWithExternalApp(nodes: List<FileNode>): Boolean {
        val uris = ArrayList<Uri>()
        nodes.filter { !it.isDirectory }.forEach { node ->
            viewModel.repository.getShareableUri(node)?.let { uris.add(it) }
        }
        if (uris.isEmpty()) return false

        val intent = if (uris.size == 1) {
            val singleNode = nodes.first { !it.isDirectory }
            Intent(Intent.ACTION_SEND).apply {
                type = singleNode.mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return try {
            startActivity(Intent.createChooser(intent, "分享文件"))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun returnPickedAttachments(nodes: List<FileNode>) {
        val fileNodes = nodes.filter { !it.isDirectory }
        val uris = fileNodes.mapNotNull { viewModel.repository.getShareableUri(it) }
        if (uris.isEmpty()) return

        val resultIntent = Intent().apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.size == 1) {
                setDataAndType(uris.first(), fileNodes.first().mimeType)
            } else {
                val clip = ClipData.newRawUri("attachments", uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
            }
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }
}

@Composable
fun FolioApp(
    viewModel: FolioViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onOpenExternal: (FileNode) -> Boolean,
    onShareNodes: (List<FileNode>) -> Boolean,
    onReturnPickedFiles: (List<FileNode>) -> Unit,
    onCancelPicker: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var contextMenuNode by remember { mutableStateOf<FileNode?>(null) }
    var isHeaderScrolled by remember { mutableStateOf(false) }

    LaunchedEffect(state.dockViewMode, state.currentFolderId) {
        isHeaderScrolled = false
    }

    // Zero-permission SAF folder mount launcher (Samsung internal/SD folders)
    val mountTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: SecurityException) {
            }
            viewModel.registerMountedFolder(treeUri)
        }
    }

    // Zero-permission Android Photo Picker launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importExternalUris(uris)
        }
    }

    // Zero-permission SAF multi-file import launcher
    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importExternalUris(uris)
        }
    }

    // Show feedback snackbars
    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    // System back button hierarchy: External Preview -> Multi-select -> Search -> Navigate Up
    BackHandler(
        enabled = state.previewFileIndex == null &&
            state.externalPreviewNode == null &&
            (state.isMultiSelecting || state.searchActive || state.canNavigateUp)
    ) {
        when {
            state.isMultiSelecting -> viewModel.clearSelection()
            state.searchActive -> viewModel.toggleSearchActive(false)
            state.canNavigateUp -> viewModel.navigateUp()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isDualPane = maxWidth >= 680.dp
        val folioColors = LocalFolioColors.current

        LaunchedEffect(isDualPane) {
            viewModel.setDualPaneActive(isDualPane)
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(
                        bottom = if (state.clipboardNodes.isNotEmpty() && !state.isMultiSelecting) 144.dp else 86.dp
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = if (isDualPane) 1280.dp else 920.dp)
                ) {
                    // Shared spatial header synchronized across both Directory & Content views
                    FolioTopHeader(
                        breadcrumbs = state.breadcrumbs,
                        currentFolderNode = state.currentFolderNode,
                        siblingFolders = state.siblingFolders,
                        currentFolderId = state.currentFolderId,
                        isCurrentPinned = state.isCurrentPinned,
                        canNavigateUp = state.canNavigateUp,
                        dockViewMode = if (isDualPane) DockViewMode.CONTENT else state.dockViewMode,
                        navDirection = state.navDirection,
                        pickerConfig = state.pickerConfig,
                        isScrolled = isHeaderScrolled,
                        onNavigateUp = { viewModel.navigateUp() },
                        onBreadcrumbClick = { viewModel.navigateToFolder(it) },
                        onLoadSegmentSubfolders = { segId -> viewModel.listSubfoldersForBreadcrumb(segId) },
                        onSiblingClick = { viewModel.navigateToFolder(it) },
                        onTogglePinCurrent = { viewModel.togglePinFolder(state.currentFolderId) },
                        onCancelPicker = onCancelPicker
                    )

                    if (isDualPane) {
                        // Adaptive Wide-Screen / Landscape Finder Split-View: Directory Tree left + Content right
                        Row(modifier = Modifier.weight(1f)) {
                            DirectoryView(
                                hasAllFilesAccess = state.hasAllFilesAccess,
                                deviceShortcuts = state.deviceShortcuts,
                                treeEntries = state.directoryTree,
                                pinnedNodes = state.pinnedNodes,
                                recentNodes = state.recentNodes,
                                mountedFolders = state.mountedFolders,
                                nodeColorTags = state.nodeColorTags,
                                storageUsage = state.storageUsage,
                                trashCount = state.trashItems.size,
                                isDualPane = true,
                                currentFolderId = state.currentFolderId,
                                showHiddenFiles = state.showHiddenFiles,
                                locateCurrentSignal = state.directoryLocateSignal,
                                scrollToTopSignal = state.directoryScrollTopSignal,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onSelectFolder = { id, _ ->
                                    viewModel.navigateToFolder(id, switchToContent = false)
                                },
                                onToggleExpand = { viewModel.toggleTreeNodeExpand(it) },
                                onToggleShowHidden = { viewModel.toggleShowHiddenFiles() },
                                onOpenStorageAnalyzer = { viewModel.openStorageAnalyzer() },
                                onOpenRecentFiles = { viewModel.openRecentFilesSheet() },
                                onOpenTrash = { viewModel.openTrashSheet() },
                                onMountDeviceFolder = { mountTreeLauncher.launch(null) },
                                onUnmountFolder = { viewModel.unmountFolder(it) },
                                onFolderLongClick = { contextMenuNode = it },
                                modifier = Modifier
                                    .width(296.dp)
                                    .fillMaxHeight()
                            )
                            VerticalDivider(
                                thickness = 0.8.dp,
                                color = folioColors.hairline
                            )
                            ContentView(
                                currentFolderId = state.currentFolderId,
                                navDirection = state.navDirection,
                                scrollToTopSignal = state.contentScrollTopSignal,
                                hasAllFilesAccess = state.hasAllFilesAccess,
                                subfolders = state.subfolders,
                                files = state.files,
                                countsByCategory = state.allCurrentFilesCountByCategory,
                                pinnedIds = state.pinnedFolderIds,
                                selectedNodeIds = state.selectedNodeIds,
                                layoutMode = state.layoutMode,
                                sortOption = state.sortOption,
                                categoryFilter = state.categoryFilter,
                                quickFilter = state.quickFilter,
                                colorTagFilter = state.colorTagFilter,
                                nodeColorTags = state.nodeColorTags,
                                showHiddenFiles = state.showHiddenFiles,
                                searchActive = state.searchActive,
                                searchQuery = state.searchQuery,
                                searchScope = state.searchScope,
                                foldersSectionExpanded = state.foldersSectionExpanded,
                                isSearchingOrCrossFolder = state.isSearchingOrCrossFolder,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                onToggleSearch = { viewModel.toggleSearchActive(it) },
                                onScopeChange = { viewModel.setSearchScope(it) },
                                onCategoryChange = { viewModel.setCategoryFilter(it) },
                                onQuickFilterChange = { viewModel.setQuickFilter(it) },
                                onColorTagFilterChange = { viewModel.setColorTagFilter(it) },
                                onToggleShowHidden = { viewModel.toggleShowHiddenFiles() },
                                onSortChange = { viewModel.setSortOption(it) },
                                onToggleLayout = { viewModel.toggleLayoutMode() },
                                onToggleFoldersExpanded = { viewModel.toggleFoldersSectionExpanded() },
                                onFolderClick = { folder ->
                                    viewModel.navigateToFolder(folder.id, switchToContent = false)
                                },
                                onFolderLongClick = { folder -> contextMenuNode = folder },
                                onFileClick = { file ->
                                    if (state.isMultiSelecting) {
                                        viewModel.toggleSelection(file.id)
                                    } else {
                                        viewModel.openFilePreview(file)
                                    }
                                },
                                onFileLongClick = { file ->
                                    viewModel.toggleSelection(file.id)
                                },
                                onDragSelectFile = { nodeId -> viewModel.addSelection(nodeId) },
                                onFileMoreClick = { file -> contextMenuNode = file },
                                onOpenCreateSheet = { viewModel.setShowCreateSheet(true) },
                                onOpenRecentFiles = { viewModel.openRecentFilesSheet() },
                                onScrolledChanged = { isHeaderScrolled = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    } else {
                        // Synchronized dual-view content area (NO horizontal swipe here — reserved for file preview!)
                        Crossfade(
                            targetState = state.dockViewMode,
                            animationSpec = tween(durationMillis = 130),
                            label = "dock_view_crossfade",
                            modifier = Modifier.weight(1f)
                        ) { mode ->
                            when (mode) {
                                DockViewMode.DIRECTORY -> {
                                    DirectoryView(
                                        hasAllFilesAccess = state.hasAllFilesAccess,
                                        deviceShortcuts = state.deviceShortcuts,
                                        treeEntries = state.directoryTree,
                                        pinnedNodes = state.pinnedNodes,
                                        recentNodes = state.recentNodes,
                                        mountedFolders = state.mountedFolders,
                                        nodeColorTags = state.nodeColorTags,
                                        storageUsage = state.storageUsage,
                                        trashCount = state.trashItems.size,
                                        isDualPane = false,
                                        currentFolderId = state.currentFolderId,
                                        showHiddenFiles = state.showHiddenFiles,
                                        locateCurrentSignal = state.directoryLocateSignal,
                                        scrollToTopSignal = state.directoryScrollTopSignal,
                                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                                        onSelectFolder = { id, switchToContent ->
                                            viewModel.navigateToFolder(id, switchToContent)
                                        },
                                        onToggleExpand = { viewModel.toggleTreeNodeExpand(it) },
                                        onToggleShowHidden = { viewModel.toggleShowHiddenFiles() },
                                        onOpenStorageAnalyzer = { viewModel.openStorageAnalyzer() },
                                        onOpenRecentFiles = { viewModel.openRecentFilesSheet() },
                                        onOpenTrash = { viewModel.openTrashSheet() },
                                        onMountDeviceFolder = { mountTreeLauncher.launch(null) },
                                        onUnmountFolder = { viewModel.unmountFolder(it) },
                                        onFolderLongClick = { contextMenuNode = it },
                                        onScrolledChanged = { isHeaderScrolled = it }
                                    )
                                }
                                DockViewMode.CONTENT -> {
                                    ContentView(
                                        currentFolderId = state.currentFolderId,
                                        navDirection = state.navDirection,
                                        scrollToTopSignal = state.contentScrollTopSignal,
                                        hasAllFilesAccess = state.hasAllFilesAccess,
                                        subfolders = state.subfolders,
                                        files = state.files,
                                        countsByCategory = state.allCurrentFilesCountByCategory,
                                        pinnedIds = state.pinnedFolderIds,
                                        selectedNodeIds = state.selectedNodeIds,
                                        layoutMode = state.layoutMode,
                                        sortOption = state.sortOption,
                                        categoryFilter = state.categoryFilter,
                                        quickFilter = state.quickFilter,
                                        colorTagFilter = state.colorTagFilter,
                                        nodeColorTags = state.nodeColorTags,
                                        showHiddenFiles = state.showHiddenFiles,
                                        searchActive = state.searchActive,
                                        searchQuery = state.searchQuery,
                                        searchScope = state.searchScope,
                                        foldersSectionExpanded = state.foldersSectionExpanded,
                                        isSearchingOrCrossFolder = state.isSearchingOrCrossFolder,
                                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                                        onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                        onToggleSearch = { viewModel.toggleSearchActive(it) },
                                        onScopeChange = { viewModel.setSearchScope(it) },
                                        onCategoryChange = { viewModel.setCategoryFilter(it) },
                                        onQuickFilterChange = { viewModel.setQuickFilter(it) },
                                        onColorTagFilterChange = { viewModel.setColorTagFilter(it) },
                                        onToggleShowHidden = { viewModel.toggleShowHiddenFiles() },
                                        onSortChange = { viewModel.setSortOption(it) },
                                        onToggleLayout = { viewModel.toggleLayoutMode() },
                                        onToggleFoldersExpanded = { viewModel.toggleFoldersSectionExpanded() },
                                        onFolderClick = { folder ->
                                            viewModel.navigateToFolder(folder.id, switchToContent = true)
                                        },
                                        onFolderLongClick = { folder -> contextMenuNode = folder },
                                        onFileClick = { file ->
                                            if (state.isMultiSelecting) {
                                                viewModel.toggleSelection(file.id)
                                            } else {
                                                viewModel.openFilePreview(file)
                                            }
                                        },
                                        onFileLongClick = { file ->
                                            viewModel.toggleSelection(file.id)
                                        },
                                        onDragSelectFile = { nodeId -> viewModel.addSelection(nodeId) },
                                        onFileMoreClick = { file -> contextMenuNode = file },
                                        onOpenCreateSheet = { viewModel.setShowCreateSheet(true) },
                                        onOpenRecentFiles = { viewModel.openRecentFilesSheet() },
                                        onScrolledChanged = { isHeaderScrolled = it }
                                    )
                                }
                            }
                        }
                    }
                }

                // macOS-Style Floating Clipboard Tray (Cut / Copy across folders)
                if (state.clipboardNodes.isNotEmpty() && !state.isMultiSelecting) {
                    FloatingClipboardTray(
                        itemCount = state.clipboardNodes.size,
                        isCut = state.clipboardIsCut,
                        currentFolderName = state.currentFolderNode?.name ?: "当前目录",
                        onPasteHere = { viewModel.pasteClipboardToCurrentFolder() },
                        onPickDestination = { viewModel.openTransferPickerFromClipboard() },
                        onClear = { viewModel.clearClipboard() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                // Floating Translucent Capsule Bottom Dock (Samsung one-handed reach)
                FloatingBottomDock(
                    activeMode = state.dockViewMode,
                    searchActive = state.searchActive,
                    selectedCount = state.selectedNodeIds.size,
                    totalSelectableCount = if (state.files.isNotEmpty()) state.files.size else state.subfolders.size,
                    isPickerMode = state.pickerConfig.isPickerMode,
                    isDualPane = isDualPane,
                    onSelectMode = { viewModel.setDockViewMode(it) },
                    onReselectMode = { viewModel.requestScrollToTop(it) },
                    onToggleSearch = { viewModel.toggleSearchActive() },
                    onOpenCreate = { viewModel.setShowCreateSheet(true) },
                    onClearSelection = { viewModel.clearSelection() },
                    onSelectAll = { viewModel.selectAllVisible() },
                    onInvertSelection = { viewModel.invertSelection() },
                    onBatchRenameSelected = {
                        viewModel.openBatchRenameDialog(viewModel.getSelectedNodes())
                    },
                    onShareSelected = {
                        val selected = viewModel.getSelectedNodes()
                        onShareNodes(selected)
                        viewModel.clearSelection()
                    },
                    onCompressSelected = {
                        viewModel.openCompressDialog(viewModel.getSelectedNodes())
                    },
                    onMoveSelected = {
                        viewModel.stageToClipboard(viewModel.getSelectedNodes(), isCut = true)
                    },
                    onCopySelected = {
                        viewModel.stageToClipboard(viewModel.getSelectedNodes(), isCut = false)
                    },
                    onDeleteSelected = {
                        viewModel.openDeleteConfirmation(viewModel.getSelectedNodes())
                    },
                    onConfirmPickerSelection = {
                        onReturnPickedFiles(viewModel.getSelectedNodes())
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        // Full-Screen Swipeable Adjacent File Preview Overlay
        val previewIdx = state.previewFileIndex
        if (previewIdx != null && state.files.isNotEmpty()) {
            FilePreviewOverlay(
                files = state.files,
                initialIndex = previewIdx,
                repository = viewModel.repository,
                pickerConfig = state.pickerConfig,
                onPageChanged = { viewModel.updatePreviewIndex(it) },
                onClose = { viewModel.closeFilePreview() },
                onOpenWithExternal = { file -> onOpenExternal(file) },
                onShare = { file -> onShareNodes(listOf(file)) },
                onDetails = { file -> viewModel.openDetails(file) },
                onRename = { file -> viewModel.openRenameDialog(file) },
                onCompress = { file -> viewModel.openCompressDialog(listOf(file)) },
                onMove = { file -> viewModel.stageToClipboard(listOf(file), isCut = true) },
                onCopy = { file -> viewModel.stageToClipboard(listOf(file), isCut = false) },
                onDelete = { file -> viewModel.openDeleteConfirmation(listOf(file)) },
                onSaveText = { file, text -> viewModel.saveEditedText(file, text) },
                onExtractArchive = { file, mode, password ->
                    viewModel.extractArchive(file, mode, password)
                },
                onPickAttachment = { file -> onReturnPickedFiles(listOf(file)) }
            )
        }

        // External ACTION_VIEW / Storage Analyzer Single-File Preview Overlay
        state.externalPreviewNode?.let { externalNode ->
            FilePreviewOverlay(
                files = listOf(externalNode),
                initialIndex = 0,
                repository = viewModel.repository,
                pickerConfig = PickerConfig(),
                onPageChanged = {},
                onClose = { viewModel.closeExternalPreview() },
                onOpenWithExternal = { file -> onOpenExternal(file) },
                onShare = { file -> onShareNodes(listOf(file)) },
                onDetails = { file -> viewModel.openDetails(file) },
                onRename = { file -> viewModel.openRenameDialog(file) },
                onCompress = { file -> viewModel.openCompressDialog(listOf(file)) },
                onMove = { file -> viewModel.stageToClipboard(listOf(file), isCut = true) },
                onCopy = { file -> viewModel.stageToClipboard(listOf(file), isCut = false) },
                onDelete = { file ->
                    viewModel.closeExternalPreview()
                    viewModel.openDeleteConfirmation(listOf(file))
                },
                onSaveText = { file, text -> viewModel.saveEditedText(file, text) },
                onExtractArchive = { file, mode, password ->
                    viewModel.extractArchive(file, mode, password)
                },
                onPickAttachment = {}
            )
        }

        // Context Menu Bottom Sheet
        contextMenuNode?.let { node ->
            NodeActionBottomSheet(
                node = node,
                isPinned = node.id in state.pinnedFolderIds,
                currentColorTag = state.nodeColorTags[node.id],
                isPickerMode = state.pickerConfig.isPickerMode,
                onDismiss = { contextMenuNode = null },
                onPickAttachment = { onReturnPickedFiles(listOf(node)) },
                onOpenExternal = { onOpenExternal(node) },
                onShare = { onShareNodes(listOf(node)) },
                onTogglePin = { viewModel.togglePinFolder(node.id) },
                onSetColorTag = { tag -> viewModel.setNodeColorTag(node.id, tag) },
                onDetails = { viewModel.openDetails(node) },
                onRename = { viewModel.openRenameDialog(node) },
                onCompress = { viewModel.openCompressDialog(listOf(node)) },
                onExtract = { mode -> viewModel.extractArchive(node, mode) },
                onMove = { viewModel.stageToClipboard(listOf(node), isCut = true) },
                onCopy = { viewModel.stageToClipboard(listOf(node), isCut = false) },
                onDelete = { viewModel.openDeleteConfirmation(listOf(node)) }
            )
        }

        // Create / Import / Mount Bottom Sheet
        if (state.showCreateSheet) {
            CreateAndImportSheet(
                currentFolderName = state.currentFolderNode?.name ?: "项目工作区",
                hasAllFilesAccess = state.hasAllFilesAccess,
                onDismiss = { viewModel.setShowCreateSheet(false) },
                onCreateFolder = { viewModel.setShowCreateFolderDialog(true) },
                onCreateNote = { viewModel.setShowCreateNoteDialog(true) },
                onImportPhotos = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onImportFiles = {
                    importFilesLauncher.launch(arrayOf("*/*"))
                },
                onRequestAllFilesAccess = onRequestAllFilesAccess,
                onOpenDeviceStorage = {
                    viewModel.navigateToFolder(viewModel.repository.deviceStorageRootId, switchToContent = true)
                },
                onMountDeviceFolder = {
                    mountTreeLauncher.launch(null)
                }
            )
        }

        // 7-Day Recycle Bin Bottom Sheet
        if (state.showTrashSheet) {
            TrashBottomSheet(
                items = state.trashItems,
                onDismiss = { viewModel.closeTrashSheet() },
                onRestore = { viewModel.restoreTrashItem(it) },
                onDeletePermanently = { viewModel.deleteTrashItemPermanently(it) },
                onEmptyTrash = { viewModel.emptyTrash() }
            )
        }

        // Storage Space Analyzer Bottom Sheet
        if (state.showStorageAnalyzer) {
            StorageAnalyzerSheet(
                usage = state.storageUsage,
                analysis = state.storageAnalysis,
                isAnalyzing = state.isAnalyzingStorage,
                onDismiss = { viewModel.closeStorageAnalyzer() },
                onRefresh = { viewModel.runStorageAnalysis() },
                onPreviewNode = { node ->
                    viewModel.closeStorageAnalyzer()
                    viewModel.openExternalPreview(node)
                },
                onTrashNode = { node -> viewModel.trashNodeFromAnalyzer(node) },
                onOpenFolder = { folder -> viewModel.openFolderFromAnalyzer(folder) },
                onCleanEmptyFolders = { emptyList -> viewModel.cleanEmptyFoldersFromAnalyzer(emptyList) }
            )
        }

        // Global New / Recent Files Discovery Bottom Sheet
        if (state.showRecentFilesSheet) {
            RecentFilesSheet(
                files = state.recentDiscoveredFiles,
                selectedWindow = state.recentFilesWindow,
                isScanning = state.isScanningRecentFiles,
                onDismiss = { viewModel.closeRecentFilesSheet() },
                onSelectWindow = { window -> viewModel.setRecentFilesWindow(window) },
                onRefresh = { viewModel.scanRecentFiles() },
                onPreviewNode = { node ->
                    viewModel.closeRecentFilesSheet()
                    viewModel.openExternalPreview(node)
                },
                onLocateFolder = { node ->
                    viewModel.locateFileFolder(node)
                }
            )
        }

        // File Details Sheet
        state.detailsTargetNode?.let { detailNode ->
            FileDetailsSheet(
                node = detailNode,
                meta = state.detailsMeta,
                onDismiss = { viewModel.closeDetails() }
            )
        }

        // Move / Copy Destination Folder Picker Sheet
        if (state.transferTargetNodes.isNotEmpty()) {
            val actionWord = if (state.transferIsMove) "移动" else "复制"
            DestinationFolderPickerSheet(
                title = "选择要${actionWord}到的目标目录",
                destinations = state.destinationFolders,
                onDismiss = { viewModel.closeTransferPicker() },
                onSelectDestination = { destId -> viewModel.executeTransfer(destId) }
            )
        }

        // Extract-to-Destination Folder Picker Sheet
        if (state.pendingExtractArchive != null) {
            DestinationFolderPickerSheet(
                title = "选择解压目标目录",
                destinations = state.destinationFolders,
                onDismiss = { viewModel.closePendingExtractPicker() },
                onSelectDestination = { destId -> viewModel.executeExtractToDestination(destId) }
            )
        }

        // Incoming Share-to-简匣 Destination Folder Picker Sheet
        if (state.pendingIncomingSaveUris.isNotEmpty()) {
            DestinationFolderPickerSheet(
                title = "保存 ${state.pendingIncomingSaveUris.size} 个分享文件到…",
                destinations = state.destinationFolders,
                onDismiss = { viewModel.closeIncomingSharePicker() },
                onSelectDestination = { destId -> viewModel.confirmSaveIncomingShares(destId) }
            )
        }

        // Compress to ZIP Dialog (with optional password encryption)
        if (state.compressTargetNodes.isNotEmpty()) {
            CompressArchiveDialog(
                targets = state.compressTargetNodes,
                onDismiss = { viewModel.closeCompressDialog() },
                onConfirm = { name, pwd -> viewModel.confirmCompress(name, pwd) }
            )
        }

        // Rename Dialog
        state.renameTargetNode?.let { target ->
            RenameNodeDialog(
                node = target,
                onDismiss = { viewModel.closeRenameDialog() },
                onConfirm = { newName -> viewModel.confirmRename(newName) }
            )
        }

        // Batch Rename Dialog (Multi-Select)
        if (state.batchRenameTargets.isNotEmpty()) {
            BatchRenameDialog(
                targets = state.batchRenameTargets,
                onDismiss = { viewModel.closeBatchRenameDialog() },
                onConfirm = { pairs -> viewModel.confirmBatchRename(pairs) }
            )
        }

        // Create Folder Dialog
        if (state.showCreateFolderDialog) {
            CreateFolderDialog(
                onDismiss = { viewModel.setShowCreateFolderDialog(false) },
                onConfirm = { folderName -> viewModel.createNewFolder(folderName) }
            )
        }

        // Create Note Dialog
        if (state.showCreateNoteDialog) {
            CreateNoteDialog(
                onDismiss = { viewModel.setShowCreateNoteDialog(false) },
                onConfirm = { name, body -> viewModel.createNewNote(name, body) }
            )
        }

        // Delete / Move-to-Trash Confirmation Dialog
        if (state.deleteTargetNodes.isNotEmpty()) {
            DeleteConfirmationDialog(
                targets = state.deleteTargetNodes,
                onDismiss = { viewModel.closeDeleteConfirmation() },
                onConfirmMoveToTrash = { viewModel.confirmMoveToTrash() },
                onConfirmPermanentDelete = { viewModel.confirmPermanentDelete() }
            )
        }
    }
}
