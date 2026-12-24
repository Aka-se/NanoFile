package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.ExcelSheet
import com.example.data.FileRepository
import com.example.data.ThumbnailCache
import com.example.model.ExtractMode
import com.example.model.FileCategory
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.PickerConfig
import com.example.ui.components.ApkFilePreview
import com.example.ui.components.CadFilePreview
import com.example.ui.components.DocumentSearchBar
import com.example.ui.components.EpubBookPreview
import com.example.ui.components.FolioDropdownDivider
import com.example.ui.components.FolioDropdownItem
import com.example.ui.components.FolioDropdownMenu
import com.example.ui.components.HighlightedCodeViewer
import com.example.ui.components.HtmlFilePreview
import com.example.ui.components.JsonTreePreview
import com.example.ui.components.MarkdownDocumentView
import com.example.ui.components.MediaFilePreview
import com.example.ui.components.OfficeFilePreview
import com.example.ui.components.SvgFilePreview
import com.example.ui.components.VerticalPageScrubber
import com.example.ui.components.ZipArchivePreview
import com.example.ui.components.extractMarkdownHeadings
import com.example.ui.components.findLineMatches
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.FolioTableSoft
import com.example.ui.theme.FolioTableTint
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Full-screen minimalist file previewer supporting left/right HorizontalPager swiping
 * across adjacent files in the current list, with dedicated renderers for Image, PDF,
 * CSV/Table, and Text/Markdown (including inline quick-edit).
 */
@Composable
fun FilePreviewOverlay(
    files: List<FileNode>,
    initialIndex: Int,
    repository: FileRepository,
    pickerConfig: PickerConfig,
    onPageChanged: (Int) -> Unit,
    onClose: () -> Unit,
    onOpenWithExternal: (FileNode) -> Unit,
    onShare: (FileNode) -> Unit,
    onDetails: (FileNode) -> Unit,
    onRename: (FileNode) -> Unit,
    onCompress: (FileNode) -> Unit = {},
    onMove: (FileNode) -> Unit,
    onCopy: (FileNode) -> Unit,
    onDelete: (FileNode) -> Unit,
    onSaveText: (FileNode, String) -> Unit,
    onExtractArchive: (FileNode, ExtractMode, String?) -> Unit,
    onPickAttachment: (FileNode) -> Unit
) {
    var nestedArchiveEntryNode by remember { mutableStateOf<FileNode?>(null) }

    BackHandler(enabled = nestedArchiveEntryNode == null, onBack = onClose)

    if (files.isEmpty()) {
        onClose()
        return
    }

    val safeInitial = initialIndex.coerceIn(0, files.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial) { files.size }

    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
    }

    val currentFile = files[pagerState.currentPage.coerceIn(0, files.lastIndex)]
    val folioColors = LocalFolioColors.current
    var overflowExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("file_preview_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimalist Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("preview_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "关闭预览",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentFile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${files.size} · ${FileFormatting.formatSize(currentFile.sizeBytes)} · ${FileFormatting.formatShortDate(currentFile.lastModified)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        modifier = Modifier.testTag("preview_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多文件操作",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    FolioDropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                        alignment = Alignment.TopEnd,
                        headerLabel = "文件操作"
                    ) {
                        FolioDropdownItem(
                            label = "压缩为 ZIP",
                            leadingIcon = Icons.Rounded.FolderZip,
                            onClick = {
                                overflowExpanded = false
                                onCompress(currentFile)
                            }
                        )
                        FolioDropdownItem(
                            label = "重命名",
                            leadingIcon = Icons.Rounded.DriveFileRenameOutline,
                            onClick = {
                                overflowExpanded = false
                                onRename(currentFile)
                            }
                        )
                        FolioDropdownItem(
                            label = "剪切（跨目录粘贴）",
                            leadingIcon = Icons.AutoMirrored.Rounded.DriveFileMove,
                            onClick = {
                                overflowExpanded = false
                                onMove(currentFile)
                            }
                        )
                        FolioDropdownItem(
                            label = "复制（跨目录粘贴）",
                            leadingIcon = Icons.Rounded.ContentCopy,
                            onClick = {
                                overflowExpanded = false
                                onCopy(currentFile)
                            }
                        )
                        FolioDropdownItem(
                            label = "查看详情",
                            leadingIcon = Icons.Rounded.Info,
                            onClick = {
                                overflowExpanded = false
                                onDetails(currentFile)
                            }
                        )
                        FolioDropdownDivider()
                        FolioDropdownItem(
                            label = "移入回收站",
                            leadingIcon = Icons.Rounded.DeleteOutline,
                            destructive = true,
                            onClick = {
                                overflowExpanded = false
                                onDelete(currentFile)
                            }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)

            // HorizontalPager: Left/Right swipe smoothly previews adjacent files!
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("preview_horizontal_pager"),
                beyondViewportPageCount = 1
            ) { pageIdx ->
                val node = files[pageIdx]
                when (node.category) {
                    FileCategory.IMAGE -> {
                        if (FileFormatting.isSvgFile(node.name, node.mimeType)) {
                            SvgFilePreview(file = node, repository = repository)
                        } else {
                            ImageFilePreview(file = node)
                        }
                    }
                    FileCategory.PDF -> PdfFilePreview(file = node)
                    FileCategory.EBOOK -> EpubBookPreview(
                        file = node,
                        onOpenExternal = { onOpenWithExternal(node) }
                    )
                    FileCategory.OFFICE -> OfficeFilePreview(
                        file = node,
                        repository = repository,
                        onOpenExternal = { onOpenWithExternal(node) }
                    )
                    FileCategory.CAD -> CadFilePreview(
                        file = node,
                        repository = repository,
                        onOpenExternal = { onOpenWithExternal(node) }
                    )
                    FileCategory.TABLE -> TableFilePreview(file = node, repository = repository)
                    FileCategory.ARCHIVE -> {
                        if (FileFormatting.isApkFile(node.name, node.mimeType)) {
                            ApkFilePreview(
                                file = node,
                                repository = repository,
                                onOpenExternal = { onOpenWithExternal(node) },
                                onExtractArchive = onExtractArchive,
                                onPreviewInnerFile = { innerNode -> nestedArchiveEntryNode = innerNode }
                            )
                        } else {
                            ZipArchivePreview(
                                file = node,
                                repository = repository,
                                onExtractArchive = onExtractArchive,
                                onPreviewInnerFile = { innerNode -> nestedArchiveEntryNode = innerNode }
                            )
                        }
                    }
                    FileCategory.MEDIA -> MediaFilePreview(
                        file = node,
                        repository = repository,
                        isActivePage = pagerState.currentPage == pageIdx
                    )
                    FileCategory.WEB -> HtmlFilePreview(
                        file = node,
                        repository = repository,
                        onSave = { updated -> onSaveText(node, updated) }
                    )
                    FileCategory.TEXT -> TextFilePreview(
                        file = node,
                        repository = repository,
                        onSave = { updated -> onSaveText(node, updated) }
                    )
                    else -> UnsupportedFilePreview(
                        file = node,
                        onOpenExternal = { onOpenWithExternal(node) }
                    )
                }
            }

            // Bottom Floating Action Bar (respecting navigationBarsPadding)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.shadow(10.dp, RoundedCornerShape(28.dp)),
                    shape = RoundedCornerShape(28.dp),
                    color = folioColors.dockBackground,
                    border = BorderStroke(1.dp, folioColors.hairlineStrong.copy(alpha = 0.75f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (pickerConfig.isPickerMode) {
                            IconButton(onClick = { onDetails(currentFile) }) {
                                Icon(Icons.Rounded.Info, contentDescription = "文件详情", modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Button(
                                onClick = { onPickAttachment(currentFile) },
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.testTag("preview_pick_attachment_button")
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("选作附件")
                            }
                        } else {
                            PreviewActionChip(
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                label = "打开",
                                onClick = { onOpenWithExternal(currentFile) },
                                tag = "preview_open_external"
                            )
                            PreviewActionChip(
                                icon = Icons.Rounded.Share,
                                label = "分享",
                                onClick = { onShare(currentFile) },
                                tag = "preview_share"
                            )
                            PreviewActionChip(
                                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                                label = "移动",
                                onClick = { onMove(currentFile) },
                                tag = "preview_move"
                            )
                            PreviewActionChip(
                                icon = Icons.Rounded.Info,
                                label = "详情",
                                onClick = { onDetails(currentFile) },
                                tag = "preview_details"
                            )
                        }
                    }
                }
            }
        }
    }

        // Inline single-file preview modal when tapping an entry inside a ZIP/7Z/TAR/RAR archive
        nestedArchiveEntryNode?.let { innerFile ->
            FilePreviewOverlay(
                files = listOf(innerFile),
                initialIndex = 0,
                repository = repository,
                pickerConfig = PickerConfig(),
                onPageChanged = {},
                onClose = { nestedArchiveEntryNode = null },
                onOpenWithExternal = onOpenWithExternal,
                onShare = onShare,
                onDetails = onDetails,
                onRename = {},
                onCompress = {},
                onMove = {},
                onCopy = {},
                onDelete = {},
                onSaveText = { _, _ -> },
                onExtractArchive = onExtractArchive,
                onPickAttachment = {}
            )
        }
    }
}

@Composable
private fun PreviewActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ImageFilePreview(file: FileNode) {
    val context = LocalContext.current
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }
    val isAnimatedCandidate = remember(file.id) {
        val ext = file.extension
        ext == "gif" || ext == "webp" || file.mimeType.equals("image/gif", ignoreCase = true)
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1.02f) offset + panChange else Offset.Zero
    }

    // Native Android API 28+ ImageDecoder animated playback for GIF & animated WebP (zero extra deps!)
    var animatedDrawable by remember(file.id) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(file.id, isAnimatedCandidate) {
        if (isAnimatedCandidate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable = withContext(Dispatchers.IO) {
                runCatching {
                    val source = when {
                        file.localPath != null -> ImageDecoder.createSource(File(file.localPath))
                        file.contentUri != null -> ImageDecoder.createSource(context.contentResolver, file.contentUri)
                        else -> null
                    }
                    source?.let { ImageDecoder.decodeDrawable(it) }
                }.getOrNull()
            }
        }
    }

    DisposableEffect(animatedDrawable) {
        val anim = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable as? AnimatedImageDrawable
        } else null
        anim?.start()
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                anim?.stop()
            }
        }
    }

    val modelData: Any? = file.localPath?.let { File(it) } ?: file.contentUri

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalFolioColors.current.surfaceSubtle)
            .pointerInput(file.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    }
                )
            }
            .then(
                if (scale > 1.02f) Modifier.transformable(transformState) else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        if (animatedDrawable != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedDrawable is AnimatedImageDrawable) {
            val drawable = animatedDrawable!!
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(drawable)
                        (drawable as? AnimatedImageDrawable)?.start()
                    }
                },
                update = { iv ->
                    if (iv.drawable !== drawable) {
                        iv.setImageDrawable(drawable)
                        (drawable as? AnimatedImageDrawable)?.start()
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(modelData)
                    .crossfade(true)
                    .build(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }

        if (scale > 1.05f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.65f)
            ) {
                Text(
                    text = "${String.format("%.1f", scale)}× · 双击还原",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun PdfFilePreview(file: FileNode) {
    val context = LocalContext.current
    val folioColors = LocalFolioColors.current
    var pageCount by remember(file.id) { mutableIntStateOf(-1) }

    LaunchedEffect(file.id) {
        pageCount = ThumbnailCache.getPdfPageCount(context, file.localPath, file.contentUri)
    }

    when {
        pageCount < 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
        }
        pageCount == 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("无法解析此 PDF 文档", color = folioColors.inkMuted)
            }
        }
        else -> {
            val pdfListState = rememberLazyListState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = pdfListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(folioColors.surfaceSubtle),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(pageCount) { pageIdx ->
                        PdfRenderedPageCard(
                            file = file,
                            pageIndex = pageIdx,
                            totalPages = pageCount
                        )
                    }
                }
                VerticalPageScrubber(
                    listState = pdfListState,
                    totalPages = pageCount,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
    }
}

@Composable
private fun PdfRenderedPageCard(
    file: FileNode,
    pageIndex: Int,
    totalPages: Int
) {
    val context = LocalContext.current
    val folioColors = LocalFolioColors.current
    var bitmap by remember(file.id, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.id, pageIndex) {
        bitmap = ThumbnailCache.loadPdfPageBitmap(
            context = context,
            localPath = file.localPath,
            contentUri = file.contentUri,
            pageIndex = pageIndex,
            targetWidthPx = 1080
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(3.dp, RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(0.75.dp, folioColors.hairline)
        ) {
            if (bitmap != null) {
                val ratio = bitmap!!.width.toFloat() / bitmap!!.height.coerceAtLeast(1).toFloat()
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "${file.name} 第 ${pageIndex + 1} 页",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio.coerceIn(0.45f, 2.2f))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            }
        }
        Text(
            text = "第 ${pageIndex + 1} / $totalPages 页",
            style = MaterialTheme.typography.labelSmall,
            color = folioColors.inkMuted,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun TableFilePreview(
    file: FileNode,
    repository: FileRepository
) {
    val folioColors = LocalFolioColors.current
    var sheets by remember(file.id) { mutableStateOf<List<ExcelSheet>?>(null) }
    var activeSheetIdx by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(file.id) {
        sheets = repository.readExcelSheets(file)
        activeSheetIdx = 0
    }

    val loadedSheets = sheets
    if (loadedSheets == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    if (loadedSheets.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (file.extension == "xls") "旧版二进制 .xls 暂不支持内置解析，可点底部「打开」" else "表格内容为空",
                color = folioColors.inkMuted
            )
        }
        return
    }

    val safeSheetIdx = activeSheetIdx.coerceIn(0, loadedSheets.lastIndex)
    val loadedRows = loadedSheets[safeSheetIdx].rows
    val colCount = (loadedRows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp)
    ) {
        if (loadedSheets.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                loadedSheets.forEachIndexed { idx, sheet ->
                    val selected = idx == safeSheetIdx
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (selected) FolioTableTint else MaterialTheme.colorScheme.surface,
                        border = if (selected) null else BorderStroke(0.75.dp, folioColors.hairline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { activeSheetIdx = idx }
                    ) {
                        Text(
                            text = sheet.name,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "表格直览 · ${loadedRows.size} 行 × $colCount 列",
                style = MaterialTheme.typography.labelMedium,
                color = FolioTableTint
            )
            Text(
                text = "可横向滑动查看完整列",
                style = MaterialTheme.typography.labelSmall,
                color = folioColors.inkMuted
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .horizontalScroll(hScroll)
            ) {
                loadedRows.forEachIndexed { rIdx, row ->
                    val isHeader = rIdx == 0
                    Row(
                        modifier = Modifier
                            .background(
                                when {
                                    isHeader -> FolioTableSoft
                                    rIdx % 2 == 0 -> folioColors.surfaceSubtle.copy(alpha = 0.55f)
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            )
                            .border(0.4.dp, folioColors.hairline.copy(alpha = 0.6f))
                    ) {
                        for (c in 0 until colCount) {
                            val cellText = row.getOrNull(c) ?: ""
                            Box(
                                modifier = Modifier
                                    .width(if (c == 0) 96.dp else 132.dp)
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                            ) {
                                Text(
                                    text = cellText,
                                    style = if (isHeader) {
                                        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                    } else {
                                        MaterialTheme.typography.bodySmall.copy(fontFamily = FolioMonoFamily)
                                    },
                                    color = if (isHeader) FolioTableTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextFilePreview(
    file: FileNode,
    repository: FileRepository,
    onSave: (String) -> Unit
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val isJsonFile = file.extension == "json"
    val isMarkdownFile = file.extension in setOf("md", "markdown")
    val isCodeLike = remember(file.name) { FileFormatting.isCodeFile(file.name) }
    var textContent by remember(file.id) { mutableStateOf<String?>(null) }
    var showFormattedView by remember(file.id) { mutableStateOf(isMarkdownFile || isJsonFile) }
    var isEditing by remember(file.id) { mutableStateOf(false) }
    var draftText by remember(file.id) { mutableStateOf("") }
    var tocExpanded by remember(file.id) { mutableStateOf(false) }
    var searchOpen by remember(file.id) { mutableStateOf(false) }
    var searchQuery by remember(file.id) { mutableStateOf("") }
    var activeMatchIdx by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(file.id) {
        val loaded = repository.readTextContent(file)
        textContent = loaded
        draftText = loaded
    }

    val loaded = textContent
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    val headings = remember(loaded) { extractMarkdownHeadings(loaded) }
    val markdownScrollState = rememberScrollState()
    val headingOffsets = remember(file.id, loaded) { mutableMapOf<Int, Float>() }
    val textLines = remember(loaded) { loaded.lines() }
    val searchMatches = remember(textLines, searchQuery) { findLineMatches(textLines, searchQuery) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Crisp Format Window Switcher: 结构视图/排版格式 vs 纯文本/高亮源码
            if (!isEditing) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, folioColors.hairline, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FormatTabPill(
                        label = if (isJsonFile) "JSON 树" else "排版格式",
                        selected = showFormattedView,
                        onClick = { showFormattedView = true }
                    )
                    FormatTabPill(
                        label = when {
                            isJsonFile -> "源码"
                            isCodeLike -> "代码高亮"
                            else -> "纯文本"
                        },
                        selected = !showFormattedView,
                        onClick = { showFormattedView = false }
                    )
                }
            } else {
                Text(
                    text = "编辑源码 · ${draftText.lines().size} 行",
                    style = MaterialTheme.typography.labelMedium,
                    color = folioColors.inkMuted
                )
            }

            if (isEditing) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        draftText = loaded
                        isEditing = false
                    }) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            onSave(draftText)
                            textContent = draftText
                            isEditing = false
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存")
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (searchOpen) {
                                showFormattedView = false
                            } else {
                                searchQuery = ""
                            }
                        },
                        modifier = Modifier.testTag("text_search_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "文内查找",
                            tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    if (showFormattedView && !isJsonFile && headings.size >= 2) {
                        Box {
                            TextButton(
                                onClick = { tocExpanded = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("markdown_toc_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                    contentDescription = "文档大纲",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("大纲")
                            }
                            FolioDropdownMenu(
                                expanded = tocExpanded,
                                onDismissRequest = { tocExpanded = false },
                                alignment = Alignment.TopEnd,
                                headerLabel = "文档大纲 (${headings.size})",
                                minWidth = 210.dp,
                                maxWidth = 270.dp
                            ) {
                                headings.take(18).forEach { h ->
                                    val indentPrefix = when (h.level) {
                                        1 -> ""
                                        2 -> "  "
                                        3 -> "    "
                                        else -> "      "
                                    }
                                    FolioDropdownItem(
                                        label = "$indentPrefix${h.text}",
                                        subtitle = "H${h.level}",
                                        onClick = {
                                            tocExpanded = false
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val targetY = (headingOffsets[h.index] ?: 0f).toInt().coerceAtLeast(0)
                                            coroutineScope.launch {
                                                markdownScrollState.animateScrollTo(targetY)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    TextButton(onClick = { isEditing = true }) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("编辑")
                    }
                }
            }
        }

        if (!isEditing && searchOpen) {
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    activeMatchIdx = 0
                },
                matchCount = searchMatches.size,
                activeMatchIndex = activeMatchIdx.coerceIn(0, (searchMatches.size - 1).coerceAtLeast(0)),
                onPrevMatch = {
                    if (searchMatches.isNotEmpty()) {
                        activeMatchIdx = if (activeMatchIdx <= 0) searchMatches.lastIndex else activeMatchIdx - 1
                    }
                },
                onNextMatch = {
                    if (searchMatches.isNotEmpty()) {
                        activeMatchIdx = (activeMatchIdx + 1) % searchMatches.size
                    }
                },
                onClose = {
                    searchOpen = false
                    searchQuery = ""
                },
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            when {
                isEditing -> {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FolioMonoFamily,
                            lineHeight = 22.sp
                        )
                    )
                }
                showFormattedView && isJsonFile -> {
                    JsonTreePreview(rawJson = loaded)
                }
                showFormattedView -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(markdownScrollState)
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        MarkdownDocumentView(
                            markdown = loaded,
                            onHeadingPositioned = { idx, yPx ->
                                headingOffsets[idx] = yPx
                            }
                        )
                    }
                }
                else -> {
                    HighlightedCodeViewer(
                        text = loaded,
                        extension = file.extension,
                        showLineNumbers = isCodeLike || searchOpen,
                        enableSyntaxHighlight = isCodeLike,
                        searchQuery = searchQuery,
                        matches = searchMatches,
                        activeMatchIndex = activeMatchIdx
                    )
                }
            }
        }
    }
}

@Composable
private fun FormatTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UnsupportedFilePreview(
    file: FileNode,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(folioColors.surfaceSubtle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = folioColors.inkMuted,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = file.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "该格式暂不支持内置直览，可用系统其他应用打开",
            style = MaterialTheme.typography.bodySmall,
            color = folioColors.inkMuted
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onOpenExternal) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("用其他应用打开")
        }
    }
}
