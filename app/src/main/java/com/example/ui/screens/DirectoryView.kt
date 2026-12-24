package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DirectoryTreeEntry
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.FolioColorTag
import com.example.model.MountedFolder
import com.example.model.StorageShortcut
import com.example.model.StorageSource
import com.example.model.StorageUsageSummary
import com.example.ui.theme.LocalFolioColors

/**
 * Compact, macOS Finder-inspired Directory Tree view:
 * - Slim top strips for storage shortcuts & pinned/recent folders so 80%+ of the viewport is the clean tree
 * - Narrow single-line virtualized tree rows (no redundant "本机存储目录" subtitles)
 * - Auto-scrolls directly to the currently active folder when entering Directory view
 * - Double-tapping the bottom "目录" tab smoothly glides back to the top
 */
@Composable
fun DirectoryView(
    hasAllFilesAccess: Boolean,
    deviceShortcuts: List<StorageShortcut>,
    treeEntries: List<DirectoryTreeEntry>,
    pinnedNodes: List<FileNode>,
    recentNodes: List<FileNode>,
    mountedFolders: List<MountedFolder>,
    nodeColorTags: Map<String, FolioColorTag> = emptyMap(),
    storageUsage: StorageUsageSummary = StorageUsageSummary(0L, 0L, 0L),
    trashCount: Int = 0,
    isDualPane: Boolean = false,
    currentFolderId: String,
    showHiddenFiles: Boolean,
    locateCurrentSignal: Int,
    scrollToTopSignal: Int,
    onRequestAllFilesAccess: () -> Unit,
    onSelectFolder: (folderId: String, switchToContent: Boolean) -> Unit,
    onToggleExpand: (String) -> Unit,
    onToggleShowHidden: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit = {},
    onOpenRecentFiles: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onMountDeviceFolder: () -> Unit,
    onUnmountFolder: (String) -> Unit,
    onFolderLongClick: (FileNode) -> Unit,
    onScrolledChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
        }
    }
    LaunchedEffect(isScrolled) {
        onScrolledChanged(isScrolled)
    }

    // Merge pinned + recent into one compact deduplicated pill strip
    val quickHistoryPills = remember(pinnedNodes, recentNodes) {
        val seen = HashSet<String>()
        buildList {
            for (pin in pinnedNodes) {
                if (seen.add(pin.id)) add(pin to true)
            }
            for (rec in recentNodes) {
                if (seen.add(rec.id)) add(rec to false)
            }
        }.take(10)
    }

    // Calculate how many header items precede treeEntries inside the LazyColumn
    val hasShortcutsOrBanner = !hasAllFilesAccess || deviceShortcuts.isNotEmpty()
    val hasHistoryStrip = quickHistoryPills.isNotEmpty()
    val hasUtilityStrip = true
    val treeStartIndex = (if (hasShortcutsOrBanner) 1 else 0) +
        (if (hasHistoryStrip) 1 else 0) +
        (if (hasUtilityStrip) 1 else 0) +
        1 // +1 for tree_header

    // Auto-scroll right to the current active folder once the refreshed tree contains it
    var lastLocatedSignal by remember { mutableIntStateOf(-1) }
    LaunchedEffect(locateCurrentSignal, treeEntries, currentFolderId) {
        if (locateCurrentSignal <= 0 || locateCurrentSignal == lastLocatedSignal) return@LaunchedEffect
        if (treeEntries.isEmpty() || currentFolderId.isBlank()) return@LaunchedEffect
        val matchIdx = treeEntries.indexOfFirst { it.node.id == currentFolderId && it.isCurrent }
        if (matchIdx >= 0) {
            withFrameNanos { }
            val targetLazyIndex = treeStartIndex + matchIdx
            val topContextOffsetPx = with(density) { -110.dp.roundToPx() }
            listState.animateScrollToItem(targetLazyIndex, topContextOffsetPx)
            lastLocatedSignal = locateCurrentSignal
        }
    }

    // Re-tapping the already-active bottom "目录" dock tab smoothly returns to top
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0) {
            listState.animateScrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("directory_view_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // 1. Ultra-compact storage shortcut pills OR slim permission unlock strip
        if (hasShortcutsOrBanner) {
            item(key = "compact_shortcuts_bar") {
                if (!hasAllFilesAccess) {
                    Surface(
                        onClick = onRequestAllFilesAccess,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("grant_all_files_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "开启手机完整内部存储与 Download 访问",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "去开启",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "sc_prefix_label") {
                            Text(
                                text = "直达",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = folioColors.inkMuted,
                                modifier = Modifier.padding(end = 2.dp)
                            )
                        }
                        items(deviceShortcuts, key = { "sc_${it.id}" }) { shortcut ->
                            val isActive = shortcut.id == currentFolderId
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { onSelectFolder(shortcut.id, true) }
                                    .testTag("device_shortcut_${shortcut.title}"),
                                shape = RoundedCornerShape(11.dp),
                                color = if (isActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    0.8.dp,
                                    if (isActive) MaterialTheme.colorScheme.onBackground else folioColors.hairline
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (shortcut.title == "内部存储") Icons.Rounded.Storage else Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (isActive) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = shortcut.title,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        ),
                                        color = if (isActive) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Single slim strip for pinned + recent folders (occupies only ~36dp!)
        if (hasHistoryStrip) {
            item(key = "compact_history_strip") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item(key = "hist_prefix_label") {
                        Text(
                            text = "最近",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = folioColors.inkMuted,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                    }
                    items(quickHistoryPills, key = { (node, _) -> "hist_${node.id}" }) { (node, isPinned) ->
                        val isActive = node.id == currentFolderId
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(9.dp))
                                .combinedClickable(
                                    onClick = { onSelectFolder(node.id, true) },
                                    onLongClick = { onFolderLongClick(node) }
                                ),
                            shape = RoundedCornerShape(9.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else folioColors.surfaceSubtle,
                            border = BorderStroke(
                                0.7.dp,
                                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else folioColors.hairline.copy(alpha = 0.8f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = if (isPinned || isActive) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = node.name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2.5 Compact Storage Bar + Storage Analyzer & 7-Day Recycle Bin strip
        if (hasUtilityStrip) {
            item(key = "storage_and_trash_strip") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onOpenStorageAnalyzer,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.75.dp, folioColors.hairline),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("directory_storage_analyzer_button")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CleaningServices,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (storageUsage.totalBytes > 0L) {
                                            "可用 ${FileFormatting.formatSize(storageUsage.freeBytes)}"
                                        } else {
                                            "空间分析"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "分析",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 10.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (storageUsage.totalBytes > 0L) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(folioColors.surfaceSubtle)
                                ) {
                                    val frac = storageUsage.usedFraction.coerceIn(0.03f, 1f)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (frac > 0.88f) Color(0xFFD94A38)
                                                else MaterialTheme.colorScheme.primary
                                            )
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        onClick = onOpenRecentFiles,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("directory_recent_files_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "新文件检索",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "新文件",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenTrash,
                        shape = RoundedCornerShape(12.dp),
                        color = if (trashCount > 0) Color(0xFFFFF5F4) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            0.75.dp,
                            if (trashCount > 0) Color(0xFFEBC3BE) else folioColors.hairline
                        ),
                        modifier = Modifier.testTag("directory_trash_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "回收站",
                                tint = if (trashCount > 0) Color(0xFFD94A38) else folioColors.inkMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (trashCount > 0) "回收站 $trashCount" else "回收站",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                color = if (trashCount > 0) Color(0xFFC23B2B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Slim Directory Tree Header
        item(key = "tree_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "目录结构",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (!isDualPane) {
                        Text(
                            text = "再点「目录」回顶",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = folioColors.inkMuted
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Hidden files quick switch pill
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleShowHidden()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (showHiddenFiles) MaterialTheme.colorScheme.primaryContainer else folioColors.surfaceSubtle,
                        border = BorderStroke(
                            0.75.dp,
                            if (showHiddenFiles) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else folioColors.hairline
                        ),
                        modifier = Modifier.testTag("directory_hidden_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "显示或隐藏隐藏文件",
                                tint = if (showHiddenFiles) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "隐藏",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (showHiddenFiles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        onClick = if (hasAllFilesAccess) onMountDeviceFolder else onRequestAllFilesAccess,
                        shape = RoundedCornerShape(16.dp),
                        color = if (hasAllFilesAccess) folioColors.surfaceSubtle else MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(
                            0.75.dp,
                            if (hasAllFilesAccess) folioColors.hairline else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.testTag("mount_device_folder_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (hasAllFilesAccess) Icons.Rounded.PhoneAndroid else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (hasAllFilesAccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (hasAllFilesAccess) "外接 SD" else "开启权限",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (hasAllFilesAccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // 4. Virtualized, narrow single-line Finder-style tree rows (each row individually scrollable!)
        itemsIndexed(
            items = treeEntries,
            key = { _, entry -> "tree_${entry.node.id}" }
        ) { idx, entry ->
            val isFirst = idx == 0
            val isLast = idx == treeEntries.lastIndex
            SlimDirectoryTreeRow(
                entry = entry,
                colorTag = nodeColorTags[entry.node.id],
                isFirst = isFirst,
                isLast = isLast,
                onToggleExpand = { onToggleExpand(entry.node.id) },
                onSelectLocation = { onSelectFolder(entry.node.id, false) },
                onOpenContent = { onSelectFolder(entry.node.id, !isDualPane) },
                onLongClick = { onFolderLongClick(entry.node) }
            )
        }

        // 5. Mounted External SAF Folders management (only when mounted)
        if (mountedFolders.isNotEmpty()) {
            item(key = "mounted_manage_section") {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "已挂载的外接存储",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = folioColors.inkMuted
                    )
                    mountedFolders.forEach { mount ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = folioColors.surfaceSubtle,
                            border = BorderStroke(0.8.dp, folioColors.hairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = mount.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onUnmountFolder(mount.uriString) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "移除挂载目录",
                                        tint = folioColors.inkMuted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlimDirectoryTreeRow(
    entry: DirectoryTreeEntry,
    colorTag: FolioColorTag? = null,
    isFirst: Boolean,
    isLast: Boolean,
    onToggleExpand: () -> Unit,
    onSelectLocation: () -> Unit,
    onOpenContent: () -> Unit,
    onLongClick: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    val clampedDepth = entry.depth.coerceAtMost(6)
    val indent = (clampedDepth * 16).dp
    val guideLineColor = folioColors.hairline.copy(alpha = 0.85f)
    val rowShape = when {
        isFirst && isLast -> RoundedCornerShape(16.dp)
        isFirst -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        isLast -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
        else -> RoundedCornerShape(0.dp)
    }

    val rowBg = if (entry.isCurrent) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(rowShape)
            .background(rowBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .drawBehind {
                    if (clampedDepth > 0) {
                        val strokePx = 1.dp.toPx()
                        for (level in 0 until clampedDepth) {
                            val x = (20 + level * 16).dp.toPx()
                            drawLine(
                                color = guideLineColor,
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = strokePx
                            )
                        }
                    }
                }
                .combinedClickable(
                    onClick = onOpenContent,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                )
                .padding(start = 6.dp + indent, end = 8.dp)
                .testTag("tree_row_${entry.node.name}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left active location bar for instant visual anchoring
            if (entry.isCurrent) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }

            // Expand/Collapse chevron (48dp touch target via minimumInteractiveComponentSize)
            if (entry.hasSubfolders) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleExpand()
                        }
                        .testTag("tree_expand_${entry.node.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (entry.isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (entry.isExpanded) "收起子目录" else "展开子目录",
                        tint = if (entry.isCurrent) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(24.dp))
            }

            Spacer(modifier = Modifier.width(2.dp))

            // Clean compact folder icon (no bulky background box)
            Icon(
                imageVector = when {
                    entry.node.source == StorageSource.DEVICE_STORAGE && entry.depth == 0 -> Icons.Rounded.Storage
                    entry.node.source == StorageSource.SAF_MOUNT && entry.depth == 0 -> Icons.Rounded.PhoneAndroid
                    entry.isCurrent -> Icons.Rounded.FolderOpen
                    else -> Icons.Rounded.Folder
                },
                contentDescription = null,
                tint = when {
                    entry.isCurrent -> MaterialTheme.colorScheme.primary
                    entry.depth == 0 -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                },
                modifier = Modifier.size(17.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            if (colorTag != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(colorTag.colorArgb))
                )
                Spacer(modifier = Modifier.width(5.dp))
            }

            // Single-line crisp folder title (no redundant "本机存储目录" clutter!)
            Text(
                text = entry.node.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = when {
                        entry.isCurrent -> FontWeight.SemiBold
                        entry.depth == 0 -> FontWeight.SemiBold
                        else -> FontWeight.Normal
                    },
                    fontSize = 14.sp
                ),
                color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (entry.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "已置顶",
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(12.dp)
                )
            }

            // Quiet inline count only if cached in RAM
            val totalItems = entry.node.folderSummary?.totalItems
            if (totalItems != null && totalItems > 0) {
                Text(
                    text = "$totalItems",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (entry.isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else folioColors.inkMuted,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            if (entry.isCurrent) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = "当前所在目录",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Spacer(modifier = Modifier.width(4.dp))
                // Compact tap target to stay in tree & highlight location without leaving tree
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSelectLocation)
                        .testTag("tree_open_content_${entry.node.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "进入目录",
                        tint = folioColors.inkMuted.copy(alpha = 0.65f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (!isLast) {
            HorizontalDivider(
                thickness = 0.6.dp,
                color = folioColors.hairline.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = (36 + entry.depth.coerceAtMost(6) * 16).dp, end = 12.dp)
            )
        }
    }
}
