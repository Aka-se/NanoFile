package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.ThumbnailCache
import com.example.model.FileCategory
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.model.FolderPeekItem
import com.example.model.FolioColorTag
import com.example.ui.theme.FolioPdfSoft
import com.example.ui.theme.FolioPdfTint
import com.example.ui.theme.FolioTableSoft
import com.example.ui.theme.FolioTableTint
import com.example.ui.theme.FolioTextSoft
import com.example.ui.theme.FolioTextTint
import com.example.ui.theme.LocalFolioColors
import java.io.File
import java.util.Locale

private fun buildFolderPocketPath(
    size: Size,
    topOffsetPx: Float,
    cornerRadiusPx: Float,
    tabDropPx: Float,
    insetPx: Float = 0f
): Path {
    val left = insetPx
    val right = size.width - insetPx
    val top = topOffsetPx + insetPx
    val bottom = size.height - insetPx
    val r = (cornerRadiusPx - insetPx).coerceAtLeast(4f)
    val w = right - left
    val tabW = left + w * 0.44f
    val shoulderY = top + tabDropPx

    return Path().apply {
        moveTo(left, top + r)
        quadraticTo(left, top, left + r, top)
        lineTo(tabW - r * 0.65f, top)
        cubicTo(
            tabW + r * 0.25f, top,
            tabW + r * 0.35f, shoulderY,
            tabW + r * 1.25f, shoulderY
        )
        lineTo(right - r, shoulderY)
        quadraticTo(right, shoulderY, right, shoulderY + r)
        lineTo(right, bottom - r)
        quadraticTo(right, bottom, right - r, bottom)
        lineTo(left + r, bottom)
        quadraticTo(left, bottom, left, bottom - r)
        close()
    }
}

/**
 * High-performance 120Hz macOS-minimalist frosted glass folder card.
 * Renders each peek preview ONCE (no double image loading or heavy per-frame RenderEffect blur),
 * layered behind a crisp translucent frosted-acrylic glass pocket with studio drop shadow
 * and luminous beveled specular rims.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FrostedFolderCard(
    folder: FileNode,
    isPinned: Boolean,
    isHighlighted: Boolean = false,
    colorTag: FolioColorTag? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val summary = folder.folderSummary
    val peeks = summary?.peekItems.orEmpty()

    val totalPocketBoxHeight = 104.dp
    val pocketTopOffset = 36.dp
    val pocketCornerRadius = 14.dp
    val pocketTabDrop = 11.dp
    val hasPhotoPeek = peeks.any {
        it.category == FileCategory.IMAGE ||
            (it.category == FileCategory.MEDIA && FileFormatting.isVideoFile(it.name))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("folder_card_${folder.name}")
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(18.dp),
        color = when {
            isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
            isPinned -> Color(0xFFF6F7FA)
            else -> Color.White
        },
        border = BorderStroke(
            width = if (isHighlighted) 1.2.dp else 0.8.dp,
            color = when {
                isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                isPinned -> folioColors.hairline
                else -> folioColors.hairline.copy(alpha = 0.7f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(totalPocketBoxHeight),
                contentAlignment = Alignment.BottomCenter
            ) {
                // Single-pass back folder plate + 3 fanned content previews (zero duplication!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.90f)
                        .height(78.dp)
                        .padding(bottom = 4.dp)
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFFD6DEE9), folioColors.folderBack)
                            )
                        )
                )

                if (peeks.isNotEmpty()) {
                    val leftPeek = peeks.getOrNull(1)
                    val centerPeek = peeks.getOrNull(0)
                    val rightPeek = peeks.getOrNull(2)

                    if (leftPeek != null) {
                        PeekMiniCard(
                            item = leftPeek,
                            modifier = Modifier
                                .size(width = 52.dp, height = 74.dp)
                                .align(Alignment.TopCenter)
                                .offset(x = (-28).dp, y = 8.dp)
                                .rotate(-9f)
                        )
                    }
                    if (rightPeek != null) {
                        PeekMiniCard(
                            item = rightPeek,
                            modifier = Modifier
                                .size(width = 52.dp, height = 74.dp)
                                .align(Alignment.TopCenter)
                                .offset(x = 28.dp, y = 10.dp)
                                .rotate(9f)
                        )
                    }
                    if (centerPeek != null) {
                        PeekMiniCard(
                            item = centerPeek,
                            modifier = Modifier
                                .size(width = 64.dp, height = 84.dp)
                                .align(Alignment.TopCenter)
                                .offset(y = 2.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 58.dp, height = 68.dp)
                            .align(Alignment.TopCenter)
                            .offset(y = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF3F6FA))
                            .border(1.dp, Color(0xFFD9E0EB), RoundedCornerShape(8.dp))
                    )
                }

                // Zero-allocation cached frosted-acrylic glass pocket + diffused drop shadow
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 2.dp)
                        .drawWithCache {
                            val topPx = pocketTopOffset.toPx()
                            val rPx = pocketCornerRadius.toPx()
                            val dropPx = pocketTabDrop.toPx()
                            val fullPath = buildFolderPocketPath(size, topPx, rPx, dropPx)
                            val innerPath = buildFolderPocketPath(size, topPx, rPx, dropPx, insetPx = 1.1.dp.toPx())
                            val shadowFarDy = 5.dp.toPx()
                            val shadowNearDy = 2.5.dp.toPx()
                            val innerStroke = Stroke(width = 1.25.dp.toPx())
                            val outerStroke = Stroke(width = 1.dp.toPx())
                            val washBrush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color(0xB8FFFFFF),
                                    0.26f to Color(0x75EDF2F9),
                                    0.62f to Color(0x9AE4EBF5),
                                    0.86f to Color(0xDCF7F9FC),
                                    1.00f to Color(0xF5FFFFFF)
                                ),
                                startY = topPx,
                                endY = size.height
                            )
                            val specularBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.52f),
                                    Color.Transparent,
                                    Color(0x2899ACC9),
                                    Color.White.copy(alpha = 0.34f)
                                ),
                                start = Offset(0f, topPx),
                                end = Offset(size.width, size.height)
                            )

                            onDrawBehind {
                                translate(top = shadowFarDy) {
                                    drawPath(fullPath, color = Color(0x0D141C2B))
                                }
                                translate(top = shadowNearDy) {
                                    drawPath(fullPath, color = Color(0x16141C2B))
                                }
                                drawPath(path = fullPath, brush = washBrush)
                                drawPath(path = fullPath, brush = specularBrush)
                                drawPath(
                                    path = innerPath,
                                    color = Color.White.copy(alpha = 0.90f),
                                    style = innerStroke
                                )
                                drawPath(
                                    path = fullPath,
                                    color = Color(0xFFB5C0D2).copy(alpha = 0.72f),
                                    style = outerStroke
                                )
                            }
                        }
                ) {

                    // Folder category tag inside top-left glass tab
                    Text(
                        text = summary?.categoryTag ?: "目录",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.4.sp
                        ),
                        color = Color(0xFF4F596A),
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 12.dp, top = pocketTopOffset + 5.dp)
                    )

                    if (isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "已置顶",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 11.dp, bottom = 10.dp)
                                .size(13.dp)
                        )
                    }

                    val useDarkBadge = isPinned || isHighlighted || hasPhotoPeek
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 9.dp, bottom = 8.dp)
                            .size(25.dp),
                        shape = CircleShape,
                        color = if (useDarkBadge) Color(0xFF1D222C) else Color.White.copy(alpha = 0.90f),
                        border = if (useDarkBadge) {
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
                        } else {
                            BorderStroke(0.9.dp, Color(0xFFD0D7E2))
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.NorthEast,
                                contentDescription = null,
                                tint = if (useDarkBadge) Color.White else Color(0xFF47505E),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (colorTag != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(colorTag.colorArgb))
                    )
                }
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = summary?.breakdownText() ?: "目录",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = folioColors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Miniature real preview card peeking out from inside a frosted folder pocket.
 * Every format renders either a real visual thumbnail/frame OR a crisp badge + readable filename + real content snippet.
 */
@Composable
fun PeekMiniCard(
    item: FolderPeekItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(9.dp)
    val shortName = remember(item.name) {
        if (item.isSubfolder) item.name
        else item.name.substringBeforeLast('.').ifBlank { item.name }
    }
    val ext = remember(item.name) {
        item.name.substringAfterLast('.', "").uppercase(Locale.ROOT)
    }

    Surface(
        modifier = modifier
            .shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f)),
        shape = shape,
        color = Color.White,
        border = BorderStroke(1.6.dp, Color.White)
    ) {
        if (item.isSubfolder) {
            MiniSubfolderSheet(folderName = shortName)
            return@Surface
        }

        when (item.category) {
            FileCategory.IMAGE -> {
                val isGif = FileFormatting.isGifFile(item.name)
                val isSvg = FileFormatting.isSvgFile(item.name)
                if (isSvg) {
                    MiniDocSheetPlaceholder(
                        badge = "SVG",
                        badgeColor = Color(0xFF7B42D6),
                        badgeBg = Color(0xFFF3ECFF),
                        fileName = shortName,
                        snippet = item.snippet ?: "矢量图形"
                    )
                } else if (isGif) {
                    var gifBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(item.id) {
                        gifBmp = ThumbnailCache.loadImageFrameBitmap(
                            context = context,
                            localPath = item.localPath,
                            contentUri = item.contentUri,
                            targetWidthPx = 180
                        )
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (gifBmp != null) {
                            Image(
                                bitmap = gifBmp!!.asImageBitmap(),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            MiniDocSheetPlaceholder(
                                badge = "GIF",
                                badgeColor = Color(0xFF0E7A78),
                                badgeBg = Color(0xFFE9F7F6),
                                fileName = shortName,
                                snippet = "动图"
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xB8141820))
                                .padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                        ) {
                            Text(
                                text = "GIF",
                                fontSize = 6.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    var coilFailed by remember(item.id) { mutableStateOf(false) }
                    var fallbackBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(item.id, coilFailed) {
                        if (coilFailed) {
                            fallbackBmp = ThumbnailCache.loadImageFrameBitmap(
                                context = context,
                                localPath = item.localPath,
                                contentUri = item.contentUri,
                                targetWidthPx = 180
                            )
                        }
                    }
                    if (!coilFailed) {
                        val request = remember(item.id) {
                            ImageRequest.Builder(context)
                                .data(item.localPath?.let { File(it) } ?: item.contentUri)
                                .size(180)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            onError = { coilFailed = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (fallbackBmp != null) {
                        Image(
                            bitmap = fallbackBmp!!.asImageBitmap(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        MiniDocSheetPlaceholder(
                            badge = ext.ifBlank { "IMG" }.take(4),
                            badgeColor = Color(0xFF2E6CE6),
                            badgeBg = Color(0xFFECF2FF),
                            fileName = shortName,
                            snippet = if (item.sizeBytes > 0L) FileFormatting.formatSize(item.sizeBytes) else null
                        )
                    }
                }
            }
            FileCategory.MEDIA -> {
                val isVideo = FileFormatting.isVideoFile(item.name)
                if (isVideo) {
                    var videoBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(item.id) {
                        videoBmp = ThumbnailCache.loadVideoThumbnailBitmap(
                            context = context,
                            localPath = item.localPath,
                            contentUri = item.contentUri,
                            targetWidthPx = 180
                        )
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (videoBmp != null) {
                            Image(
                                bitmap = videoBmp!!.asImageBitmap(),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(3.dp)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xB8141820)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        } else {
                            MiniMediaSheet(
                                isVideo = true,
                                badge = ext.ifBlank { "MP4" }.take(4),
                                fileName = shortName,
                                sizeText = if (item.sizeBytes > 0L) FileFormatting.formatSize(item.sizeBytes) else null
                            )
                        }
                    }
                } else {
                    MiniMediaSheet(
                        isVideo = false,
                        badge = ext.ifBlank { "AUDIO" }.take(4),
                        fileName = shortName,
                        sizeText = if (item.sizeBytes > 0L) FileFormatting.formatSize(item.sizeBytes) else null
                    )
                }
            }
            FileCategory.PDF -> {
                var pdfBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(item.id) {
                    pdfBmp = ThumbnailCache.loadPdfPageBitmap(
                        context = context,
                        localPath = item.localPath,
                        contentUri = item.contentUri,
                        pageIndex = 0,
                        targetWidthPx = 160
                    )
                }
                if (pdfBmp != null) {
                    Image(
                        bitmap = pdfBmp!!.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    MiniDocSheetPlaceholder(
                        badge = "PDF",
                        badgeColor = FolioPdfTint,
                        badgeBg = FolioPdfSoft,
                        fileName = shortName,
                        topAccent = FolioPdfTint
                    )
                }
            }
            FileCategory.TABLE -> {
                MiniDocSheetPlaceholder(
                    badge = ext.ifBlank { "CSV" }.take(4),
                    badgeColor = FolioTableTint,
                    badgeBg = FolioTableSoft,
                    fileName = shortName,
                    isTable = true,
                    snippet = item.snippet,
                    topAccent = FolioTableTint
                )
            }
            FileCategory.OFFICE -> {
                val isPpt = FileFormatting.isPresentationFile(item.name)
                var officeBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(item.id) {
                    officeBmp = ThumbnailCache.loadOfficeThumbnailBitmap(
                        context = context,
                        localPath = item.localPath,
                        contentUri = item.contentUri,
                        targetWidthPx = 160
                    )
                }
                if (officeBmp != null) {
                    Image(
                        bitmap = officeBmp!!.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val accent = if (isPpt) Color(0xFFD04A2B) else Color(0xFF2358B8)
                    val soft = if (isPpt) Color(0xFFFFF0EC) else Color(0xFFEDF3FF)
                    MiniDocSheetPlaceholder(
                        badge = if (isPpt) "PPT" else "DOC",
                        badgeColor = accent,
                        badgeBg = soft,
                        fileName = shortName,
                        snippet = item.snippet,
                        topAccent = accent
                    )
                }
            }
            FileCategory.CAD -> {
                var dwgBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(item.id) {
                    if (FileFormatting.isDwgFile(item.name)) {
                        dwgBmp = ThumbnailCache.loadDwgThumbnailBitmap(
                            context = context,
                            localPath = item.localPath,
                            contentUri = item.contentUri,
                            targetWidthPx = 160
                        )
                    }
                }
                if (dwgBmp != null) {
                    Image(
                        bitmap = dwgBmp!!.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF15202B))
                            .padding(5.dp),
                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Architecture,
                                contentDescription = null,
                                tint = Color(0xFF5CE1D8),
                                modifier = Modifier.size(9.dp)
                            )
                            Text(
                                text = ext.ifBlank { "CAD" }.take(3),
                                fontSize = 6.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF5CE1D8)
                            )
                        }
                        Text(
                            text = shortName,
                            fontSize = 6.8.sp,
                            lineHeight = 8.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!item.snippet.isNullOrBlank()) {
                            Text(
                                text = item.snippet,
                                fontSize = 5.8.sp,
                                lineHeight = 7.2.sp,
                                color = Color(0xFFA7C4D6),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            FileCategory.ARCHIVE -> {
                val isApk = FileFormatting.isApkFile(item.name)
                MiniDocSheetPlaceholder(
                    badge = if (isApk) "APK" else ext.ifBlank { "ZIP" }.take(4),
                    badgeColor = if (isApk) Color(0xFF1F7A46) else Color(0xFFB56E18),
                    badgeBg = if (isApk) Color(0xFFEBF7EE) else Color(0xFFFFF3E0),
                    fileName = shortName,
                    snippet = item.snippet ?: if (item.sizeBytes > 0L) FileFormatting.formatSize(item.sizeBytes) else null,
                    topAccent = if (isApk) Color(0xFF289658) else Color(0xFFD98B26),
                    isArchive = !isApk
                )
            }
            FileCategory.EBOOK -> {
                MiniDocSheetPlaceholder(
                    badge = "EPUB",
                    badgeColor = Color(0xFF9A5B13),
                    badgeBg = Color(0xFFFFF4E5),
                    fileName = shortName,
                    snippet = item.snippet ?: "电子书",
                    topAccent = Color(0xFFBA731E)
                )
            }
            FileCategory.WEB -> {
                MiniDocSheetPlaceholder(
                    badge = ext.ifBlank { "HTML" }.take(4),
                    badgeColor = Color(0xFF0E7A78),
                    badgeBg = Color(0xFFE7F6F5),
                    fileName = shortName,
                    snippet = item.snippet,
                    topAccent = Color(0xFF0E7A78)
                )
            }
            FileCategory.TEXT -> {
                val (badgeFg, badgeBg, accent) = when (ext) {
                    "JSON" -> Triple(Color(0xFF4F46E5), Color(0xFFEEF0FF), Color(0xFF6366F1))
                    "MD", "MARKDOWN" -> Triple(Color(0xFF1D4ED8), Color(0xFFEBF2FF), Color(0xFF2563EB))
                    "XML", "YAML", "YML", "HTML", "CSS", "JS", "TS", "PY", "KT", "JAVA", "SQL" ->
                        Triple(Color(0xFF7C3AED), Color(0xFFF3EEFF), Color(0xFF8B5CF6))
                    else -> Triple(FolioTextTint, FolioTextSoft, FolioTextTint)
                }
                MiniDocSheetPlaceholder(
                    badge = ext.ifBlank { "TXT" }.take(4),
                    badgeColor = badgeFg,
                    badgeBg = badgeBg,
                    fileName = shortName,
                    snippet = item.snippet,
                    topAccent = accent
                )
            }
            else -> {
                val label = ext.ifBlank { "FILE" }.take(4)
                MiniDocSheetPlaceholder(
                    badge = label,
                    badgeColor = Color(0xFF4B5565),
                    badgeBg = Color(0xFFEEF1F6),
                    fileName = shortName,
                    snippet = item.snippet ?: if (item.sizeBytes > 0L) FileFormatting.formatSize(item.sizeBytes) else null,
                    topAccent = Color(0xFF8C97A8)
                )
            }
        }
    }
}

@Composable
private fun MiniSubfolderSheet(folderName: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF6F8FC))
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = Color(0xFF4F74D6),
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = "子目录",
                fontSize = 6.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF4F74D6)
            )
        }
        Text(
            text = folderName,
            fontSize = 7.sp,
            lineHeight = 8.8.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF1F2633),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniMediaSheet(
    isVideo: Boolean,
    badge: String,
    fileName: String,
    sizeText: String?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isVideo) Color(0xFF1E2235) else Color(0xFFF6F3FF))
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Rounded.PlayArrow else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (isVideo) Color(0xFFA7B4FF) else Color(0xFF6B4FE0),
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = badge,
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isVideo) Color(0xFFA7B4FF) else Color(0xFF6B4FE0)
            )
        }
        Text(
            text = fileName,
            fontSize = 6.8.sp,
            lineHeight = 8.2.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isVideo) Color.White else Color(0xFF231F36),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!sizeText.isNullOrBlank()) {
            Text(
                text = sizeText,
                fontSize = 5.8.sp,
                color = if (isVideo) Color(0xFFA9B2C8) else Color(0xFF7B7494),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniDocSheetPlaceholder(
    badge: String,
    badgeColor: Color,
    badgeBg: Color,
    fileName: String = "",
    isTable: Boolean = false,
    isArchive: Boolean = false,
    snippet: String? = null,
    topAccent: Color? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        if (topAccent != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(topAccent.copy(alpha = 0.82f))
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.5.dp)
            ) {
                if (isArchive) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(9.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(badgeBg)
                        .padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = badge,
                        fontSize = 6.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }
            }

            if (fileName.isNotBlank()) {
                Text(
                    text = fileName,
                    fontSize = 6.8.sp,
                    lineHeight = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A202C),
                    maxLines = if (snippet.isNullOrBlank() && !isTable) 3 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isTable) {
                if (!snippet.isNullOrBlank()) {
                    Text(
                        text = snippet,
                        fontSize = 5.8.sp,
                        lineHeight = 7.sp,
                        color = FolioTableTint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                repeat(3) { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(
                                        if (r == 0) FolioTableTint.copy(alpha = 0.25f)
                                        else Color(0xFFDCE2EB)
                                    )
                            )
                        }
                    }
                }
            } else if (!snippet.isNullOrBlank()) {
                Text(
                    text = snippet.replace(Regex("^#+\\s*", RegexOption.MULTILINE), "").trim(),
                    fontSize = 5.8.sp,
                    lineHeight = 7.4.sp,
                    color = Color(0xFF4A5568),
                    maxLines = 5,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

@Composable
fun MiniFolderPeekStrip(
    peeks: List<FolderPeekItem>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy((-8).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        peeks.take(3).forEachIndexed { idx, item ->
            PeekMiniCard(
                item = item,
                modifier = Modifier
                    .size(width = 26.dp, height = 30.dp)
                    .rotate(when (idx) { 0 -> -4f; 2 -> 4f; else -> 0f })
            )
        }
    }
}
