package com.example.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.GenericShape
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
 * Signature macOS-minimalist frosted glass folder card.
 * Features a true optically blurred translucent glass front pocket over fanned real
 * content previews, studio drop shadow, and crisp glass specular rims on a high-white canvas.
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
    val density = LocalDensity.current

    val totalPocketBoxHeight = 124.dp
    val pocketTopOffset = 44.dp
    val pocketCornerRadius = 15.dp
    val pocketTabDrop = 13.dp

    val pocketShape = remember(density) {
        val topPx = with(density) { pocketTopOffset.toPx() }
        val rPx = with(density) { pocketCornerRadius.toPx() }
        val dropPx = with(density) { pocketTabDrop.toPx() }
        GenericShape { size, _ ->
            addPath(buildFolderPocketPath(size, topPx, rPx, dropPx))
        }
    }

    val hasPhotoPeek = peeks.any { it.category == FileCategory.IMAGE }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("folder_card_${folder.name}")
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(20.dp),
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
                .padding(horizontal = 10.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Frosted Glass Folder Visual Stack
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(totalPocketBoxHeight),
                contentAlignment = Alignment.BottomCenter
            ) {
                // Layer 1: Sharp back folder shell + sharp fanned real content cards
                FolderInteriorLayer(
                    peeks = peeks,
                    folderBackColor = folioColors.folderBack,
                    modifier = Modifier.fillMaxSize()
                )

                // Layer 2: Soft multi-step studio drop shadow underneath the glass pocket
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 1.dp)
                ) {
                    val topPx = pocketTopOffset.toPx()
                    val rPx = pocketCornerRadius.toPx()
                    val dropPx = pocketTabDrop.toPx()
                    val shadowPath = buildFolderPocketPath(size, topPx, rPx, dropPx)

                    // Diffused ambient shadow rings (works crisply on every Android API level)
                    translate(top = 6.dp.toPx()) {
                        drawPath(shadowPath, color = Color(0x0D141C2B))
                    }
                    translate(top = 3.5.dp.toPx()) {
                        drawPath(shadowPath, color = Color(0x14141C2B))
                    }
                    translate(top = 1.5.dp.toPx()) {
                        drawPath(shadowPath, color = Color(0x1A141C2B))
                    }
                }

                // Layer 3: Real Frosted Glass Pocket (clips GPU-blurred interior + acrylic glass shader)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 4.dp)
                        .clip(pocketShape)
                ) {
                    // 3a: Real optically blurred replica of the fanned cards & back plate behind the glass!
                    FolderInteriorLayer(
                        peeks = peeks,
                        folderBackColor = folioColors.folderBack,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Modifier.blur(16.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                } else {
                                    Modifier
                                }
                            )
                    )

                    // 3b: Translucent frosted acrylic glass gradient, specular sheen & dual beveled rims
                    val isModernBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val topPx = pocketTopOffset.toPx()
                        val rPx = pocketCornerRadius.toPx()
                        val dropPx = pocketTabDrop.toPx()
                        val fullPath = buildFolderPocketPath(size, topPx, rPx, dropPx)
                        val innerPath = buildFolderPocketPath(size, topPx, rPx, dropPx, insetPx = 1.1.dp.toPx())

                        // Translucent frosted glass body: keeps center airy so blurred photos glow through,
                        // with luminous bright milky edges like real frosted acrylic on white!
                        val frostStops = if (isModernBlur) {
                            arrayOf(
                                0.00f to Color(0xB3FFFFFF),
                                0.28f to Color(0x6CEEF2F8),
                                0.65f to Color(0x8CE6ECF5),
                                0.88f to Color(0xD4F8FAFD),
                                1.00f to Color(0xF0FFFFFF)
                            )
                        } else {
                            arrayOf(
                                0.00f to Color(0xCCFFFFFF),
                                0.35f to Color(0x9CE8EEF6),
                                0.72f to Color(0xBDE4EBF4),
                                1.00f to Color(0xF2FFFFFF)
                            )
                        }
                        drawPath(
                            path = fullPath,
                            brush = Brush.verticalGradient(
                                colorStops = frostStops,
                                startY = topPx,
                                endY = size.height
                            )
                        )

                        // Subtle diagonal glass specular reflection band
                        drawPath(
                            path = fullPath,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.48f),
                                    Color.Transparent,
                                    Color(0x2299ABC7),
                                    Color.White.copy(alpha = 0.32f)
                                ),
                                start = Offset(0f, topPx),
                                end = Offset(size.width, size.height)
                            )
                        )

                        // Inner crisp white luminous bevel highlight
                        drawPath(
                            path = innerPath,
                            color = Color.White.copy(alpha = 0.88f),
                            style = Stroke(width = 1.25.dp.toPx())
                        )

                        // Outer delicate frosted-glass silhouette hairline
                        drawPath(
                            path = fullPath,
                            color = Color(0xFFBAC4D4).copy(alpha = 0.68f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }

                    // 3c: Subtle category label inside top-left glass tab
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

                    // Optional pin badge bottom-left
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

                    // Signature circular arrow button bottom-right (matches Reference Image 1 & 2!)
                    val useDarkBadge = isPinned || isHighlighted || hasPhotoPeek
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 9.dp, bottom = 8.dp)
                            .size(25.dp),
                        shape = CircleShape,
                        color = if (useDarkBadge) Color(0xFF1D222C) else Color.White.copy(alpha = 0.88f),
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

            // Folder name
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Folder content breakdown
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
 * Shared interior stack (folder backing + 3 fanned content cards).
 * Rendered once sharp behind the glass pocket, and once GPU-blurred inside the glass pocket clip!
 */
@Composable
private fun FolderInteriorLayer(
    peeks: List<FolderPeekItem>,
    folderBackColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter
    ) {
        // Soft cool-slate folder backing silhouette with layered depth
        Box(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .height(94.dp)
                .padding(bottom = 5.dp)
                .align(Alignment.BottomCenter)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFD6DEE9),
                            folderBackColor
                        )
                    )
                )
        )

        // Fanned real content preview cards peeking above the frosted glass lip AND extending behind it
        if (peeks.isNotEmpty()) {
            val leftPeek = peeks.getOrNull(1)
            val centerPeek = peeks.getOrNull(0)
            val rightPeek = peeks.getOrNull(2)

            if (leftPeek != null) {
                PeekMiniCard(
                    item = leftPeek,
                    modifier = Modifier
                        .size(width = 62.dp, height = 88.dp)
                        .align(Alignment.TopCenter)
                        .offset(x = (-33).dp, y = 10.dp)
                        .rotate(-9f)
                )
            }
            if (rightPeek != null) {
                PeekMiniCard(
                    item = rightPeek,
                    modifier = Modifier
                        .size(width = 62.dp, height = 88.dp)
                        .align(Alignment.TopCenter)
                        .offset(x = 33.dp, y = 12.dp)
                        .rotate(9f)
                )
            }
            if (centerPeek != null) {
                PeekMiniCard(
                    item = centerPeek,
                    modifier = Modifier
                        .size(width = 74.dp, height = 98.dp)
                        .align(Alignment.TopCenter)
                        .offset(y = 2.dp)
                )
            }
        } else {
            // Clean empty sheet silhouette
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 82.dp)
                    .align(Alignment.TopCenter)
                    .offset(y = 14.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFFF3F6FA))
                    .border(1.dp, Color(0xFFD9E0EB), RoundedCornerShape(9.dp))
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
            .shadow(4.dp, shape, ambientColor = Color.Black.copy(alpha = 0.16f), spotColor = Color.Black.copy(alpha = 0.16f)),
        shape = shape,
        color = Color.White,
        border = BorderStroke(1.8.dp, Color.White)
    ) {
        when (item.category) {
            FileCategory.IMAGE -> {
                val modelData: Any? = item.localPath?.let { File(it) } ?: item.contentUri
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(modelData)
                        .size(240)
                        .crossfade(true)
                        .build(),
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
                        targetWidthPx = 200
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
                MiniDocSheetPlaceholder(
                    badge = "CSV",
                    badgeColor = FolioTableTint,
                    badgeBg = FolioTableSoft,
                    isTable = true
                )
            }
            else -> {
                MiniDocSheetPlaceholder(
                    badge = "DOC",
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
                text = snippet.replace("#", "").trim(),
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

/**
 * Compact horizontal row for folders when viewing in List mode or inside the Directory Tree.
 */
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
