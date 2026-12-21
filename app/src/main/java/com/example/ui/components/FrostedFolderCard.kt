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
import androidx.compose.material.icons.rounded.NorthEast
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
import com.example.model.FileNode
import com.example.model.FolderPeekItem
import com.example.ui.theme.FolioPdfSoft
import com.example.ui.theme.FolioPdfTint
import com.example.ui.theme.FolioTableSoft
import com.example.ui.theme.FolioTableTint
import com.example.ui.theme.FolioTextSoft
import com.example.ui.theme.FolioTextTint
import com.example.ui.theme.LocalFolioColors
import java.io.File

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
    val hasPhotoPeek = peeks.any { it.category == FileCategory.IMAGE }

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

            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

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
 */
@Composable
fun PeekMiniCard(
    item: FolderPeekItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(9.dp)

    Surface(
        modifier = modifier
            .shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f)),
        shape = shape,
        color = Color.White,
        border = BorderStroke(1.6.dp, Color.White)
    ) {
        when (item.category) {
            FileCategory.IMAGE -> {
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
                    modifier = Modifier.fillMaxSize()
                )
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
                        badgeBg = FolioPdfSoft
                    )
                }
            }
            FileCategory.TABLE -> {
                val ext = item.name.substringAfterLast('.', "CSV").uppercase()
                MiniDocSheetPlaceholder(
                    badge = ext.take(4),
                    badgeColor = FolioTableTint,
                    badgeBg = FolioTableSoft,
                    isTable = true
                )
            }
            FileCategory.OFFICE -> {
                val isPpt = item.name.endsWith(".ppt", true) || item.name.endsWith(".pptx", true) || item.name.endsWith(".ppsx", true)
                MiniDocSheetPlaceholder(
                    badge = if (isPpt) "PPT" else "DOC",
                    badgeColor = if (isPpt) Color(0xFFD04A2B) else Color(0xFF2358B8),
                    badgeBg = if (isPpt) Color(0xFFFFF0EC) else Color(0xFFEDF3FF),
                    snippet = item.snippet
                )
            }
            FileCategory.CAD -> {
                var dwgBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(item.id) {
                    if (item.name.endsWith(".dwg", true)) {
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
                    MiniDocSheetPlaceholder(
                        badge = item.name.substringAfterLast('.', "CAD").uppercase().take(3),
                        badgeColor = Color(0xFF0E7A78),
                        badgeBg = Color(0xFFE9F7F6)
                    )
                }
            }
            else -> {
                val ext = item.name.substringAfterLast('.', "TXT").uppercase().take(4)
                MiniDocSheetPlaceholder(
                    badge = ext,
                    badgeColor = FolioTextTint,
                    badgeBg = FolioTextSoft,
                    snippet = item.snippet
                )
            }
        }
    }
}

@Composable
private fun MiniDocSheetPlaceholder(
    badge: String,
    badgeColor: Color,
    badgeBg: Color,
    isTable: Boolean = false,
    snippet: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(badgeBg)
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(
                text = badge,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold,
                color = badgeColor
            )
        }
        if (isTable) {
            repeat(5) { r ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(if (r == 0) 5.dp else 4.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(
                                    if (r == 0) FolioTableTint.copy(alpha = 0.28f)
                                    else Color(0xFFDCE2EB)
                                )
                        )
                    }
                }
            }
        } else if (!snippet.isNullOrBlank()) {
            Text(
                text = snippet.replace(Regex("^#+\\s*", RegexOption.MULTILINE), "").trim(),
                fontSize = 6.5.sp,
                lineHeight = 8.5.sp,
                color = Color(0xFF3E4756),
                maxLines = 6,
                overflow = TextOverflow.Clip
            )
        } else {
            repeat(5) { idx ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (idx == 4) 0.65f else 0.92f)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFD8DFE9))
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
