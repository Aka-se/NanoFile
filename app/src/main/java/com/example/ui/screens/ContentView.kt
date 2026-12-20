package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileCategory
import com.example.model.FileNode
import com.example.model.LayoutMode
import com.example.model.NavDirection
import com.example.model.SearchScope
import com.example.model.SortOption
import com.example.ui.components.FileVisualGridCard
import com.example.ui.components.FileVisualListRow
import com.example.ui.components.FolioDropdownItem
import com.example.ui.components.FolioDropdownMenu
import com.example.ui.components.FrostedFolderCard
import com.example.ui.theme.LocalFolioColors

private val FolderGlideEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Visual Content View synchronized with the exact same currentFolderId as DirectoryView.
 * Clearly shows active scope, category filters, sort order, frosted-glass subfolders,
 * and visual-first real-content file previews (photos, rendered PDF pages, CSV grids, text docs).
 */
@Composable
fun ContentView(
    currentFolderId: String,
    navDirection: NavDirection,
    scrollToTopSignal: Int,
    hasAllFilesAccess: Boolean,
    subfolders: List<FileNode>,
    files: List<FileNode>,
    countsByCategory: Map<FileCategory, Int>,
    pinnedIds: Set<String>,
    selectedNodeIds: Set<String>,
    layoutMode: LayoutMode,
    sortOption: SortOption,
    categoryFilter: FileCategory,
    searchActive: Boolean,
    searchQuery: String,
    searchScope: SearchScope,
    foldersSectionExpanded: Boolean,
    isSearchingOrCrossFolder: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onScopeChange: (SearchScope) -> Unit,
    onCategoryChange: (FileCategory) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleLayout: () -> Unit,
    onToggleFoldersExpanded: () -> Unit,
    onFolderClick: (FileNode) -> Unit,
    onFolderLongClick: (FileNode) -> Unit,
    onFileClick: (FileNode) -> Unit,
    onFileLongClick: (FileNode) -> Unit,
    onFileMoreClick: (FileNode) -> Unit,
    onOpenCreateSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val isMultiSelecting = selectedNodeIds.isNotEmpty()
    var sortMenuExpanded by remember { mutableStateOf(false) }

    // Keep per-folder snapshots so outgoing folder stays visually stable during the 120ms exit glide
    val folderSnapshots = remember { mutableMapOf<String, Pair<List<FileNode>, List<FileNode>>>() }
    if (currentFolderId.isNotBlank()) {
        folderSnapshots[currentFolderId] = subfolders to files
        if (folderSnapshots.size > 10) {
            val oldest = folderSnapshots.keys.firstOrNull { it != currentFolderId }
            if (oldest != null) folderSnapshots.remove(oldest)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val gridColumns = when {
            maxWidth >= 840.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        AnimatedContent(
            targetState = currentFolderId,
            transitionSpec = {
                when (navDirection) {
                    NavDirection.ENTER -> {
                        (slideInHorizontally(tween(210, easing = FolderGlideEasing)) { (it * 0.14f).toInt() } +
                            fadeIn(tween(180, easing = FolderGlideEasing)) +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(210, easing = FolderGlideEasing))) togetherWith
                            (slideOutHorizontally(tween(120)) { -(it * 0.06f).toInt() } + fadeOut(tween(110)))
                    }
                    NavDirection.EXIT -> {
                        (slideInHorizontally(tween(210, easing = FolderGlideEasing)) { -(it * 0.14f).toInt() } +
                            fadeIn(tween(180, easing = FolderGlideEasing)) +
                            scaleIn(initialScale = 0.985f, animationSpec = tween(210, easing = FolderGlideEasing))) togetherWith
                            (slideOutHorizontally(tween(120)) { (it * 0.08f).toInt() } + fadeOut(tween(110)))
                    }
                    NavDirection.LATERAL -> {
                        (slideInVertically(tween(170, easing = FolderGlideEasing)) { 18 } +
                            fadeIn(tween(160, easing = FolderGlideEasing))) togetherWith
                            fadeOut(tween(100))
                    }
                    NavDirection.NONE -> {
                        fadeIn(tween(140)) togetherWith fadeOut(tween(90))
                    }
                }
            },
            label = "folder_spatial_transition",
            modifier = Modifier.fillMaxSize()
        ) { targetFolderId ->
            val (renderedFolders, renderedFiles) = if (targetFolderId == currentFolderId) {
                subfolders to files
            } else {
                folderSnapshots[targetFolderId] ?: (emptyList<FileNode>() to emptyList())
            }
            val listState = rememberLazyListState()
            LaunchedEffect(scrollToTopSignal) {
                if (scrollToTopSignal > 0 && targetFolderId == currentFolderId) {
                    listState.animateScrollToItem(0)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("content_view_list"),
                contentPadding = PaddingValues(top = 6.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            // 0. Compact 1-tap full local storage unlock bar when not yet granted
            if (!hasAllFilesAccess) {
                item(key = "all_files_access_banner") {
                    Surface(
                        onClick = onRequestAllFilesAccess,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("content_grant_all_files_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "解锁手机内部存储与 Download 根目录",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "开启「所有文件访问权限」后免挂载直接访问",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = folioColors.inkMuted
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "去开启",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 1. Slim Inline Search Pill (collapsible or open)
            item(key = "search_bar_item") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = folioColors.surfaceSubtle,
                        border = BorderStroke(
                            0.85.dp,
                            if (searchActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else folioColors.hairline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (!searchActive) onToggleSearch(true) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = folioColors.inkMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "搜索文件名或文档内容…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = folioColors.inkMuted
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = {
                                        if (!searchActive) onToggleSearch(true)
                                        onSearchQueryChange(it)
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("search_input")
                                )
                            }
                            if (searchQuery.isNotEmpty() || searchActive) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (searchQuery.isNotEmpty()) onSearchQueryChange("")
                                            else onToggleSearch(false)
                                        }
                                        .testTag("search_clear_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "清除搜索",
                                        tint = folioColors.inkMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Crystal-clear Scope Pill Row (visible whenever searching or filtering by category so scope is never ambiguous)
                    AnimatedVisibility(
                        visible = searchActive || categoryFilter != FileCategory.ALL,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "范围",
                                style = MaterialTheme.typography.labelSmall,
                                color = folioColors.inkMuted
                            )
                            SearchScope.entries.forEach { scope ->
                                val selected = scope == searchScope
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onScopeChange(scope) }
                                        .testTag("scope_chip_${scope.name}"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else folioColors.surfaceSubtle,
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else folioColors.hairline
                                    )
                                ) {
                                    Text(
                                        text = scope.shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Category Filter Chips + Sort Dropdown + Grid/List Toggle
            item(key = "filter_sort_bar") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Compact category pills
                    val categories = listOf(
                        FileCategory.ALL,
                        FileCategory.IMAGE,
                        FileCategory.PDF,
                        FileCategory.TEXT,
                        FileCategory.TABLE
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(categories, key = { it.name }) { cat ->
                            val selected = cat == categoryFilter
                            val count = countsByCategory[cat] ?: 0
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(15.dp))
                                    .clickable { onCategoryChange(cat) }
                                    .testTag("category_chip_${cat.name}"),
                                shape = RoundedCornerShape(15.dp),
                                color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                border = if (selected) null else BorderStroke(0.8.dp, folioColors.hairline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = cat.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (count > 0 || cat == FileCategory.ALL) {
                                        Text(
                                            text = "$count",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.background.copy(alpha = 0.72f)
                                            } else {
                                                folioColors.inkMuted
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact Sort indicator + Layout mode switcher row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Active scope & sort badge
                        Box {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { sortMenuExpanded = true }
                                    .testTag("sort_dropdown_button"),
                                shape = RoundedCornerShape(9.dp),
                                color = folioColors.surfaceSubtle,
                                border = BorderStroke(0.75.dp, folioColors.hairline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = sortOption.shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = folioColors.inkMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            FolioDropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                alignment = Alignment.TopStart,
                                headerLabel = "排序方式",
                                minWidth = 204.dp
                            ) {
                                SortOption.entries.forEach { opt ->
                                    val optIcon = when (opt) {
                                        SortOption.NEWEST -> Icons.Rounded.Schedule
                                        SortOption.OLDEST -> Icons.Rounded.History
                                        SortOption.NAME_ASC, SortOption.NAME_DESC -> Icons.Rounded.SortByAlpha
                                        SortOption.SIZE_DESC -> Icons.Rounded.DataUsage
                                    }
                                    FolioDropdownItem(
                                        label = opt.label,
                                        leadingIcon = optIcon,
                                        selected = opt == sortOption,
                                        onClick = {
                                            onSortChange(opt)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Glanceable active scope indicator text
                        Text(
                            text = if (isSearchingOrCrossFolder) {
                                "${searchScope.shortLabel} · ${renderedFiles.size} 份文件"
                            } else {
                                "当前目录 · ${renderedFolders.size} 目录 ${renderedFiles.size} 文件"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = folioColors.inkMuted,
                            modifier = Modifier.weight(1f)
                        )

                        // Grid / List toggle button (48.dp touch target)
                        IconButton(
                            onClick = onToggleLayout,
                            modifier = Modifier.testTag("layout_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (layoutMode == LayoutMode.GRID) {
                                    Icons.AutoMirrored.Rounded.FormatListBulleted
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = "切换网格或列表视图",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 3. Mixed Folders Section (Frosted Glass Peek Folders, collapsible when many)
            if (renderedFolders.isNotEmpty()) {
                item(key = "folders_section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable(onClick = onToggleFoldersExpanded)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "文件夹",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${renderedFolders.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = folioColors.inkMuted
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (foldersSectionExpanded) "收起" else "展开",
                                style = MaterialTheme.typography.labelMedium,
                                color = folioColors.inkMuted
                            )
                            Icon(
                                imageVector = if (foldersSectionExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = folioColors.inkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (foldersSectionExpanded) {
                    val folderRows = renderedFolders.chunked(gridColumns)
                    items(folderRows, key = { row -> "frow_${row.first().id}" }) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { folder ->
                                FrostedFolderCard(
                                    folder = folder,
                                    isPinned = folder.id in pinnedIds,
                                    onClick = { onFolderClick(folder) },
                                    onLongClick = { onFolderLongClick(folder) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(gridColumns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (renderedFiles.isNotEmpty()) {
                    item(key = "mixed_divider") {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = folioColors.hairline,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // 4. Files Section (Real-content Visual Grid or Minimalist List)
            if (renderedFiles.isNotEmpty()) {
                item(key = "files_section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (categoryFilter == FileCategory.ALL) "文件" else categoryFilter.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${renderedFiles.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = folioColors.inkMuted
                            )
                        }
                        Text(
                            text = "点开可左右滑动连续预览",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = folioColors.inkMuted
                        )
                    }
                }

                if (layoutMode == LayoutMode.GRID) {
                    val fileRows = renderedFiles.chunked(gridColumns)
                    items(fileRows, key = { row -> "filegrid_${row.first().id}" }) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { file ->
                                FileVisualGridCard(
                                    file = file,
                                    isSelected = file.id in selectedNodeIds,
                                    isMultiSelecting = isMultiSelecting,
                                    showPathBadge = isSearchingOrCrossFolder,
                                    onClick = { onFileClick(file) },
                                    onLongClick = { onFileLongClick(file) },
                                    onMoreClick = { onFileMoreClick(file) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(gridColumns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(renderedFiles, key = { "filelist_${it.id}" }) { file ->
                        FileVisualListRow(
                            file = file,
                            isSelected = file.id in selectedNodeIds,
                            isMultiSelecting = isMultiSelecting,
                            showPathBadge = isSearchingOrCrossFolder,
                            onClick = { onFileClick(file) },
                            onLongClick = { onFileLongClick(file) },
                            onMoreClick = { onFileMoreClick(file) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }

            // 5. Empty State
            if (renderedFolders.isEmpty() && renderedFiles.isEmpty()) {
                item(key = "empty_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(folioColors.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOff,
                                contentDescription = null,
                                tint = folioColors.inkMuted,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = if (searchQuery.isNotBlank() || categoryFilter != FileCategory.ALL) {
                                "当前筛选范围内没有匹配项"
                            } else {
                                "这个文件夹还是空的"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (searchQuery.isNotBlank() || categoryFilter != FileCategory.ALL) {
                                "试试切换上方的范围（如「当前项目」或「全部目录」）"
                            } else {
                                "可以新建子目录、创建文档，或从手机相册与本机导入资料"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = folioColors.inkMuted
                        )
                        if (searchQuery.isBlank() && categoryFilter == FileCategory.ALL) {
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(onClick = onOpenCreateSheet) {
                                Text("新建或导入文件")
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
