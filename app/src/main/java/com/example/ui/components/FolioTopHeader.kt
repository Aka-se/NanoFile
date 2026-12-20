package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BreadcrumbSegment
import com.example.model.DockViewMode
import com.example.model.FileNode
import com.example.model.NavDirection
import com.example.model.PickerConfig
import com.example.ui.theme.LocalFolioColors

/**
 * Shared spatial orientation header across both Directory and Content views:
 * - Attachment picker mode banner (when launched from another app)
 * - Scrollable interactive breadcrumb path
 * - Active folder title + back + pin
 * - Quick sibling-folder switcher strip for effortless horizontal directory hopping
 */
@Composable
fun FolioTopHeader(
    breadcrumbs: List<BreadcrumbSegment>,
    currentFolderNode: FileNode?,
    siblingFolders: List<FileNode>,
    currentFolderId: String,
    isCurrentPinned: Boolean,
    canNavigateUp: Boolean,
    dockViewMode: DockViewMode,
    navDirection: NavDirection,
    pickerConfig: PickerConfig,
    onNavigateUp: () -> Unit,
    onBreadcrumbClick: (String) -> Unit,
    onSiblingClick: (String) -> Unit,
    onTogglePinCurrent: () -> Unit,
    onCancelPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Cross-app attachment picker banner
        if (pickerConfig.isPickerMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (pickerConfig.allowMultiple) {
                            "附件选择模式 · 长按可多选，轻点文件可预览并添加"
                        } else {
                            "附件选择模式 · 顺着目录找到文件后轻点即可选择"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onCancelPicker,
                        modifier = Modifier.testTag("picker_cancel_button")
                    ) {
                        Text("取消", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Scrollable Breadcrumb trail
        if (breadcrumbs.isNotEmpty()) {
            val scrollState = rememberScrollState()
            LaunchedEffect(breadcrumbs.size, currentFolderId) {
                scrollState.animateScrollTo(scrollState.maxValue)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                breadcrumbs.forEachIndexed { idx, segment ->
                    val isLast = idx == breadcrumbs.lastIndex
                    Text(
                        text = segment.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isLast) MaterialTheme.colorScheme.onBackground else folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) { onBreadcrumbClick(segment.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("breadcrumb_${segment.label}")
                    )
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = folioColors.inkMuted.copy(alpha = 0.65f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }

        // Compact Single-Line Title Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (canNavigateUp) 2.dp else 16.dp, end = 6.dp, top = 0.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canNavigateUp) {
                IconButton(
                    onClick = onNavigateUp,
                    modifier = Modifier.testTag("header_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回上级目录",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            val headerTitle = currentFolderNode?.name ?: "项目工作区"
            val titleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

            AnimatedContent(
                targetState = currentFolderId to headerTitle,
                contentKey = { it.first },
                transitionSpec = {
                    val enterSlide = when (navDirection) {
                        NavDirection.ENTER -> slideInHorizontally(tween(180, easing = titleEase)) { 24 }
                        NavDirection.EXIT -> slideInHorizontally(tween(180, easing = titleEase)) { -24 }
                        else -> slideInHorizontally(tween(150, easing = titleEase)) { 0 }
                    }
                    val exitSlide = when (navDirection) {
                        NavDirection.ENTER -> slideOutHorizontally(tween(110)) { -18 }
                        NavDirection.EXIT -> slideOutHorizontally(tween(110)) { 18 }
                        else -> slideOutHorizontally(tween(100)) { 0 }
                    }
                    (enterSlide + fadeIn(tween(160, easing = titleEase))) togetherWith
                        (exitSlide + fadeOut(tween(100)))
                },
                label = "header_folder_title",
                modifier = Modifier.weight(1f)
            ) { (_, titleText) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = folioColors.surfaceSubtle
                    ) {
                        Text(
                            text = if (dockViewMode == DockViewMode.DIRECTORY) "目录" else "内容",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = folioColors.inkMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (canNavigateUp) {
                IconButton(
                    onClick = onTogglePinCurrent,
                    modifier = Modifier.testTag("header_pin_button")
                ) {
                    Icon(
                        imageVector = if (isCurrentPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (isCurrentPinned) "取消置顶目录" else "置顶目录",
                        tint = if (isCurrentPinned) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Compact sibling folders horizontal quick-switcher strip
        if (siblingFolders.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sibling_folder_strip")
            ) {
                items(siblingFolders, key = { it.id }) { sibling ->
                    val isCurrent = sibling.id == currentFolderId
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSiblingClick(sibling.id) }
                            .testTag("sibling_chip_${sibling.name}"),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.onBackground else folioColors.surfaceSubtle,
                        border = if (isCurrent) null else BorderStroke(0.75.dp, folioColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isCurrent) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isCurrent) MaterialTheme.colorScheme.background else folioColors.inkMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = sibling.name,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 11.5.sp
                                ),
                                color = if (isCurrent) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = folioColors.hairline
        )
    }
}
