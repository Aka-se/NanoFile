package com.example.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileRepository
import com.example.data.PptxLayoutDocument
import com.example.data.SlideElement
import com.example.data.SlideLayoutPage
import com.example.data.SlideTextParagraph
import com.example.model.FileNode
import com.example.ui.theme.LocalFolioColors

/**
 * PDF-style, read-only page-by-page Presentation viewer.
 * Preserves each slide's real aspect ratio, background, shapes, images, tables, connectors,
 * and proportional typography inside clean white/themed page sheets identical to PdfFilePreview.
 * Tapping any slide opens a smooth pinch-to-zoom single-page inspection view.
 */
@Composable
fun PptxPageViewer(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    var doc by remember(file.id) { mutableStateOf<PptxLayoutDocument?>(null) }
    var zoomedSlideIndex by remember(file.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(file.id) {
        doc = repository.parsePresentationLayout(file)
    }

    val loaded = doc
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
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
                    .background(Color(0xFFFFF0EC)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Slideshow, null, tint = Color(0xFFD04A2B), modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (loaded.isLegacyBinary) "旧版二进制 .ppt 暂无法还原页面布局" else "未解析到幻灯片页面",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "可使用手机上的 WPS / PowerPoint 查看完整页面",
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

    val slidesListState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        // Pure PDF-style vertical stream of exact-aspect-ratio slide page sheets
        LazyColumn(
            state = slidesListState,
            modifier = Modifier
                .fillMaxSize()
                .background(folioColors.surfaceSubtle)
                .testTag("pptx_slides_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(
                items = loaded.slides,
                key = { _, slide -> "slide_page_${slide.index}" }
            ) { idx, slide ->
                SlidePdfStylePageCard(
                    file = file,
                    doc = loaded,
                    slide = slide,
                    totalPages = loaded.slides.size,
                    repository = repository,
                    onTapZoom = { zoomedSlideIndex = idx }
                )
            }
        }

        VerticalPageScrubber(
            listState = slidesListState,
            totalPages = loaded.slides.size,
            modifier = Modifier.align(Alignment.CenterEnd)
        )

        // Optional pinch-to-zoom full-page slide inspection overlay
        val activeZoomIdx = zoomedSlideIndex
        if (activeZoomIdx != null && activeZoomIdx in loaded.slides.indices) {
            BackHandler { zoomedSlideIndex = null }
            ZoomableSlideModal(
                file = file,
                doc = loaded,
                initialIndex = activeZoomIdx,
                repository = repository,
                onDismiss = { zoomedSlideIndex = null }
            )
        }
    }
}

@Composable
private fun SlidePdfStylePageCard(
    file: FileNode,
    doc: PptxLayoutDocument,
    slide: SlideLayoutPage,
    totalPages: Int,
    repository: FileRepository,
    onTapZoom: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    var showNotes by remember(file.id, slide.index) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(3.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onTapZoom),
            shape = RoundedCornerShape(12.dp),
            color = slide.backgroundColorArgb?.let { Color(it) } ?: Color.White,
            border = BorderStroke(0.75.dp, folioColors.hairline)
        ) {
            SlidePageCanvas(
                file = file,
                doc = doc,
                slide = slide,
                repository = repository,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(doc.aspectRatio)
            )
        }

        // Identical quiet page-number footer to PdfRenderedPageCard (+ subtle notes toggle if present)
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "第 ${slide.index} / $totalPages 页",
                style = MaterialTheme.typography.labelSmall,
                color = folioColors.inkMuted,
                modifier = Modifier.align(Alignment.Center)
            )

            if (!slide.notes.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showNotes = !showNotes }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notes,
                        contentDescription = "演讲备注",
                        tint = folioColors.inkMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = if (showNotes) "收起备注" else "备注",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = folioColors.inkMuted
                    )
                }
            }
        }

        AnimatedVisibility(visible = showNotes && !slide.notes.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, folioColors.hairline)
            ) {
                Text(
                    text = slide.notes.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

/**
 * Exact-coordinate proportional slide canvas that preserves original PPTX layout geometry.
 */
@Composable
private fun SlidePageCanvas(
    file: FileNode,
    doc: PptxLayoutDocument,
    slide: SlideLayoutPage,
    repository: FileRepository,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideBgColor = slide.backgroundColorArgb?.let { Color(it) } ?: Color.White
    val isSlideDark = slideBgColor.luminance() < 0.35f

    var bgBitmap by remember(file.id, slide.backgroundImageEntry) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.id, slide.backgroundImageEntry) {
        val entry = slide.backgroundImageEntry
        if (!entry.isNullOrBlank()) {
            bgBitmap = repository.loadEmbeddedOfficeImage(file, entry)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .background(slideBgColor)
            .clip(RoundedCornerShape(0.dp))
    ) {
        val canvasWidthDp = maxWidth
        val canvasHeightDp = maxHeight
        val canvasWidthPx = with(density) { canvasWidthDp.toPx() }.coerceAtLeast(1f)
        // Exact points-to-pixels ratio so every font, stroke, and padding scales with the slide width
        val pxPerPt = canvasWidthPx / doc.slideWidthPt.coerceAtLeast(1f)
        val spDivisor = (density.density * density.fontScale).coerceAtLeast(0.5f)
        fun ptToSp(pt: Float): Float = ((pt * pxPerPt) / spDivisor).coerceIn(4.5f, 64f)

        // 1. Optional slide / layout / master background image
        bgBitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2. Render every slide element in exact z-order & proportional bounds
        slide.elements.forEachIndexed { idx, element ->
            val leftDp = canvasWidthDp * element.x
            val topDp = canvasHeightDp * element.y
            val elWidthDp = (canvasWidthDp * element.w).coerceAtLeast(2.dp)
            val elHeightDp = (canvasHeightDp * element.h).coerceAtLeast(2.dp)

            when (element) {
                is SlideElement.Picture -> {
                    SlidePictureBox(
                        file = file,
                        entryPath = element.zipEntryPath,
                        repository = repository,
                        modifier = Modifier
                            .offset(x = leftDp, y = topDp)
                            .size(width = elWidthDp, height = elHeightDp)
                            .rotate(element.rotationDeg)
                    )
                }

                is SlideElement.Connector -> {
                    val strokePx = (element.strokeWidthPt * pxPerPt).coerceIn(1f, 8f)
                    Canvas(
                        modifier = Modifier
                            .offset(x = leftDp, y = topDp)
                            .size(width = elWidthDp, height = elHeightDp)
                    ) {
                        val startX = if (element.flipH) size.width else 0f
                        val endX = if (element.flipH) 0f else size.width
                        val startY = if (element.flipV) size.height else 0f
                        val endY = if (element.flipV) 0f else size.height
                        drawLine(
                            color = Color(element.strokeColorArgb),
                            start = Offset(startX, startY),
                            end = Offset(endX, endY),
                            strokeWidth = strokePx
                        )
                    }
                }

                is SlideElement.Table -> {
                    SlideTableBox(
                        table = element,
                        ptToSp = ::ptToSp,
                        modifier = Modifier
                            .offset(x = leftDp, y = topDp)
                            .size(width = elWidthDp, height = elHeightDp)
                    )
                }

                is SlideElement.Shape -> {
                    val shapeFill = element.fillColorArgb?.let { Color(it) }
                    val shapeStroke = element.strokeColorArgb?.let { Color(it) }
                    val effectiveDarkBg = when {
                        shapeFill != null && shapeFill.alpha > 0.55f -> shapeFill.luminance() < 0.35f
                        else -> isSlideDark
                    }
                    val defaultInk = if (effectiveDarkBg) Color(0xFFF8FAFC) else Color(0xFF1A202C)
                    val strokePx = (element.strokeWidthPt * pxPerPt).coerceIn(0.8f, 8f)
                    val padHDp = (4f * pxPerPt / density.density).dp.coerceIn(1.5.dp, 8.dp)
                    val padVDp = (2.5f * pxPerPt / density.density).dp.coerceIn(1.dp, 6.dp)

                    Box(
                        modifier = Modifier
                            .offset(x = leftDp, y = topDp)
                            .size(width = elWidthDp, height = elHeightDp)
                            .rotate(element.rotationDeg)
                    ) {
                        // Shape fill & vector geometry outline
                        if (shapeFill != null || shapeStroke != null) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawPresetShape(
                                    preset = element.presetGeom,
                                    fill = shapeFill,
                                    stroke = shapeStroke,
                                    strokeWidthPx = strokePx
                                )
                            }
                        }

                        // Rich styled paragraphs anchored cleanly inside the shape box
                        if (element.paragraphs.isNotEmpty()) {
                            val verticalArrangement = when (element.verticalAlign) {
                                "ctr" -> Arrangement.Center
                                "b" -> Arrangement.Bottom
                                else -> Arrangement.Top
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = padHDp, vertical = padVDp),
                                verticalArrangement = verticalArrangement
                            ) {
                                var autoNumCounter = 1
                                element.paragraphs.forEach { para ->
                                    val prefix = when {
                                        para.autoNumbered -> "${autoNumCounter++}. "
                                        !para.bulletChar.isNullOrBlank() -> "${para.bulletChar} "
                                        else -> ""
                                    }
                                    val paraAlign = when (para.align) {
                                        "ctr" -> TextAlign.Center
                                        "r" -> TextAlign.End
                                        "just" -> TextAlign.Justify
                                        else -> TextAlign.Start
                                    }
                                    val basePt = para.runs.firstNotNullOfOrNull { it.fontSizePt }
                                        ?: element.defaultFontSizePt
                                    val baseSp = ptToSp(basePt)
                                    val indentDp = ((para.level * 12f) * pxPerPt / density.density).dp

                                    val annotated = buildAnnotatedString {
                                        if (prefix.isNotEmpty()) {
                                            withStyle(
                                                SpanStyle(
                                                    fontSize = baseSp.sp,
                                                    color = para.runs.firstOrNull()?.colorArgb?.let { Color(it) } ?: defaultInk,
                                                    fontWeight = if (element.isPlaceholderTitle) FontWeight.Bold else FontWeight.Normal
                                                )
                                            ) {
                                                append(prefix)
                                            }
                                        }
                                        para.runs.forEach { run ->
                                            val runPt = run.fontSizePt ?: element.defaultFontSizePt
                                            val runColor = run.colorArgb?.let { Color(it) } ?: defaultInk
                                            withStyle(
                                                SpanStyle(
                                                    fontSize = ptToSp(runPt).sp,
                                                    fontWeight = if (run.bold || element.isPlaceholderTitle) FontWeight.Bold else FontWeight.Normal,
                                                    fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                                    textDecoration = if (run.underline) TextDecoration.Underline else TextDecoration.None,
                                                    color = runColor
                                                )
                                            ) {
                                                append(run.text)
                                            }
                                        }
                                    }

                                    Text(
                                        text = annotated,
                                        textAlign = paraAlign,
                                        lineHeight = (baseSp * 1.24f).sp,
                                        overflow = TextOverflow.Clip,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = indentDp, bottom = (1.5f * pxPerPt / density.density).dp)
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

@Composable
private fun SlidePictureBox(
    file: FileNode,
    entryPath: String,
    repository: FileRepository,
    modifier: Modifier = Modifier
) {
    var bmp by remember(file.id, entryPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.id, entryPath) {
        bmp = repository.loadEmbeddedOfficeImage(file, entryPath)
    }
    Box(modifier = modifier) {
        bmp?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun SlideTableBox(
    table: SlideElement.Table,
    ptToSp: (Float) -> Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .border(0.6.dp, Color(0xFFCBD5E1))
            .background(Color.White)
    ) {
        val rowCount = table.rows.size.coerceAtLeast(1)
        table.rows.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f / rowCount)
            ) {
                val colCount = table.colWeights.size.coerceAtLeast(row.size).coerceAtLeast(1)
                for (cIdx in 0 until colCount) {
                    val cell = row.getOrNull(cIdx)
                    val weight = table.colWeights.getOrNull(cIdx) ?: (1f / colCount)
                    val fill = cell?.fillColorArgb?.let { Color(it) }
                        ?: if (rIdx == 0) Color(0xFFEFF3F8) else Color.White
                    val isDarkCell = fill.luminance() < 0.35f
                    val ink = cell?.textColorArgb?.let { Color(it) }
                        ?: if (isDarkCell) Color.White else Color(0xFF1F2937)
                    val fontSp = ptToSp(cell?.fontSizePt ?: 11f)
                    val align = when (cell?.align) {
                        "ctr" -> TextAlign.Center
                        "r" -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .fillMaxHeight()
                            .background(fill)
                            .border(0.4.dp, Color(0xFFD5DCE6))
                            .padding(horizontal = 2.dp, vertical = 1.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (!cell?.text.isNullOrBlank()) {
                            Text(
                                text = cell!!.text,
                                fontSize = fontSp.sp,
                                lineHeight = (fontSp * 1.15f).sp,
                                fontWeight = if (cell.bold || rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = ink,
                                textAlign = align,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPresetShape(
    preset: String,
    fill: Color?,
    stroke: Color?,
    strokeWidthPx: Float
) {
    when (preset) {
        "ellipse" -> {
            if (fill != null) drawOval(color = fill, size = size)
            if (stroke != null) drawOval(color = stroke, size = size, style = Stroke(width = strokeWidthPx))
        }
        "roundRect", "snip1Rect", "snip2SameRect", "round1Rect", "round2SameRect" -> {
            val r = (minOf(size.width, size.height) * 0.14f).coerceIn(2f, 24f)
            if (fill != null) drawRoundRect(color = fill, size = size, cornerRadius = CornerRadius(r, r))
            if (stroke != null) drawRoundRect(color = stroke, size = size, cornerRadius = CornerRadius(r, r), style = Stroke(width = strokeWidthPx))
        }
        "line" -> {
            val c = stroke ?: fill ?: return
            drawLine(color = c, start = Offset(0f, size.height / 2f), end = Offset(size.width, size.height / 2f), strokeWidth = strokeWidthPx.coerceAtLeast(1.2f))
        }
        "triangle" -> {
            val path = Path().apply {
                moveTo(size.width / 2f, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            if (fill != null) drawPath(path, color = fill)
            if (stroke != null) drawPath(path, color = stroke, style = Stroke(width = strokeWidthPx))
        }
        "rightArrow" -> {
            val headW = size.width * 0.34f
            val shaftTop = size.height * 0.25f
            val shaftBot = size.height * 0.75f
            val path = Path().apply {
                moveTo(0f, shaftTop)
                lineTo(size.width - headW, shaftTop)
                lineTo(size.width - headW, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(size.width - headW, size.height)
                lineTo(size.width - headW, shaftBot)
                lineTo(0f, shaftBot)
                close()
            }
            if (fill != null) drawPath(path, color = fill)
            if (stroke != null) drawPath(path, color = stroke, style = Stroke(width = strokeWidthPx))
        }
        "leftArrow" -> {
            val headW = size.width * 0.34f
            val shaftTop = size.height * 0.25f
            val shaftBot = size.height * 0.75f
            val path = Path().apply {
                moveTo(size.width, shaftTop)
                lineTo(headW, shaftTop)
                lineTo(headW, 0f)
                lineTo(0f, size.height / 2f)
                lineTo(headW, size.height)
                lineTo(headW, shaftBot)
                lineTo(size.width, shaftBot)
                close()
            }
            if (fill != null) drawPath(path, color = fill)
            if (stroke != null) drawPath(path, color = stroke, style = Stroke(width = strokeWidthPx))
        }
        else -> {
            if (fill != null) drawRect(color = fill, size = size)
            if (stroke != null) drawRect(color = stroke, size = size, style = Stroke(width = strokeWidthPx))
        }
    }
}

/**
 * Full-area pinch-to-zoom & double-tap zoom lightbox for inspecting fine details on any PPT slide.
 */
@Composable
private fun ZoomableSlideModal(
    file: FileNode,
    doc: PptxLayoutDocument,
    initialIndex: Int,
    repository: FileRepository,
    onDismiss: () -> Unit
) {
    var currentIndex by remember(file.id, initialIndex) { mutableIntStateOf(initialIndex) }
    var scale by remember(currentIndex) { mutableFloatStateOf(1f) }
    var offset by remember(currentIndex) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4.5f)
        scale = nextScale
        offset = if (nextScale > 1.02f) offset + panChange else Offset.Zero
    }
    val slide = doc.slides[currentIndex.coerceIn(0, doc.slides.lastIndex)]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB10141C))
            .pointerInput(currentIndex) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.15f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    }
                )
            }
            .transformable(transformState)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 56.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    ),
                shape = RoundedCornerShape(8.dp),
                color = slide.backgroundColorArgb?.let { Color(it) } ?: Color.White
            ) {
                SlidePageCanvas(
                    file = file,
                    doc = doc,
                    slide = slide,
                    repository = repository,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(doc.aspectRatio)
                )
            }
        }

        // Top-right close button (48dp touch target via IconButton)
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .testTag("ppt_zoom_close")
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭单页放大视图", tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }

        // Bottom subtle page switcher pill
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            shape = RoundedCornerShape(22.dp),
            color = Color.White.copy(alpha = 0.15f),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (currentIndex > 0) currentIndex-- },
                    enabled = currentIndex > 0
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "上一页",
                        tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }
                Text(
                    text = "第 ${slide.index} / ${doc.slides.size} 页 · 双指缩放",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(
                    onClick = { if (currentIndex < doc.slides.lastIndex) currentIndex++ },
                    enabled = currentIndex < doc.slides.lastIndex
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "下一页",
                        tint = if (currentIndex < doc.slides.lastIndex) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }
            }
        }
    }
}
