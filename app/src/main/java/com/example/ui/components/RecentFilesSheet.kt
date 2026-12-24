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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileCategory
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.RecentTimeWindow
import com.example.ui.theme.LocalFolioColors

/**
 * Global "Newly Appeared / Recent Files" Discovery Sheet:
 * Instantly surfaces newly downloaded, exported, or saved files across internal storage & workspace
 * (including HTML webpages, PDFs, docs, images, and archives) with time-window & type filters,
 * instant preview, and 1-tap jump straight to the file's parent folder.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentFilesSheet(
    files: List<FileNode>,
    selectedWindow: RecentTimeWindow,
    isScanning: Boolean,
    onDismiss: () -> Unit,
    onSelectWindow: (RecentTimeWindow) -> Unit,
    onRefresh: () -> Unit,
    onPreviewNode: (FileNode) -> Unit,
    onLocateFolder: (FileNode) -> Unit
) {
    val folioColors = LocalFolioColors.current
    var categoryFilter by remember { mutableStateOf(FileCategory.ALL) }
    var keyword by remember { mutableStateOf("") }

    val quickCategories = remember {
        listOf(
            FileCategory.ALL,
            FileCategory.WEB,
            FileCategory.PDF,
            FileCategory.TEXT,
            FileCategory.OFFICE,
            FileCategory.IMAGE,
            FileCategory.ARCHIVE,
            FileCategory.MEDIA
        )
    }

    val countsByCat = remember(files) {
        val map = mutableMapOf<FileCategory, Int>()
        map[FileCategory.ALL] = files.size
        for (f in files) {
            map[f.category] = (map[f.category] ?: 0) + 1
        }
        map
    }

    val filteredFiles = remember(files, categoryFilter, keyword) {
        val q = keyword.trim().lowercase()
        files.filter { node ->
            val catOk = categoryFilter == FileCategory.ALL || node.category == categoryFilter
            val queryOk = q.isEmpty() ||
                node.name.lowercase().contains(q) ||
                node.relativePath.lowercase().contains(q)
            catOk && queryOk
        }
    }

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
            // Header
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
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "新文件检索",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isScanning) {
                                "正在全盘检索最新出现的文件…"
                            } else {
                                "${selectedWindow.label}共发现 ${files.size} 个文件 · 按最新时间排序"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = folioColors.inkMuted
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isScanning,
                    modifier = Modifier.testTag("recent_files_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重新扫描新文件",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Inline keyword filter input
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = folioColors.surfaceSubtle,
                border = BorderStroke(0.8.dp, folioColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 8.dp),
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
                        if (keyword.isEmpty()) {
                            Text(
                                text = "筛选文件名或所在目录（如 html、Download）…",
                                style = MaterialTheme.typography.bodySmall,
                                color = folioColors.inkMuted
                            )
                        }
                        BasicTextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recent_files_search_input")
                        )
                    }
                    if (keyword.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { keyword = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除筛选",
                                tint = folioColors.inkMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // Time window selector row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RecentTimeWindow.entries.forEach { window ->
                    val selected = window == selectedWindow
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable { onSelectWindow(window) }
                            .testTag("recent_window_${window.name}"),
                        shape = RoundedCornerShape(11.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else folioColors.surfaceSubtle,
                        border = if (selected) null else BorderStroke(0.75.dp, folioColors.hairline)
                    ) {
                        Text(
                            text = window.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Category quick-filter pills (highlights HTML 网页 upfront!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickCategories.forEach { cat ->
                    val count = countsByCat[cat] ?: 0
                    if (cat != FileCategory.ALL && cat != FileCategory.WEB && count == 0 && categoryFilter != cat) {
                        return@forEach
                    }
                    val selected = cat == categoryFilter
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable { categoryFilter = cat }
                            .testTag("recent_cat_${cat.name}"),
                        shape = RoundedCornerShape(11.dp),
                        color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                        border = if (selected) null else BorderStroke(0.75.dp, folioColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (cat == FileCategory.WEB) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.background else Color(0xFF0E7A78),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = if (cat == FileCategory.WEB) "HTML 网页 ($count)" else "${cat.label} ($count)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)

            if (isScanning && files.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    Text(
                        text = "正在扫描手机与下载目录中的最新文件…",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }
            } else if (filteredFiles.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "该时间范围或类型下暂无新文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "可切换到「近3天」或「近7天」，或点击右上角刷新",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredFiles, key = { "rec_${it.id}" }) { node ->
                        RecentDiscoveredFileRow(
                            node = node,
                            onPreview = { onPreviewNode(node) },
                            onLocateFolder = { onLocateFolder(node) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentDiscoveredFileRow(
    node: FileNode,
    onPreview: () -> Unit,
    onLocateFolder: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val (badgeLabel, badgeFg, badgeBg) = categoryBadgeStyle(node)
    val folderPath = remember(node.relativePath) {
        val raw = node.relativePath.substringBeforeLast(" / ", "")
        raw.ifBlank { "根目录" }
    }
    val relTime = remember(node.lastModified) {
        FileFormatting.formatRelativeTime(node.lastModified)
    }

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, folioColors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onPreview)
            .testTag("recent_file_row_${node.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeLabel.take(4),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = badgeFg,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = relTime,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "· ${FileFormatting.formatSize(node.sizeBytes)} · $folderPath",
                        style = MaterialTheme.typography.labelSmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            if (node.parentId != null) {
                IconButton(
                    onClick = onLocateFolder,
                    modifier = Modifier.testTag("recent_locate_${node.name}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = "定位到所在文件夹",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}
