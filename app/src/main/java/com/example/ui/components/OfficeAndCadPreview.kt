package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DocxDocument
import com.example.data.DwgInspection
import com.example.data.DxfDrawing
import com.example.data.DxfEntity
import com.example.data.FileRepository
import com.example.data.PptxDocument
import com.example.data.SlideContent
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.ui.theme.FolioAccentBlue
import com.example.ui.theme.FolioAccentBlueSoft
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors
import kotlin.math.min

private val PptCoral = Color(0xFFD04A2B)
private val PptCoralSoft = Color(0xFFFFF0EC)
private val WordCobalt = Color(0xFF2358B8)
private val WordCobaltSoft = Color(0xFFEDF3FF)
private val CadTeal = Color(0xFF0E7A78)
private val CadTealSoft = Color(0xFFE9F7F6)

/**
 * Built-in Office Preview router: PPT/PPTX slide deck viewer & DOC/DOCX/RTF document reader.
 */
@Composable
fun OfficeFilePreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    if (FileFormatting.isPresentationFile(file.name, file.mimeType)) {
        PresentationFilePreview(
            file = file,
            repository = repository,
            onOpenExternal = onOpenExternal
        )
    } else {
        WordDocumentPreview(
            file = file,
            repository = repository,
            onOpenExternal = onOpenExternal
        )
    }
}

@Composable
private fun PresentationFilePreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    var doc by remember(file.id) { mutableStateOf<PptxDocument?>(null) }

    LaunchedEffect(file.id) {
        doc = repository.parsePresentation(file)
    }

    val loaded = doc
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    if (loaded.slides.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(folioColors.surfaceSubtle)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(PptCoralSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Slideshow, null, tint = PptCoral, modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (loaded.isLegacyBinary) "旧版二进制 .ppt 暂无法解析页面结构" else "未解析到幻灯片文字内容",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "可使用手机上的 WPS / PowerPoint 查看完整排版动画",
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
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
    ) {
        // Slim deck info bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Slideshow,
                    contentDescription = null,
                    tint = PptCoral,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (loaded.isLegacyBinary) {
                        "旧版 PPT 文本提取 · ${loaded.slides.size} 段"
                    } else {
                        "幻灯片直览 · 共 ${loaded.slides.size} 页"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PptCoral
                )
            }
            Text(
                text = "上下滑动翻页",
                style = MaterialTheme.typography.labelSmall,
                color = folioColors.inkMuted
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pptx_slides_list"),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(loaded.slides, key = { "slide_${it.index}" }) { slide ->
                SlidePreviewCard(
                    file = file,
                    slide = slide,
                    totalSlides = loaded.slides.size,
                    repository = repository
                )
            }
        }
    }
}

@Composable
private fun SlidePreviewCard(
    file: FileNode,
    slide: SlideContent,
    totalSlides: Int,
    repository: FileRepository
) {
    val folioColors = LocalFolioColors.current
    var slideBitmap by remember(file.id, slide.embeddedImageEntry) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.id, slide.embeddedImageEntry) {
        val entry = slide.embeddedImageEntry
        if (!entry.isNullOrBlank()) {
            slideBitmap = repository.loadEmbeddedOfficeImage(file, entry)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x16141C2B)),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(0.85.dp, folioColors.hairline)
    ) {
        SelectionContainer {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Subtle coral accent top header bar with slide number
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PptCoralSoft.copy(alpha = 0.65f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SLIDE %02d".format(slide.index),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FolioMonoFamily,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = PptCoral
                    )
                    Text(
                        text = "${slide.index} / $totalSlides",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                        color = folioColors.inkMuted
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (slide.title.isNotBlank()) {
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                lineHeight = 24.sp
                            ),
                            color = Color(0xFF14171F)
                        )
                    }

                    slideBitmap?.let { bmp ->
                        val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "第 ${slide.index} 页配图",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio.coerceIn(0.6f, 2.4f))
                                .clip(RoundedCornerShape(10.dp))
                                .background(folioColors.surfaceSubtle)
                        )
                    }

                    slide.paragraphs.forEach { para ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = PptCoral.copy(alpha = 0.75f),
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = para,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp
                                ),
                                color = Color(0xFF2B313D),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (!slide.notes.isNullOrBlank()) {
                        HorizontalDivider(thickness = 0.6.dp, color = folioColors.hairline)
                        Text(
                            text = "备注：${slide.notes}",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = folioColors.inkMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WordDocumentPreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    var doc by remember(file.id) { mutableStateOf<DocxDocument?>(null) }

    LaunchedEffect(file.id) {
        doc = repository.parseWordDocument(file)
    }

    val loaded = doc
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    if (loaded.blocks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(folioColors.surfaceSubtle)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(WordCobaltSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Description, null, tint = WordCobalt, modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "未能提取到文档正文",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(onClick = onOpenExternal) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("用其他应用打开")
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (loaded.isLegacyBinary) "旧版 Word 文本提取" else "Word 文档直览",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = WordCobalt
            )
            Text(
                text = "${loaded.blocks.size} 段 · 约 ${loaded.wordCount} 字",
                style = MaterialTheme.typography.labelSmall,
                color = folioColors.inkMuted
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            SelectionContainer {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("docx_blocks_list"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(loaded.blocks) { block ->
                        when {
                            block.isTableRow && block.cells.isNotEmpty() -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(folioColors.surfaceSubtle)
                                        .border(0.6.dp, folioColors.hairline, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    block.cells.take(4).forEach { cell ->
                                        Text(
                                            text = cell,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            block.isHeading -> {
                                Text(
                                    text = block.text,
                                    style = when (block.headingLevel) {
                                        1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                        else -> MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                                    },
                                    color = Color(0xFF14171F),
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            else -> {
                                Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 24.sp
                                    ),
                                    color = Color(0xFF222732)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Built-in CAD Previewer supporting:
 * - .DWG: AutoCAD version identification + extracted embedded BMP/PNG drawing preview with zoom/pan & background toggle
 * - .DXF: Real-time 2D vector Canvas renderer with pinch-to-zoom, pan, and blueprint/paper mode toggle
 */
@Composable
fun CadFilePreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    if (FileFormatting.isDxfFile(file.name)) {
        DxfVectorPreview(file = file, repository = repository, onOpenExternal = onOpenExternal)
    } else {
        DwgFilePreview(file = file, repository = repository, onOpenExternal = onOpenExternal)
    }
}

@Composable
private fun DwgFilePreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    var inspection by remember(file.id) { mutableStateOf<DwgInspection?>(null) }
    var darkCanvas by remember(file.id) { mutableStateOf(true) }
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1.02f) offset + panChange else Offset.Zero
    }

    LaunchedEffect(file.id) {
        inspection = repository.inspectDwgFile(file)
    }

    val loaded = inspection
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Engineering metadata header card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.9.dp, folioColors.hairline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CadTealSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Architecture, null, tint = CadTeal, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${loaded.versionLabel} (${loaded.versionCode})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (loaded.previewBitmap != null) {
                            "已解析内嵌图纸预览 (${loaded.previewFormat}) · 双击或双指缩放"
                        } else {
                            "该 DWG 未包含内嵌缩略图，可调用外部 CAD 看图查看完整矢量"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (loaded.previewBitmap != null) {
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            darkCanvas = !darkCanvas
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = folioColors.surfaceSubtle,
                        border = BorderStroke(0.75.dp, folioColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Contrast, "切换底色", tint = CadTeal, modifier = Modifier.size(14.dp))
                            Text(
                                text = if (darkCanvas) "暗底" else "白底",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        val bmp = loaded.previewBitmap
        if (bmp != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = if (darkCanvas) Color(0xFF131922) else Color.White,
                border = BorderStroke(1.dp, folioColors.hairline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(file.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.1f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.6f
                                    }
                                }
                            )
                        }
                        .then(if (scale > 1.02f) Modifier.transformable(transformState) else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "${file.name} DWG 预览图",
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
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, folioColors.hairline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Architecture,
                        contentDescription = null,
                        tint = CadTeal.copy(alpha = 0.7f),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "未在此 DWG 文件中检测到内嵌预览图",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "部分 DWG 导出时关闭了预览缩略图选项；如需查看完整图层、标注和尺寸，建议使用已安装的 CAD 看图王或 AutoCAD 打开，或导出为 DXF 格式即可直接内置矢量渲染。",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = folioColors.inkMuted
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("用 CAD 看图软件打开")
                    }
                }
            }
        }
    }
}

@Composable
private fun DxfVectorPreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    var drawing by remember(file.id) { mutableStateOf<DxfDrawing?>(null) }
    var loadedDone by remember(file.id) { mutableStateOf(false) }
    var blueprintDark by remember(file.id) { mutableStateOf(true) }
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(file.id) { mutableStateOf(Offset.Zero) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(0.6f, 12f)
        scale = nextScale
        panOffset += panChange
    }

    LaunchedEffect(file.id) {
        drawing = repository.parseDxfFile(file)
        loadedDone = true
    }

    if (!loadedDone) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    val dxf = drawing
    if (dxf == null || dxf.entities.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(folioColors.surfaceSubtle)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.Architecture, null, tint = CadTeal, modifier = Modifier.size(40.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text("未能解析 DXF 矢量图元", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(onClick = onOpenExternal) {
                Text("用其他应用打开")
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Layers, null, tint = CadTeal, modifier = Modifier.size(16.dp))
                Text(
                    text = "DXF 矢量直览 · ${dxf.entities.size} 图元 · ${dxf.layers.size.coerceAtLeast(1)} 图层",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = CadTeal
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scale = 1f
                        panOffset = Offset.Zero
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, folioColors.hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, "重置视图", tint = folioColors.inkMuted, modifier = Modifier.size(13.dp))
                        Text("重置", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        blueprintDark = !blueprintDark
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, folioColors.hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Contrast, "切换图纸底色", tint = CadTeal, modifier = Modifier.size(13.dp))
                        Text(if (blueprintDark) "蓝图" else "白纸", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(16.dp),
            color = if (blueprintDark) Color(0xFF0E1622) else Color.White,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(file.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                scale = 1f
                                panOffset = Offset.Zero
                            }
                        )
                    }
                    .transformable(transformState)
                    .testTag("dxf_vector_canvas")
            ) {
                val pad = 32f
                val drawW = (size.width - pad * 2f).coerceAtLeast(1f)
                val drawH = (size.height - pad * 2f).coerceAtLeast(1f)
                val worldW = (dxf.maxX - dxf.minX).coerceAtLeast(0.001f)
                val worldH = (dxf.maxY - dxf.minY).coerceAtLeast(0.001f)
                val baseScale = min(drawW / worldW, drawH / worldH)
                val effectiveScale = baseScale * scale
                val cx = size.width / 2f + panOffset.x
                val cy = size.height / 2f + panOffset.y
                val worldMidX = (dxf.minX + dxf.maxX) / 2f
                val worldMidY = (dxf.minY + dxf.maxY) / 2f

                fun toScreen(wx: Float, wy: Float): Offset {
                    val sx = cx + (wx - worldMidX) * effectiveScale
                    val sy = cy - (wy - worldMidY) * effectiveScale // CAD Y points up
                    return Offset(sx, sy)
                }

                // Subtle drafting grid
                val gridColor = if (blueprintDark) Color(0x18FFFFFF) else Color(0x14000000)
                val step = 48f
                var gx = step
                while (gx < size.width) {
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 0.7f)
                    gx += step
                }
                var gy = step
                while (gy < size.height) {
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 0.7f)
                    gy += step
                }

                val strokeWidth = 1.6f
                for (entity in dxf.entities) {
                    val col = aciColor(entity.colorIndex, blueprintDark)
                    when (entity) {
                        is DxfEntity.Line -> {
                            drawLine(
                                color = col,
                                start = toScreen(entity.x1, entity.y1),
                                end = toScreen(entity.x2, entity.y2),
                                strokeWidth = strokeWidth
                            )
                        }
                        is DxfEntity.Polyline -> {
                            if (entity.points.size >= 2) {
                                val path = Path()
                                val p0 = toScreen(entity.points[0].first, entity.points[0].second)
                                path.moveTo(p0.x, p0.y)
                                for (i in 1 until entity.points.size) {
                                    val pt = toScreen(entity.points[i].first, entity.points[i].second)
                                    path.lineTo(pt.x, pt.y)
                                }
                                if (entity.closed) path.close()
                                drawPath(path = path, color = col, style = Stroke(width = strokeWidth))
                            }
                        }
                        is DxfEntity.Circle -> {
                            drawCircle(
                                color = col,
                                radius = (entity.radius * effectiveScale).coerceAtLeast(1f),
                                center = toScreen(entity.cx, entity.cy),
                                style = Stroke(width = strokeWidth)
                            )
                        }
                        is DxfEntity.Arc -> {
                            val center = toScreen(entity.cx, entity.cy)
                            val r = (entity.radius * effectiveScale).coerceAtLeast(1f)
                            var sweep = entity.endAngleDeg - entity.startAngleDeg
                            if (sweep <= 0f) sweep += 360f
                            // Flip angles because screen Y points downward
                            drawArc(
                                color = col,
                                startAngle = -entity.startAngleDeg,
                                sweepAngle = -sweep,
                                useCenter = false,
                                topLeft = Offset(center.x - r, center.y - r),
                                size = Size(r * 2f, r * 2f),
                                style = Stroke(width = strokeWidth)
                            )
                        }
                        is DxfEntity.TextLabel -> {
                            val pt = toScreen(entity.x, entity.y)
                            drawCircle(color = col.copy(alpha = 0.6f), radius = 2.5f, center = pt)
                        }
                    }
                }
            }
        }
    }
}

private fun aciColor(index: Int, darkBg: Boolean): Color {
    return when (index) {
        1 -> Color(0xFFFF595E)
        2 -> if (darkBg) Color(0xFFFFD166) else Color(0xFFC58B00)
        3 -> if (darkBg) Color(0xFF4ADE80) else Color(0xFF15803D)
        4 -> if (darkBg) Color(0xFF38BDF8) else Color(0xFF0369A1)
        5 -> if (darkBg) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
        6 -> if (darkBg) Color(0xFFE879F9) else Color(0xFFA21CAF)
        else -> if (darkBg) Color(0xFFE8EEF8) else Color(0xFF1F2937)
    }
}
