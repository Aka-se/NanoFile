package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BatchRenameMode
import com.example.model.BatchRenameSpec
import com.example.model.ExtractMode
import com.example.model.FileCategory
import com.example.model.FileDetailsMeta
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.FolioColorTag
import com.example.ui.theme.FolioDangerRed
import com.example.ui.theme.LocalFolioColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeActionBottomSheet(
    node: FileNode,
    isPinned: Boolean,
    currentColorTag: FolioColorTag? = null,
    isPickerMode: Boolean,
    onDismiss: () -> Unit,
    onPickAttachment: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onTogglePin: () -> Unit,
    onSetColorTag: (FolioColorTag?) -> Unit = {},
    onDetails: () -> Unit,
    onRename: () -> Unit,
    onCompress: () -> Unit = {},
    onExtract: (ExtractMode) -> Unit = {},
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B),
        dragHandle = { FolioSheetHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Header
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (node.isDirectory) {
                        node.folderSummary?.breakdownText() ?: "文件夹"
                    } else {
                        "${FileFormatting.formatSize(node.sizeBytes)} · ${FileFormatting.formatFullDate(node.lastModified)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = folioColors.inkMuted
                )
            }

            // macOS Finder 6-dot quick color tag bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "颜色标签",
                    style = MaterialTheme.typography.labelSmall,
                    color = folioColors.inkMuted
                )
                Spacer(modifier = Modifier.width(2.dp))
                FolioColorTag.entries.forEach { tag ->
                    val selected = tag == currentColorTag
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(tag.colorArgb))
                            .border(
                                width = if (selected) 2.2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White,
                                shape = CircleShape
                            )
                            .clickable {
                                onSetColorTag(if (selected) null else tag)
                            }
                            .testTag("color_tag_${tag.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "已选中${tag.label}标签",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                if (currentColorTag != null) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(folioColors.surfaceSubtle)
                            .clickable { onSetColorTag(null) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除颜色标签",
                            tint = folioColors.inkMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)
            Spacer(modifier = Modifier.height(2.dp))

            if (!node.isDirectory && isPickerMode) {
                SheetActionRow(
                    icon = Icons.Rounded.AttachFile,
                    label = "选作附件返回给原应用",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        onDismiss()
                        onPickAttachment()
                    }
                )
            }

            if (node.isDirectory) {
                SheetActionRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (isPinned) "取消置顶目录" else "置顶到常用项目",
                    onClick = {
                        onDismiss()
                        onTogglePin()
                    }
                )
            } else {
                if (node.category == FileCategory.ARCHIVE) {
                    SheetActionRow(
                        icon = Icons.Rounded.Unarchive,
                        label = "解压到同名文件夹",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismiss()
                            onExtract(ExtractMode.SUBFOLDER)
                        }
                    )
                    SheetActionRow(
                        icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                        label = "解压到指定目录…",
                        onClick = {
                            onDismiss()
                            onExtract(ExtractMode.PICK_DESTINATION)
                        }
                    )
                }
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = "用其他应用打开",
                    onClick = {
                        onDismiss()
                        onOpenExternal()
                    }
                )
                SheetActionRow(
                    icon = Icons.Rounded.Share,
                    label = "分享给其他应用",
                    onClick = {
                        onDismiss()
                        onShare()
                    }
                )
            }

            SheetActionRow(
                icon = Icons.Rounded.FolderZip,
                label = "压缩为 ZIP",
                onClick = {
                    onDismiss()
                    onCompress()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.ContentCut,
                label = "剪切（跨目录粘贴）",
                onClick = {
                    onDismiss()
                    onMove()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.ContentCopy,
                label = "复制（跨目录粘贴）",
                onClick = {
                    onDismiss()
                    onCopy()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.DriveFileRenameOutline,
                label = "重命名",
                onClick = {
                    onDismiss()
                    onRename()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = "查看详情",
                onClick = {
                    onDismiss()
                    onDetails()
                }
            )
            HorizontalDivider(
                thickness = 0.75.dp,
                color = folioColors.hairline,
                modifier = Modifier.padding(vertical = 3.dp)
            )
            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = "移入回收站",
                tint = FolioDangerRed,
                onClick = {
                    onDismiss()
                    onDelete()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateAndImportSheet(
    currentFolderName: String,
    hasAllFilesAccess: Boolean,
    onDismiss: () -> Unit,
    onCreateFolder: () -> Unit,
    onCreateNote: () -> Unit,
    onImportPhotos: () -> Unit,
    onImportFiles: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenDeviceStorage: () -> Unit,
    onMountDeviceFolder: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B),
        dragHandle = { FolioSheetHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "添加至「$currentFolderName」",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
            )
            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)
            Spacer(modifier = Modifier.height(4.dp))

            SheetActionRow(
                icon = Icons.Rounded.CreateNewFolder,
                label = "新建文件夹",
                subtitle = "在当前目录下创建新分组",
                onClick = onCreateFolder
            )
            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.NoteAdd,
                label = "新建 Markdown 文档 (.md)",
                subtitle = "支持标题、列表、表格等排版预览",
                onClick = onCreateNote
            )
            SheetActionRow(
                icon = Icons.Rounded.PhotoLibrary,
                label = "从相册导入图片",
                subtitle = "快速复制照片到当前目录",
                onClick = {
                    onDismiss()
                    onImportPhotos()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.UploadFile,
                label = "从手机导入文件 (PDF/表格/文档)",
                subtitle = "将本机资料复制到当前目录",
                onClick = {
                    onDismiss()
                    onImportFiles()
                }
            )
            HorizontalDivider(
                thickness = 0.75.dp,
                color = folioColors.hairline,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            if (hasAllFilesAccess) {
                SheetActionRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    label = "进入手机内部存储根目录",
                    subtitle = "直接访问根目录、Download、Documents 与相册",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        onDismiss()
                        onOpenDeviceStorage()
                    }
                )
                SheetActionRow(
                    icon = Icons.Rounded.Folder,
                    label = "额外挂载外接 U 盘 / SD 卡",
                    subtitle = "仅用于外接存储设备（本机目录已可直接访问）",
                    onClick = {
                        onDismiss()
                        onMountDeviceFolder()
                    }
                )
            } else {
                SheetActionRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    label = "开启手机完整目录访问权限",
                    subtitle = "绕过系统限制，直接读写内部存储根目录与 Download",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        onDismiss()
                        onRequestAllFilesAccess()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileDetailsSheet(
    node: FileNode,
    meta: FileDetailsMeta?,
    onDismiss: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B),
        dragHandle = { FolioSheetHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "项目详情",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = folioColors.surfaceSubtle,
                border = BorderStroke(1.dp, folioColors.hairline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailRow("名称", node.name)
                    DetailRow("类型", if (node.isDirectory) "文件夹" else "${node.category.label} (${node.extension.uppercase().ifBlank { "未知" }})")
                    DetailRow("所在路径", node.relativePath.ifBlank { node.name })
                    if (!node.isDirectory) {
                        DetailRow("文件大小", FileFormatting.formatSize(node.sizeBytes))
                        DetailRow("MIME 类型", node.mimeType)
                    } else {
                        DetailRow("包含内容", node.folderSummary?.breakdownText() ?: "目录")
                    }
                    DetailRow("修改时间", FileFormatting.formatFullDate(node.lastModified))
                    if (meta?.imageWidth != null && meta.imageHeight != null) {
                        DetailRow("图片分辨率", "${meta.imageWidth} × ${meta.imageHeight} px")
                    }
                    if (meta?.pdfPageCount != null && meta.pdfPageCount > 0) {
                        DetailRow("PDF 页数", "${meta.pdfPageCount} 页")
                    }
                    if (meta?.textLineCount != null) {
                        DetailRow("文本行数", "${meta.textLineCount} 行")
                    }
                    if (meta?.tableRowCount != null) {
                        DetailRow("表格维度", "${meta.tableRowCount} 行 × ${meta.tableColumnCount ?: 0} 列")
                    }
                    if (!meta?.apkAppName.isNullOrBlank()) {
                        DetailRow("应用名称", meta!!.apkAppName!!)
                    }
                    if (!meta?.apkPackageName.isNullOrBlank()) {
                        DetailRow("应用包名", meta!!.apkPackageName!!)
                    }
                    if (!meta?.apkVersionName.isNullOrBlank()) {
                        DetailRow("版本号", meta!!.apkVersionName!!)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val folioColors = LocalFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = folioColors.inkMuted,
            modifier = Modifier.width(84.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DestinationFolderPickerSheet(
    title: String,
    destinations: List<Pair<FileNode, Int>>,
    onDismiss: () -> Unit,
    onSelectDestination: (String) -> Unit
) {
    val folioColors = LocalFolioColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = Color(0xFCFFFFFF),
        scrimColor = Color(0x38141C2B),
        dragHandle = { FolioSheetHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            )
            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(destinations, key = { it.first.id }) { (folder, depth) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectDestination(folder.id) }
                            .padding(start = (12 + depth * 18).dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
                            .testTag("dest_folder_${folder.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenameNodeDialog(
    node: FileNode,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameText by remember(node.id) { mutableStateOf(node.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名") },
        text = {
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                singleLine = true,
                label = { Text("新名称") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameText) },
                enabled = nameText.isNotBlank() && nameText.trim() != node.name
            ) {
                Text("确认")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun BatchRenameDialog(
    targets: List<FileNode>,
    onDismiss: () -> Unit,
    onConfirm: (List<Pair<FileNode, String>>) -> Unit
) {
    val folioColors = LocalFolioColors.current
    var mode by remember { mutableStateOf(BatchRenameMode.PREFIX_SUFFIX) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var baseName by remember { mutableStateOf("资料") }
    var startIndexText by remember { mutableStateOf("1") }
    var keepExtension by remember { mutableStateOf(true) }

    val spec = BatchRenameSpec(
        mode = mode,
        prefix = prefix,
        suffix = suffix,
        findText = findText,
        replaceText = replaceText,
        baseName = baseName,
        startIndex = startIndexText.toIntOrNull()?.coerceAtLeast(0) ?: 1,
        padDigits = if (targets.size >= 100) 3 else 2,
        keepExtension = keepExtension
    )
    val previewPairs = remember(targets, spec) {
        FileFormatting.computeBatchRenamedNames(targets, spec)
    }
    val hasChanges = remember(previewPairs) {
        previewPairs.any { (node, newName) -> node.name != newName }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("批量重命名 (${targets.size} 项)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BatchRenameMode.entries.forEach { m ->
                        val selected = m == mode
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { mode = m }
                                .testTag("batch_rename_mode_${m.name}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.onBackground else folioColors.surfaceSubtle,
                            border = if (selected) null else BorderStroke(0.75.dp, folioColors.hairline)
                        ) {
                            Text(
                                text = m.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                when (mode) {
                    BatchRenameMode.PREFIX_SUFFIX -> {
                        OutlinedTextField(
                            value = prefix,
                            onValueChange = { prefix = it },
                            singleLine = true,
                            label = { Text("添加前缀（选填）") },
                            placeholder = { Text("例如：2026_") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_prefix_input")
                        )
                        OutlinedTextField(
                            value = suffix,
                            onValueChange = { suffix = it },
                            singleLine = true,
                            label = { Text("添加后缀（选填）") },
                            placeholder = { Text("例如：_定稿") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_suffix_input")
                        )
                    }
                    BatchRenameMode.FIND_REPLACE -> {
                        OutlinedTextField(
                            value = findText,
                            onValueChange = { findText = it },
                            singleLine = true,
                            label = { Text("查找文本") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_find_input")
                        )
                        OutlinedTextField(
                            value = replaceText,
                            onValueChange = { replaceText = it },
                            singleLine = true,
                            label = { Text("替换为（留空即删除）") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_replace_input")
                        )
                    }
                    BatchRenameMode.SEQUENTIAL -> {
                        OutlinedTextField(
                            value = baseName,
                            onValueChange = { baseName = it },
                            singleLine = true,
                            label = { Text("统一前缀名称") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_base_input")
                        )
                        OutlinedTextField(
                            value = startIndexText,
                            onValueChange = { startIndexText = it.filter(Char::isDigit).take(4) },
                            singleLine = true,
                            label = { Text("起始序号") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { keepExtension = !keepExtension },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = keepExtension, onCheckedChange = { keepExtension = it })
                    Text(
                        text = "保留原文件扩展名",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Live before -> after preview list
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = folioColors.surfaceSubtle,
                    border = BorderStroke(0.75.dp, folioColors.hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(previewPairs.take(30), key = { it.first.id }) { (node, newName) ->
                            val changed = node.name != newName
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = node.name,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = folioColors.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = if (changed) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = newName,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (changed) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(previewPairs) },
                enabled = hasChanges,
                modifier = Modifier.testTag("batch_rename_confirm")
            ) {
                Text("应用重命名")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建文件夹") },
        text = {
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                singleLine = true,
                placeholder = { Text("例如：施工图定稿") },
                label = { Text("文件夹名称") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_folder_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameText) },
                enabled = nameText.isNotBlank()
            ) {
                Text("创建")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun CreateNoteDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, content: String) -> Unit
) {
    var nameText by remember { mutableStateOf("") }
    var bodyText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建文本文档") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    singleLine = true,
                    placeholder = { Text("例如：会议备忘.md") },
                    label = { Text("文件名") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bodyText,
                    onValueChange = { bodyText = it },
                    minLines = 3,
                    maxLines = 6,
                    placeholder = { Text("输入文档内容…") },
                    label = { Text("正文内容") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameText, bodyText) },
                enabled = nameText.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun CompressArchiveDialog(
    targets: List<FileNode>,
    onDismiss: () -> Unit,
    onConfirm: (archiveName: String, password: String?) -> Unit
) {
    val defaultName = remember(targets) {
        if (targets.size == 1) {
            targets.first().name.substringBeforeLast('.').ifBlank { targets.first().name }
        } else {
            "打包归档_${targets.size}项"
        }
    }
    var nameText by remember(defaultName) { mutableStateOf(defaultName) }
    var passwordText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("压缩为 ZIP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "将把 ${targets.size} 个项目打包到当前目录",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFolioColors.current.inkMuted
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    singleLine = true,
                    label = { Text("压缩包名称 (.zip)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("compress_name_input")
                )
                OutlinedTextField(
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    singleLine = true,
                    label = { Text("加密密码（选填，留空则不加密）") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("compress_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameText.trim(), passwordText.takeIf { it.isNotEmpty() }) },
                enabled = nameText.isNotBlank()
            ) {
                Text("开始压缩")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun DeleteConfirmationDialog(
    targets: List<FileNode>,
    onDismiss: () -> Unit,
    onConfirmMoveToTrash: () -> Unit,
    onConfirmPermanentDelete: () -> Unit = onConfirmMoveToTrash
) {
    val label = if (targets.size == 1) "「${targets.first().name}」" else "这 ${targets.size} 个项目"
    val canTrash = targets.any { it.localPath != null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (canTrash) "移入回收站" else "确认删除") },
        text = {
            Text(
                if (canTrash) {
                    "将 $label 移入回收站？文件会保留 7 天，随时可一键还原。"
                } else {
                    "确定要永久删除 $label 吗？外接存储文件删除后无法撤销。"
                }
            )
        },
        confirmButton = {
            Button(
                onClick = if (canTrash) onConfirmMoveToTrash else onConfirmPermanentDelete,
                colors = ButtonDefaults.buttonColors(containerColor = FolioDangerRed)
            ) {
                Text(if (canTrash) "移入回收站" else "永久删除", color = Color.White)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canTrash) {
                    TextButton(onClick = onConfirmPermanentDelete) {
                        Text("彻底删除", color = FolioDangerRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun FolioSheetHandle() {
    val folioColors = LocalFolioColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(50))
                .background(folioColors.hairlineStrong)
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val isDestructive = tint == FolioDangerRed
    val iconContainer = when {
        isDestructive -> FolioDangerRed.copy(alpha = 0.10f)
        tint == MaterialTheme.colorScheme.primary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> folioColors.surfaceSubtle
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = tint
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = folioColors.inkMuted
                )
            }
        }
    }
}
