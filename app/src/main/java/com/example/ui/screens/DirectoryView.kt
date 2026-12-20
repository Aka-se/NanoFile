package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DirectoryTreeEntry
import com.example.model.FileNode
import com.example.model.MountedFolder
import com.example.model.StorageShortcut
import com.example.model.StorageSource
import com.example.ui.components.FrostedFolderCard
import com.example.ui.components.MiniFolderPeekStrip
import com.example.ui.theme.LocalFolioColors

@Composable
fun DirectoryView(
    hasAllFilesAccess: Boolean,
    deviceShortcuts: List<StorageShortcut>,
    treeEntries: List<DirectoryTreeEntry>,
    pinnedNodes: List<FileNode>,
    recentNodes: List<FileNode>,
    currentSubfolders: List<FileNode>,
    mountedFolders: List<MountedFolder>,
    currentFolderId: String,
    pinnedIds: Set<String>,
    onRequestAllFilesAccess: () -> Unit,
    onSelectFolder: (folderId: String, switchToContent: Boolean) -> Unit,
    onToggleExpand: (String) -> Unit,
    onMountDeviceFolder: () -> Unit,
    onUnmountFolder: (String) -> Unit,
    onFolderLongClick: (FileNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("directory_view_list"),
        contentPadding = PaddingValues(top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Samsung Internal Storage Full Access Card or Instant Local Shortcuts
        item(key = "device_storage_section") {
            if (!hasAllFilesAccess) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "开启手机完整本机目录访问",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "授权后可直接高速浏览三星内部存储、Download、Documents、DCIM 与所有自定义项目文件夹，告别逐个挂载与卡顿。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = onRequestAllFilesAccess,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_all_files_button")
                        ) {
                            Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("前往开启所有文件访问权限")
                        }
                    }
                }
            } else if (deviceShortcuts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabelRow(
                        title = "本机存储直达",
                        subtitle = "已开启全盘高速访问",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(deviceShortcuts, key = { it.id }) { shortcut ->
                            val isActive = shortcut.id == currentFolderId
                            Surface(
                                modifier = Modifier
                                    .width(132.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectFolder(shortcut.id, true) }
                                    .testTag("device_shortcut_${shortcut.title}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else folioColors.hairline
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (shortcut.title == "内部存储") Icons.Rounded.Storage else Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = shortcut.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = shortcut.subtitle,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                        color = folioColors.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Pinned Quick-Access Projects (with frosted peek previews)
        if (pinnedNodes.isNotEmpty()) {
            item(key = "pinned_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabelRow(
                        title = "置顶项目",
                        subtitle = "${pinnedNodes.size} 个常用目录",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pinnedNodes, key = { it.id }) { pin ->
                            FrostedFolderCard(
                                folder = pin,
                                isPinned = true,
                                isHighlighted = pin.id == currentFolderId,
                                onClick = { onSelectFolder(pin.id, true) },
                                onLongClick = { onFolderLongClick(pin) },
                                modifier = Modifier.width(156.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Recent visited folders
        if (recentNodes.size > 1) {
            item(key = "recent_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabelRow(
                        title = "最近访问",
                        subtitle = "一键回到相邻目录",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recentNodes, key = { it.id }) { recent ->
                            val isActive = recent.id == currentFolderId
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectFolder(recent.id, true) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) MaterialTheme.colorScheme.primaryContainer else folioColors.surfaceSubtle,
                                border = BorderStroke(
                                    1.dp,
                                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else folioColors.hairline
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = if (isActive) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = recent.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Full Interactive Directory Tree
        item(key = "tree_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "全部目录树",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "点目录同步定位 · 点右侧直达内容",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }

                Surface(
                    onClick = if (hasAllFilesAccess) onMountDeviceFolder else onRequestAllFilesAccess,
                    shape = RoundedCornerShape(20.dp),
                    color = if (hasAllFilesAccess) folioColors.surfaceSubtle else MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        0.8.dp,
                        if (hasAllFilesAccess) folioColors.hairline else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.testTag("mount_device_folder_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (hasAllFilesAccess) Icons.Rounded.PhoneAndroid else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = if (hasAllFilesAccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (hasAllFilesAccess) "外接 SD / U盘" else "开启完整权限",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasAllFilesAccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item(key = "tree_card") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, folioColors.hairline)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    treeEntries.forEachIndexed { idx, entry ->
                        DirectoryTreeRow(
                            entry = entry,
                            onToggleExpand = { onToggleExpand(entry.node.id) },
                            onSelectLocation = { onSelectFolder(entry.node.id, false) },
                            onOpenContent = { onSelectFolder(entry.node.id, true) }
                        )
                        if (idx < treeEntries.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (18 + entry.depth * 18).dp, end = 16.dp)
                                    .height(0.6.dp)
                                    .background(folioColors.hairline.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }
        }

        // 5. Mounted External Folders management
        if (mountedFolders.isNotEmpty()) {
            item(key = "mounted_manage_section") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionLabelRow(
                        title = "已额外挂载的目录",
                        subtitle = "SAF 授权目录"
                    )
                    mountedFolders.forEach { mount ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = folioColors.surfaceSubtle,
                            border = BorderStroke(1.dp, folioColors.hairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = mount.displayName,
                                    style = MaterialTheme.typography.titleSmall,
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
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Visual Peek of Subfolders inside the currently selected directory
        if (currentSubfolders.isNotEmpty()) {
            item(key = "current_subfolders_peek") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabelRow(
                        title = "当前目录下的子文件夹",
                        subtitle = "共 ${currentSubfolders.size} 个",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(currentSubfolders, key = { it.id }) { folder ->
                            FrostedFolderCard(
                                folder = folder,
                                isPinned = folder.id in pinnedIds,
                                onClick = { onSelectFolder(folder.id, true) },
                                onLongClick = { onFolderLongClick(folder) },
                                modifier = Modifier.width(156.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryTreeRow(
    entry: DirectoryTreeEntry,
    onToggleExpand: () -> Unit,
    onSelectLocation: () -> Unit,
    onOpenContent: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val indent = (entry.depth * 18).dp
    val peeks = entry.node.folderSummary?.peekItems.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (entry.isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onSelectLocation)
            .padding(start = indent, end = 8.dp, top = 4.dp, bottom = 4.dp)
            .testTag("tree_row_${entry.node.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.hasSubfolders) {
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("tree_expand_${entry.node.name}")
            ) {
                Icon(
                    imageVector = if (entry.isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = if (entry.isExpanded) "收起子目录" else "展开子目录",
                    tint = folioColors.inkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(34.dp))
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (entry.isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else folioColors.surfaceSubtle
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    entry.node.source == StorageSource.DEVICE_STORAGE && entry.depth == 0 -> Icons.Rounded.Storage
                    entry.node.source == StorageSource.SAF_MOUNT && entry.depth == 0 -> Icons.Rounded.PhoneAndroid
                    entry.isCurrent -> Icons.Rounded.FolderOpen
                    else -> Icons.Rounded.Folder
                },
                contentDescription = null,
                tint = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = entry.node.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (entry.isCurrent || entry.depth == 0) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (entry.isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Text(
                text = entry.node.folderSummary?.breakdownText()
                    ?: if (entry.node.source == StorageSource.DEVICE_STORAGE) "本机存储目录" else "目录",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = folioColors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (peeks.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            MiniFolderPeekStrip(peeks = peeks.take(2))
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenContent)
                .testTag("tree_open_content_${entry.node.name}"),
            shape = RoundedCornerShape(10.dp),
            color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else folioColors.surfaceSubtle
        ) {
            Text(
                text = "查看",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = if (entry.isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun SectionLabelRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = folioColors.inkMuted
        )
    }
}
