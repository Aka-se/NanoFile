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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import com.example.model.FileCategory
import com.example.model.FileNode
import com.example.model.FolioColorTag
import com.example.model.LayoutMode
import com.example.model.NavDirection
import com.example.model.QuickFilter
import com.example.model.SearchScope
import com.example.model.SortOption
import com.example.ui.components.FileVisualGridCard
import com.example.ui.components.FileVisualListRow
import com.example.ui.components.FolioDropdownDivider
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
    quickFilter: QuickFilter,
    colorTagFilter: FolioColorTag? = null,
    nodeColorTags: Map<String, FolioColorTag> = emptyMap(),
    showHiddenFiles: Boolean,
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
    onQuickFilterChange: (QuickFilter) -> Unit,
    onColorTagFilterChange: (FolioColorTag?) -> Unit = {},
    onToggleShowHidden: () -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleLayout: () -> Unit,
    onToggleFoldersExpanded: () -> Unit,
    onFolderClick: (FileNode) -> Unit,
    onFolderLongClick: (FileNode) -> Unit,
    onFileClick: (FileNode) -> Unit,
    onFileLongClick: (FileNode) -> Unit,
    onDragSelectFile: (String) -> Boolean,
    onFileMoreClick: (FileNode) -> Unit,
    onOpenCreateSheet: () -> Unit,
    onOpenRecentFiles: () -> Unit = {},
    onScrolledChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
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
            val containerRootPos = remember(targetFolderId) { mutableStateOf(Offset.Zero) }
            val fileItemRootBounds = remember(targetFolderId) { mutableMapOf<String, Rect>() }

            val isScrolled by remember(listState) {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
                }
            }
            LaunchedEffect(isScrolled, targetFolderId == currentFolderId) {
                if (targetFolderId == currentFolderId) {
                    onScrolledChanged(isScrolled)
                }
            }

            LaunchedEffect(scrollToTopSignal) {
                if (scrollToTopSignal > 0 && targetFolderId == currentFolderId) {
                    listState.animateScrollToItem(0)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        containerRootPos.value = coords.positionInRoot()
                    }
                    .pointerInput(targetFolderId, renderedFiles) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                val rootPt = containerRootPos.value + localOffset
                                val hitId = fileItemRootBounds.entries.firstOrNull { (_, rect) ->
                                    rect.contains(rootPt)
                                }?.key
                                if (hitId != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDragSelectFile(hitId)
                                }
                            },
                            onDrag = { change, _ ->
                                val rootPt = containerRootPos.value + change.position
                                val hitId = fileItemRootBounds.entries.firstOrNull { (_, rect) ->
                                    rect.contains(rootPt)
                                }?.key
                                if (hitId != null && onDragSelectFile(hitId)) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    }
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
                    // Compact category pills (dynamically surface OFFICE/CAD/MEDIA/ARCHIVE when present)
                    val categories = buildList {
                        add(FileCategory.ALL)
                        add(FileCategory.IMAGE)
                        add(FileCategory.PDF)
                        if ((countsByCategory[FileCategory.OFFICE] ?: 0) > 0 || categoryFilter == FileCategory.OFFICE) {
                            add(FileCategory.OFFICE)
                        }
                        if ((countsByCategory[FileCategory.WEB] ?: 0) > 0 || categoryFilter == FileCategory.WEB) {
                            add(FileCategory.WEB)
                        }
                        if ((countsByCategory[FileCategory.EBOOK] ?: 0) > 0 || categoryFilter == FileCategory.EBOOK) {
                            add(FileCategory.EBOOK)
                        }
                        add(FileCategory.TEXT)
                        add(FileCategory.TABLE)
                        if ((countsByCategory[FileCategory.CAD] ?: 0) > 0 || categoryFilter == FileCategory.CAD) {
                            add(FileCategory.CAD)
                        }
                        if ((countsByCategory[FileCategory.MEDIA] ?: 0) > 0 || categoryFilter == FileCategory.MEDIA) {
                            add(FileCategory.MEDIA)
                        }
                        if ((countsByCategory[FileCategory.ARCHIVE] ?: 0) > 0 || categoryFilter == FileCategory.ARCHIVE) {
                            add(FileCategory.ARCHIVE)
                        }
                    }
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

                        // Compact Finder Color-Tag filter pills (auto-shown whenever user has tagged items!)
                        val activeColors = nodeColorTags.values.toSet()
                        if (activeColors.isNotEmpty() || colorTagFilter != null) {
                            items(
                                FolioColorTag.entries.filter { it in activeColors || it == colorTagFilter },
                                key = { "color_${it.name}" }
                            ) { tag ->
                                val selected = tag == colorTagFilter
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(15.dp))
                                        .clickable { onColorTagFilterChange(if (selected) null else tag) }
                                        .testTag("color_filter_${tag.name}"),
                                    shape = RoundedCornerShape(15.dp),
                                    color = if (selected) Color(tag.colorArgb).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        if (selected) 1.dp else 0.8.dp,
                                        if (selected) Color(tag.colorArgb) else folioColors.hairline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(Color(tag.colorArgb))
                                        )
                                        Text(
                                            text = tag.label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.5.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (selected) Color(tag.colorArgb) else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact Sort & Smart Filter + Layout mode switcher row
                    val hasSpecialOption = quickFilter != QuickFilter.NONE || showHiddenFiles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Active sort & smart filter popover trigger
                        Box {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { sortMenuExpanded = true }
                                    .testTag("sort_dropdown_button"),
                                shape = RoundedCornerShape(9.dp),
                                color = if (hasSpecialOption) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else folioColors.surfaceSubtle,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (hasSpecialOption) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else folioColors.hairline
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = null,
                                        tint = if (hasSpecialOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = sortOption.shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        color = if (hasSpecialOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (hasSpecialOption) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = if (hasSpecialOption) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            FolioDropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                alignment = Alignment.TopStart,
                                headerLabel = "排序与智能筛选",
                                minWidth = 216.dp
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
                                FolioDropdownDivider()
                                FolioDropdownItem(
                                    label = "近 7 天修改",
                                    subtitle = "仅看最近一周更新的文件",
                                    leadingIcon = Icons.Rounded.AutoAwesome,
                                    selected = quickFilter == QuickFilter.RECENT_7D,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onQuickFilterChange(
                                            if (quickFilter == QuickFilter.RECENT_7D) QuickFilter.NONE
                                            else QuickFilter.RECENT_7D
                                        )
                                        sortMenuExpanded = false
                                    }
                                )
                                FolioDropdownItem(
                                    label = "大文件 (≥10 MB)",
                                    subtitle = "快速定位占用空间的资料",
                                    leadingIcon = Icons.Rounded.DataUsage,
                                    selected = quickFilter == QuickFilter.LARGE_10MB,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onQuickFilterChange(
                                            if (quickFilter == QuickFilter.LARGE_10MB) QuickFilter.NONE
                                            else QuickFilter.LARGE_10MB
                                        )
                                        sortMenuExpanded = false
                                    }
                                )
                                FolioDropdownDivider()
                                FolioDropdownItem(
                                    label = "显示隐藏文件",
                                    subtitle = "包含 . 开头的系统或配置文件",
                                    leadingIcon = if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    selected = showHiddenFiles,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleShowHidden()
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }

                        // 1-tap global newly appeared files finder pill
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenRecentFiles()
                                }
                                .testTag("content_recent_files_button"),
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "新文件检索",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "新文件",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Glanceable removable quick-filter pill when active
                        if (quickFilter != QuickFilter.NONE) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onQuickFilterChange(QuickFilter.NONE)
                                    }
                                    .testTag("active_quick_filter_pill"),
                                shape = RoundedCornerShape(9.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = quickFilter.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "清除智能筛选",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Glanceable active scope indicator text
                        Text(
                            text = if (isSearchingOrCrossFolder) {
                                "${searchScope.shortLabel} · ${renderedFiles.size} 份"
                            } else {
                                "${renderedFolders.size} 目录 · ${renderedFiles.size} 文件"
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
                                    colorTag = nodeColorTags[folder.id],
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
                            text = if (isMultiSelecting) "长按拖动可滑动连选" else "点开左右滑预览 · 长按拖动连选",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = if (isMultiSelecting) MaterialTheme.colorScheme.primary else folioColors.inkMuted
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
                                    colorTag = nodeColorTags[file.id],
                                    onClick = { onFileClick(file) },
                                    onLongClick = { onFileLongClick(file) },
                                    onMoreClick = { onFileMoreClick(file) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onGloballyPositioned { coords ->
                                            fileItemRootBounds[file.id] = coords.boundsInRoot()
                                        }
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
                            colorTag = nodeColorTags[file.id],
                            onClick = { onFileClick(file) },
                            onLongClick = { onFileLongClick(file) },
                            onMoreClick = { onFileMoreClick(file) },
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .onGloballyPositioned { coords ->
                                    fileItemRootBounds[file.id] = coords.boundsInRoot()
                                }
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
                        val hasAnyFilter = searchQuery.isNotBlank() ||
                            categoryFilter != FileCategory.ALL ||
                            quickFilter != QuickFilter.NONE ||
                            colorTagFilter != null
                        Text(
                            text = if (hasAnyFilter) {
                                "当前筛选范围内没有匹配项"
                            } else {
                                "这个文件夹还是空的"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasAnyFilter) {
                                "试试切换上方的范围或清除筛选条件"
                            } else {
                                "可以新建子目录、创建文档，或从手机相册与本机导入资料"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = folioColors.inkMuted
                        )
                        if (!hasAnyFilter) {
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
