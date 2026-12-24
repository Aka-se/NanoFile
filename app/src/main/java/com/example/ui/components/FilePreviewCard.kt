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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.model.FolioColorTag
import com.example.ui.theme.FolioImageSoft
import com.example.ui.theme.FolioImageTint
import com.example.ui.theme.FolioPdfSoft
import com.example.ui.theme.FolioPdfTint
import com.example.ui.theme.FolioTableSoft
import com.example.ui.theme.FolioTableTint
import com.example.ui.theme.FolioTextSoft
import com.example.ui.theme.FolioTextTint
import com.example.ui.theme.LocalFolioColors
import java.io.File

/**
 * Editorial visual-first file grid card (inspired by Reference Image 3):
 * Crisp white card, title + modified date + overflow menu at top, and large real-content
 * preview thumbnail below (real photo, real rendered PDF page 1, real CSV mini-grid, or real text excerpt).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileVisualGridCard(
    file: FileNode,
    isSelected: Boolean,
    isMultiSelecting: Boolean,
    showPathBadge: Boolean = false,
    colorTag: FolioColorTag? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("file_card_${file.name}")
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.8.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else folioColors.hairline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 10.dp)
        ) {
            // Top metadata row: filename + date + overflow menu (or selection check)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                            text = file.name.substringBeforeLast('.').ifBlank { file.name },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = buildString {
                            append(FileFormatting.formatShortDate(file.lastModified))
                            append(" · ")
                            append(FileFormatting.formatSize(file.sizeBytes))
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isMultiSelecting) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else folioColors.surfaceSubtle
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else folioColors.hairlineStrong,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "已选中",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier.testTag("file_more_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "更多操作",
                            tint = folioColors.inkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (showPathBadge && file.relativePath.isNotBlank()) {
                Text(
                    text = file.relativePath.substringBeforeLast(" / ", file.relativePath),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp, bottom = 6.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Large real-content thumbnail canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp)
                    .aspectRatio(1.16f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(folioColors.surfaceSubtle)
                    .border(0.75.dp, folioColors.hairline, RoundedCornerShape(12.dp))
            ) {
                FileThumbnailContent(
                    file = file,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom-left format pill
                val (badgeLabel, badgeFg, badgeBg) = categoryBadgeStyle(file)
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg.copy(alpha = 0.94f),
                    border = BorderStroke(0.5.dp, badgeFg.copy(alpha = 0.18f))
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean minimalist list row with real visual thumbnail on the left for dense directory scanning.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileVisualListRow(
    file: FileNode,
    isSelected: Boolean,
    isMultiSelecting: Boolean,
    showPathBadge: Boolean = false,
    colorTag: FolioColorTag? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("file_row_${file.name}")
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else folioColors.hairline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Real content thumbnail square (now renders live mini-previews for TXT, PPT, DOC, XLSX, DWG, PDF, Images!)
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(folioColors.surfaceSubtle)
                    .border(0.75.dp, folioColors.hairline, RoundedCornerShape(10.dp))
            ) {
                FileThumbnailContent(
                    file = file,
                    compact = true,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val (badgeLabel, badgeFg, badgeBg) = categoryBadgeStyle(file)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeBg)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = badgeFg
                        )
                    }
                    Text(
                        text = "${FileFormatting.formatShortDate(file.lastModified)} · ${FileFormatting.formatSize(file.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Live compact inline preview excerpt so TXT, MD, PPT, DOC, XLSX/CSV, and DWG remain glanceable in narrow list mode!
                val compactExcerpt = remember(file.id, file.textPreviewSnippet, file.tablePreviewRows) {
                    buildCompactInlineExcerpt(file)
                }
                if (!compactExcerpt.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = compactExcerpt,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showPathBadge && file.relativePath.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = file.relativePath.substringBeforeLast(" / ", file.relativePath),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isMultiSelecting) {
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else folioColors.surfaceSubtle
                        )
                        .border(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else folioColors.hairlineStrong,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            } else {
                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "更多操作",
                        tint = folioColors.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FileThumbnailContent(
    file: FileNode,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    when (file.category) {
        FileCategory.IMAGE -> {
            val isGif = FileFormatting.isGifFile(file.name, file.mimeType)
            val isSvg = FileFormatting.isSvgFile(file.name, file.mimeType)
            if (isSvg) {
                Box(
                    modifier = modifier.background(Color(0xFFF3ECFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "SVG",
                        fontSize = if (compact) 11.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF7B42D6)
                    )
                }
            } else if (isGif) {
                var gifBmp by remember(file.id, compact) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file.id, compact) {
                    gifBmp = ThumbnailCache.loadImageFrameBitmap(
                        context = context,
                        localPath = file.localPath,
                        contentUri = file.contentUri,
                        targetWidthPx = if (compact) 160 else 360
                    )
                }
                Box(modifier = modifier.background(FolioImageSoft)) {
                    if (gifBmp != null) {
                        Image(
                            bitmap = gifBmp!!.asImageBitmap(),
                            contentDescription = file.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "GIF",
                                fontSize = if (compact) 11.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = FolioImageTint
                            )
                        }
                    }
                    if (!compact) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xB8141820))
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = "GIF",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                var coilFailed by remember(file.id, compact) { mutableStateOf(false) }
                var fallbackBmp by remember(file.id, compact) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file.id, compact, coilFailed) {
                    if (coilFailed) {
                        fallbackBmp = ThumbnailCache.loadImageFrameBitmap(
                            context = context,
                            localPath = file.localPath,
                            contentUri = file.contentUri,
                            targetWidthPx = if (compact) 160 else 360
                        )
                    }
                }
                if (!coilFailed) {
                    val request = remember(file.id, compact) {
                        ImageRequest.Builder(context)
                            .data(file.localPath?.let { File(it) } ?: file.contentUri)
                            .size(if (compact) 160 else 360)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        onError = { coilFailed = true },
                        modifier = modifier
                    )
                } else if (fallbackBmp != null) {
                    Image(
                        bitmap = fallbackBmp!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = modifier
                    )
                } else {
                    Box(
                        modifier = modifier.background(FolioImageSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = file.extension.uppercase().ifBlank { "IMG" },
                            fontSize = if (compact) 10.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = FolioImageTint
                        )
                    }
                }
            }
        }
        FileCategory.PDF -> {
            var pageBitmap by remember(file.id) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(file.id) {
                pageBitmap = ThumbnailCache.loadPdfPageBitmap(
                    context = context,
                    localPath = file.localPath,
                    contentUri = file.contentUri,
                    pageIndex = 0,
                    targetWidthPx = if (compact) 150 else 340
                )
            }
            if (pageBitmap != null) {
                Box(
                    modifier = modifier
                        .background(Color(0xFFF2F4F8))
                        .padding(if (compact) 3.dp else 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(if (compact) 4.dp else 6.dp),
                        shadowElevation = if (compact) 1.dp else 2.dp,
                        color = Color.White
                    ) {
                        Image(
                            bitmap = pageBitmap!!.asImageBitmap(),
                            contentDescription = file.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            } else {
                Box(
                    modifier = modifier.background(FolioPdfSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = FolioPdfTint,
                        modifier = Modifier.size(if (compact) 22.dp else 32.dp)
                    )
                }
            }
        }
        FileCategory.TABLE -> {
            val rows = file.tablePreviewRows.orEmpty()
            if (rows.isNotEmpty()) {
                Column(
                    modifier = modifier
                        .background(Color.White)
                        .padding(if (compact) 4.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)
                ) {
                    rows.take(if (compact) 3 else 4).forEachIndexed { rowIndex, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(if (compact) 2.dp else 4.dp))
                                .background(
                                    if (rowIndex == 0) FolioTableSoft
                                    else if (rowIndex % 2 == 1) Color(0xFFFAFBFD)
                                    else Color.White
                                )
                                .padding(
                                    horizontal = if (compact) 3.dp else 5.dp,
                                    vertical = if (compact) 1.5.dp else 3.dp
                                ),
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                        ) {
                            row.take(if (compact) 2 else 3).forEach { cell ->
                                Text(
                                    text = cell,
                                    fontSize = if (compact) 6.5.sp else 8.5.sp,
                                    lineHeight = if (compact) 8.sp else 11.sp,
                                    fontWeight = if (rowIndex == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (rowIndex == 0) FolioTableTint else Color(0xFF343B48),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = modifier.background(FolioTableSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TableChart,
                        contentDescription = null,
                        tint = FolioTableTint,
                        modifier = Modifier.size(if (compact) 22.dp else 30.dp)
                    )
                }
            }
        }
        FileCategory.OFFICE -> {
            val isPpt = FileFormatting.isPresentationFile(file.name, file.mimeType)
            val accentTint = if (isPpt) Color(0xFFD04A2B) else Color(0xFF2358B8)
            val accentSoft = if (isPpt) Color(0xFFFFF0EC) else Color(0xFFEDF3FF)
            var officeBitmap by remember(file.id, compact) { mutableStateOf<Bitmap?>(null) }

            LaunchedEffect(file.id, compact) {
                officeBitmap = ThumbnailCache.loadOfficeThumbnailBitmap(
                    context = context,
                    localPath = file.localPath,
                    contentUri = file.contentUri,
                    targetWidthPx = if (compact) 160 else 360
                )
            }

            if (officeBitmap != null) {
                Box(
                    modifier = modifier
                        .background(accentSoft)
                        .padding(if (compact) 2.dp else 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = officeBitmap!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(if (compact) 5.dp else 7.dp))
                    )
                }
            } else {
                val snippet = file.textPreviewSnippet
                val lines = remember(snippet) {
                    snippet?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(if (compact) 3 else 4).orEmpty()
                }
                if (lines.isNotEmpty()) {
                    Box(
                        modifier = modifier
                            .background(accentSoft)
                            .padding(if (compact) 4.dp else 8.dp)
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(if (compact) 5.dp else 8.dp),
                            color = Color.White,
                            border = BorderStroke(0.5.dp, accentTint.copy(alpha = 0.22f))
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (compact) 3.dp else 5.dp)
                                        .background(accentTint.copy(alpha = 0.85f))
                                )
                                Column(
                                    modifier = Modifier.padding(if (compact) 4.dp else 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (compact) 1.5.dp else 3.dp)
                                ) {
                                    lines.forEachIndexed { idx, line ->
                                        Text(
                                            text = line,
                                            fontSize = if (compact) (if (idx == 0) 6.5.sp else 5.5.sp) else (if (idx == 0) 9.5.sp else 8.sp),
                                            lineHeight = if (compact) 7.5.sp else 11.5.sp,
                                            fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                            color = if (idx == 0) Color(0xFF14171F) else Color(0xFF47505E),
                                            maxLines = if (idx == 0) 1 else 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = modifier.background(accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPpt) Icons.Rounded.Slideshow else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = accentTint,
                            modifier = Modifier.size(if (compact) 22.dp else 32.dp)
                        )
                    }
                }
            }
        }
        FileCategory.CAD -> {
            val isDwg = FileFormatting.isDwgFile(file.name)
            var dwgBitmap by remember(file.id, compact) { mutableStateOf<Bitmap?>(null) }

            LaunchedEffect(file.id, compact) {
                if (isDwg) {
                    dwgBitmap = ThumbnailCache.loadDwgThumbnailBitmap(
                        context = context,
                        localPath = file.localPath,
                        contentUri = file.contentUri,
                        targetWidthPx = if (compact) 160 else 380
                    )
                }
            }

            if (dwgBitmap != null) {
                Box(
                    modifier = modifier
                        .background(Color(0xFF131922))
                        .padding(if (compact) 2.dp else 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = dwgBitmap!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(if (compact) 4.dp else 6.dp))
                    )
                }
            } else {
                Box(
                    modifier = modifier.background(Color(0xFFE9F7F6)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Architecture,
                            contentDescription = null,
                            tint = Color(0xFF0E7A78),
                            modifier = Modifier.size(if (compact) 21.dp else 32.dp)
                        )
                        if (!compact && !file.textPreviewSnippet.isNullOrBlank()) {
                            Text(
                                text = file.textPreviewSnippet.substringBefore(" · "),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF0E7A78),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
        FileCategory.WEB -> {
            val webTint = Color(0xFF0E7A78)
            val webSoft = Color(0xFFE7F6F5)
            val snippet = file.textPreviewSnippet
            val lines = remember(snippet, compact) {
                snippet?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(if (compact) 3 else 4).orEmpty()
            }
            if (lines.isNotEmpty()) {
                Box(
                    modifier = modifier
                        .background(webSoft)
                        .padding(if (compact) 4.dp else 8.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(if (compact) 5.dp else 8.dp),
                        color = Color.White,
                        border = BorderStroke(0.5.dp, webTint.copy(alpha = 0.24f))
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (compact) 3.dp else 6.dp)
                                    .background(webTint.copy(alpha = 0.85f))
                            )
                            Column(
                                modifier = Modifier.padding(if (compact) 4.dp else 8.dp),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 1.5.dp else 3.dp)
                            ) {
                                lines.forEachIndexed { idx, line ->
                                    Text(
                                        text = line,
                                        fontSize = if (compact) (if (idx == 0) 6.5.sp else 5.5.sp) else (if (idx == 0) 9.5.sp else 8.sp),
                                        lineHeight = if (compact) 7.5.sp else 11.5.sp,
                                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                        color = if (idx == 0) Color(0xFF14171F) else Color(0xFF47505E),
                                        maxLines = if (idx == 0) 1 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = modifier.background(webSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = webTint,
                        modifier = Modifier.size(if (compact) 22.dp else 32.dp)
                    )
                }
            }
        }
        FileCategory.TEXT -> {
            val snippet = file.textPreviewSnippet
            if (!snippet.isNullOrBlank()) {
                val lines = remember(snippet, compact) {
                    snippet.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(if (compact) 4 else 5)
                }
                Box(
                    modifier = modifier
                        .background(Color(0xFFF6F8FB))
                        .padding(if (compact) 4.dp else 8.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(if (compact) 5.dp else 7.dp),
                        color = Color.White,
                        border = BorderStroke(0.5.dp, Color(0xFFE5E9F0))
                    ) {
                        Column(
                            modifier = Modifier.padding(if (compact) 4.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 1.5.dp else 3.dp)
                        ) {
                            lines.forEach { rawLine ->
                                val isHeading = rawLine.startsWith("#")
                                val cleanLine = rawLine
                                    .replace(Regex("^#{1,6}\\s*"), "")
                                    .replace(Regex("^[-*+]\\s+"), "• ")
                                    .replace("**", "")
                                Text(
                                    text = cleanLine,
                                    fontSize = if (compact) (if (isHeading) 6.5.sp else 5.5.sp) else (if (isHeading) 9.5.sp else 8.5.sp),
                                    lineHeight = if (compact) 7.5.sp else (if (isHeading) 12.sp else 11.5.sp),
                                    fontWeight = if (isHeading) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isHeading) Color(0xFF14171F) else Color(0xFF47505E),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = modifier.background(FolioTextSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = FolioTextTint,
                        modifier = Modifier.size(if (compact) 22.dp else 30.dp)
                    )
                }
            }
        }
        FileCategory.MEDIA -> {
            val isVideo = FileFormatting.isVideoFile(file.name, file.mimeType)
            if (isVideo) {
                var videoBmp by remember(file.id, compact) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file.id, compact) {
                    videoBmp = ThumbnailCache.loadVideoThumbnailBitmap(
                        context = context,
                        localPath = file.localPath,
                        contentUri = file.contentUri,
                        targetWidthPx = if (compact) 160 else 360
                    )
                }
                Box(
                    modifier = modifier.background(Color(0xFF1C2030)),
                    contentAlignment = Alignment.Center
                ) {
                    if (videoBmp != null) {
                        Image(
                            bitmap = videoBmp!!.asImageBitmap(),
                            contentDescription = file.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .size(if (compact) 22.dp else 34.dp)
                                .clip(CircleShape)
                                .background(Color(0x99121622)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircleOutline,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(if (compact) 16.dp else 24.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircleOutline,
                            contentDescription = null,
                            tint = Color(0xFFB3BAFF),
                            modifier = Modifier.size(if (compact) 23.dp else 34.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = modifier.background(Color(0xFFF1EFFE)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color(0xFF5D50D6),
                        modifier = Modifier.size(if (compact) 23.dp else 34.dp)
                    )
                }
            }
        }
        FileCategory.EBOOK -> {
            Box(
                modifier = modifier
                    .background(Color(0xFFFFF6EA))
                    .padding(if (compact) 4.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = null,
                        tint = Color(0xFF9A5B13),
                        modifier = Modifier.size(if (compact) 22.dp else 34.dp)
                    )
                    if (!compact) {
                        Text(
                            text = file.name.substringBeforeLast('.').ifBlank { "EPUB" },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF6B3E0B),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        FileCategory.ARCHIVE -> {
            val isApk = FileFormatting.isApkFile(file.name, file.mimeType)
            Box(
                modifier = modifier.background(if (isApk) Color(0xFFEBF7EE) else Color(0xFFFFF5E8)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isApk) Icons.Rounded.Android else Icons.Rounded.FolderZip,
                    contentDescription = null,
                    tint = if (isApk) Color(0xFF1F7A46) else Color(0xFFB56E18),
                    modifier = Modifier.size(if (compact) 22.dp else 32.dp)
                )
            }
        }
        else -> {
            Box(
                modifier = modifier.background(LocalFolioColors.current.surfaceSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.InsertDriveFile,
                    contentDescription = null,
                    tint = LocalFolioColors.current.inkMuted,
                    modifier = Modifier.size(if (compact) 22.dp else 30.dp)
                )
            }
        }
    }
}

private fun buildCompactInlineExcerpt(file: FileNode): String? {
    return when (file.category) {
        FileCategory.TEXT, FileCategory.OFFICE, FileCategory.CAD, FileCategory.WEB -> {
            val raw = file.textPreviewSnippet?.trim() ?: return null
            if (raw.isEmpty()) return null
            raw.lines()
                .map { line ->
                    line.trim()
                        .replace(Regex("^#{1,6}\\s*"), "")
                        .replace("**", "")
                }
                .filter { it.isNotEmpty() }
                .take(2)
                .joinToString(" · ")
                .take(90)
        }
        FileCategory.TABLE -> {
            val rows = file.tablePreviewRows.orEmpty()
            val firstRow = rows.firstOrNull { row -> row.any { it.isNotBlank() } } ?: return null
            firstRow.filter { it.isNotBlank() }.take(4).joinToString(" · ").take(90)
        }
        else -> null
    }
}

fun categoryBadgeStyle(file: FileNode): Triple<String, Color, Color> {
    val ext = file.extension.uppercase().ifBlank { file.category.label }
    return when (file.category) {
        FileCategory.IMAGE -> Triple(ext, FolioImageTint, FolioImageSoft)
        FileCategory.PDF -> Triple("PDF", FolioPdfTint, FolioPdfSoft)
        FileCategory.OFFICE -> {
            if (FileFormatting.isPresentationFile(file.name, file.mimeType)) {
                Triple(ext, Color(0xFFD04A2B), Color(0xFFFFF0EC))
            } else {
                Triple(ext, Color(0xFF2358B8), Color(0xFFEDF3FF))
            }
        }
        FileCategory.TABLE -> Triple(ext, FolioTableTint, FolioTableSoft)
        FileCategory.CAD -> Triple(ext, Color(0xFF0E7A78), Color(0xFFE9F7F6))
        FileCategory.WEB -> Triple(ext, Color(0xFF0E7A78), Color(0xFFE7F6F5))
        FileCategory.EBOOK -> Triple("EPUB", Color(0xFF9A5B13), Color(0xFFFFF4E5))
        FileCategory.TEXT -> Triple(ext, FolioTextTint, FolioTextSoft)
        FileCategory.MEDIA -> Triple(ext, Color(0xFF5D50D6), Color(0xFFF1EFFE))
        FileCategory.ARCHIVE -> {
            if (FileFormatting.isApkFile(file.name, file.mimeType)) {
                Triple("APK", Color(0xFF1F7A46), Color(0xFFEBF7EE))
            } else {
                Triple(ext, Color(0xFFB56E18), Color(0xFFFFF5E8))
            }
        }
        else -> Triple(ext, Color(0xFF5D6472), Color(0xFFF0F2F5))
    }
}
