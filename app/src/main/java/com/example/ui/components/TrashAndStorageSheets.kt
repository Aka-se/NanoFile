package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.StorageAnalysisResult
import com.example.model.StorageUsageSummary
import com.example.model.TrashItem
import com.example.ui.theme.FolioDangerRed
import com.example.ui.theme.LocalFolioColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashBottomSheet(
    items: List<TrashItem>,
    onDismiss: () -> Unit,
    onRestore: (TrashItem) -> Unit,
    onDeletePermanently: (TrashItem) -> Unit,
    onEmptyTrash: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val totalSize = remember(items) { items.sumOf { it.sizeBytes } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "回收站（7 天自动清理）",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (items.isEmpty()) "回收站为空" else "${items.size} 个项目 · 共 ${FileFormatting.formatSize(totalSize)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }
                if (items.isNotEmpty()) {
                    TextButton(
                        onClick = onEmptyTrash,
                        modifier = Modifier.testTag("empty_trash_button")
                    ) {
                        Text("全部清空", color = FolioDangerRed, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)

            if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = folioColors.inkMuted.copy(alpha = 0.6f),
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "暂无已删除文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = folioColors.inkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        val daysLeft = remember(item.deletedAtMs) {
                            val elapsedDays = ((System.currentTimeMillis() - item.deletedAtMs) / (24L * 60L * 60L * 1000L)).toInt()
                            (7 - elapsedDays).coerceIn(1, 7)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = folioColors.surfaceSubtle,
                            border = BorderStroke(0.75.dp, folioColors.hairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.originalName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FileFormatting.formatSize(item.sizeBytes)} · 剩余 ${daysLeft} 天",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = folioColors.inkMuted
                                    )
                                }
                                IconButton(
                                    onClick = { onRestore(item) },
                                    modifier = Modifier.testTag("restore_trash_${item.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RestoreFromTrash,
                                        contentDescription = "还原到原位置",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePermanently(item) },
                                    modifier = Modifier.testTag("purge_trash_${item.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteForever,
                                        contentDescription = "彻底删除",
                                        tint = FolioDangerRed,
                                        modifier = Modifier.size(20.dp)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerSheet(
    usage: StorageUsageSummary,
    analysis: StorageAnalysisResult?,
    isAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onPreviewNode: (FileNode) -> Unit,
    onTrashNode: (FileNode) -> Unit,
    onOpenFolder: (FileNode) -> Unit = {},
    onCleanEmptyFolders: (List<FileNode>) -> Unit = {}
) {
    val folioColors = LocalFolioColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "目录占用" to Icons.Rounded.FolderOpen,
        "大文件" to Icons.Rounded.Storage,
        "空文件夹" to Icons.Rounded.FolderDelete,
        "重复文件" to Icons.Rounded.FileCopy,
        "安装包" to Icons.Rounded.Android,
        "近期下载" to Icons.Rounded.Download
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CleaningServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "存储空间分析",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (usage.totalBytes > 0L) {
                            Text(
                                text = "已用 ${FileFormatting.formatSize(usage.usedBytes)} / ${FileFormatting.formatSize(usage.totalBytes)} · 可用 ${FileFormatting.formatSize(usage.freeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = folioColors.inkMuted
                            )
                        }
                    }
                }
                TextButton(onClick = onRefresh, enabled = !isAnalyzing) {
                    Text(if (isAnalyzing) "扫描中…" else "重新扫描")
                }
            }

            // Tab pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    val selected = selectedTab == idx
                    val count = when (idx) {
                        0 -> analysis?.folderRanking?.size ?: 0
                        1 -> analysis?.largeFiles?.size ?: 0
                        2 -> analysis?.emptyFolders?.size ?: 0
                        3 -> analysis?.duplicateGroups?.size ?: 0
                        4 -> analysis?.apkFiles?.size ?: 0
                        else -> analysis?.recentDownloads?.size ?: 0
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedTab = idx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.onBackground else folioColors.surfaceSubtle,
                        border = if (selected) null else BorderStroke(0.75.dp, folioColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.background else folioColors.inkMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$label ($count)",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)

            if (isAnalyzing || analysis == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    Text(
                        text = "正在扫描大文件、重复文件与安装包…",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            if (analysis.folderRanking.isEmpty()) {
                                item { EmptyAnalysisHint("暂无可统计的目录占用数据") }
                            } else {
                                val maxFolderBytes = analysis.folderRanking.firstOrNull()?.totalBytes?.coerceAtLeast(1L) ?: 1L
                                items(analysis.folderRanking, key = { "fstat_${it.node.id}" }) { stat ->
                                    val share = (stat.totalBytes.toFloat() / maxFolderBytes.toFloat()).coerceIn(0.03f, 1f)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(0.75.dp, folioColors.hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenFolder(stat.node) }
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Folder,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = stat.node.name,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 13.5.sp
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = FileFormatting.formatSize(stat.totalBytes),
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(folioColors.surfaceSubtle)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(share)
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.82f))
                                                )
                                            }
                                            Text(
                                                text = "${stat.fileCount} 个文件 · ${stat.node.relativePath.ifBlank { stat.node.name }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = folioColors.inkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            if (analysis.largeFiles.isEmpty()) {
                                item { EmptyAnalysisHint("未发现 10 MB 以上的大文件") }
                            } else {
                                items(analysis.largeFiles, key = { "lg_${it.id}" }) { node ->
                                    AnalyzerFileRow(node = node, onPreview = { onPreviewNode(node) }, onTrash = { onTrashNode(node) })
                                }
                            }
                        }
                        2 -> {
                            if (analysis.emptyFolders.isEmpty()) {
                                item { EmptyAnalysisHint("非常整洁，未发现残留空文件夹") }
                            } else {
                                item(key = "clean_all_empty_bar") {
                                    Surface(
                                        onClick = { onCleanEmptyFolders(analysis.emptyFolders) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFFFF5F4),
                                        border = BorderStroke(0.8.dp, Color(0xFFEBC3BE)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("clean_all_empty_folders_button")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "共检测到 ${analysis.emptyFolders.size} 个空文件夹",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = Color(0xFFC23B2B)
                                            )
                                            Text(
                                                text = "一键全部清理",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = FolioDangerRed
                                            )
                                        }
                                    }
                                }
                                items(analysis.emptyFolders, key = { "emp_${it.id}" }) { folder ->
                                    AnalyzerFileRow(
                                        node = folder,
                                        onPreview = { onOpenFolder(folder) },
                                        onTrash = { onCleanEmptyFolders(listOf(folder)) }
                                    )
                                }
                            }
                        }
                        3 -> {
                            if (analysis.duplicateGroups.isEmpty()) {
                                item { EmptyAnalysisHint("太棒了！未检测到重复文件") }
                            } else {
                                items(analysis.duplicateGroups, key = { "dup_${it.hashKey}" }) { group ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = folioColors.surfaceSubtle,
                                        border = BorderStroke(0.75.dp, folioColors.hairline)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "重复 ${group.files.size} 份 · 单份 ${FileFormatting.formatSize(group.sizeBytes)}（可释放 ${FileFormatting.formatSize(group.sizeBytes * (group.files.size - 1))}）",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            group.files.forEach { f ->
                                                AnalyzerFileRow(node = f, onPreview = { onPreviewNode(f) }, onTrash = { onTrashNode(f) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        4 -> {
                            if (analysis.apkFiles.isEmpty()) {
                                item { EmptyAnalysisHint("未发现残留的 APK 安装包") }
                            } else {
                                items(analysis.apkFiles, key = { "apk_${it.id}" }) { node ->
                                    AnalyzerFileRow(node = node, onPreview = { onPreviewNode(node) }, onTrash = { onTrashNode(node) })
                                }
                            }
                        }
                        else -> {
                            if (analysis.recentDownloads.isEmpty()) {
                                item { EmptyAnalysisHint("暂无近期下载文件") }
                            } else {
                                items(analysis.recentDownloads, key = { "dl_${it.id}" }) { node ->
                                    AnalyzerFileRow(node = node, onPreview = { onPreviewNode(node) }, onTrash = { onTrashNode(node) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAnalysisHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = LocalFolioColors.current.inkMuted)
    }
}

@Composable
private fun AnalyzerFileRow(
    node: FileNode,
    onPreview: () -> Unit,
    onTrash: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, folioColors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPreview)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, fontSize = 13.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${FileFormatting.formatSize(node.sizeBytes)} · ${node.relativePath.substringBeforeLast(" / ", node.relativePath)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = folioColors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTrash) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "移入回收站",
                    tint = FolioDangerRed,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
