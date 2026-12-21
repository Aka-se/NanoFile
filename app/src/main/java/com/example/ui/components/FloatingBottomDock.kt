package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DockViewMode
import com.example.ui.theme.FolioDangerRed
import com.example.ui.theme.LocalFolioColors

/**
 * Light, floating capsule bottom dock optimized for Samsung one-handed thumb reach.
 * Switches smoothly between Directory and Content views that share the exact same path,
 * and morphs cleanly into a multi-select action bar when items are selected.
 */
@Composable
fun FloatingBottomDock(
    activeMode: DockViewMode,
    searchActive: Boolean,
    selectedCount: Int,
    isPickerMode: Boolean,
    onSelectMode: (DockViewMode) -> Unit,
    onDoubleTapMode: (DockViewMode) -> Unit,
    onToggleSearch: () -> Unit,
    onOpenCreate: () -> Unit,
    onClearSelection: () -> Unit,
    onShareSelected: () -> Unit,
    onMoveSelected: () -> Unit,
    onCopySelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onConfirmPickerSelection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = selectedCount > 0,
            label = "dock_mode_transition"
        ) { multiSelecting ->
            if (multiSelecting) {
                MultiSelectFloatingBar(
                    selectedCount = selectedCount,
                    isPickerMode = isPickerMode,
                    onClearSelection = onClearSelection,
                    onShareSelected = onShareSelected,
                    onMoveSelected = onMoveSelected,
                    onCopySelected = onCopySelected,
                    onDeleteSelected = onDeleteSelected,
                    onConfirmPickerSelection = onConfirmPickerSelection
                )
            } else {
                Surface(
                    modifier = Modifier
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(32.dp),
                            ambientColor = Color.Black.copy(alpha = 0.10f),
                            spotColor = Color.Black.copy(alpha = 0.14f)
                        ),
                    shape = RoundedCornerShape(32.dp),
                    color = folioColors.dockBackground,
                    border = BorderStroke(1.dp, folioColors.hairlineStrong.copy(alpha = 0.75f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Two-view synchronized pill switcher: 目录 ↔ 内容
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(26.dp))
                                .background(folioColors.surfaceSubtle)
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DockSegmentItem(
                                label = "目录",
                                icon = Icons.Rounded.AccountTree,
                                selected = activeMode == DockViewMode.DIRECTORY,
                                onSingleTap = { onSelectMode(DockViewMode.DIRECTORY) },
                                onDoubleTap = { onDoubleTapMode(DockViewMode.DIRECTORY) },
                                tag = "dock_directory_tab"
                            )
                            DockSegmentItem(
                                label = "内容",
                                icon = Icons.Rounded.GridView,
                                selected = activeMode == DockViewMode.CONTENT,
                                onSingleTap = { onSelectMode(DockViewMode.CONTENT) },
                                onDoubleTap = { onDoubleTapMode(DockViewMode.CONTENT) },
                                tag = "dock_content_tab"
                            )
                        }

                        // Subtle vertical hairline divider
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(22.dp)
                                .background(folioColors.hairline)
                        )

                        // One-thumb search trigger (48.dp touch target via IconButton)
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleSearch()
                            },
                            modifier = Modifier.testTag("dock_search_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (searchActive) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "搜索",
                                    tint = if (searchActive) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // One-thumb Create / Import / Mount button (48.dp touch target)
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenCreate()
                            },
                            modifier = Modifier.testTag("dock_add_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(folioColors.dockActivePill),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "新建或导入",
                                    tint = folioColors.dockActiveInk,
                                    modifier = Modifier.size(20.dp)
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
private fun DockSegmentItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onSingleTap: () -> Unit,
    onDoubleTap: () -> Unit,
    tag: String
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    var lastTapMs by remember { mutableLongStateOf(0L) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) folioColors.dockActivePill else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) folioColors.dockActiveInk else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_fg"
    )

    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(bgColor)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val now = System.currentTimeMillis()
                if (selected && now - lastTapMs <= 360L) {
                    lastTapMs = 0L
                    onDoubleTap()
                } else {
                    lastTapMs = now
                    onSingleTap()
                }
            }
            .padding(horizontal = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = contentColor
        )
    }
}

@Composable
private fun MultiSelectFloatingBar(
    selectedCount: Int,
    isPickerMode: Boolean,
    onClearSelection: () -> Unit,
    onShareSelected: () -> Unit,
    onMoveSelected: () -> Unit,
    onCopySelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onConfirmPickerSelection: () -> Unit
) {
    val folioColors = LocalFolioColors.current
    Surface(
        modifier = Modifier.shadow(14.dp, RoundedCornerShape(30.dp)),
        shape = RoundedCornerShape(30.dp),
        color = folioColors.dockBackground,
        border = BorderStroke(1.dp, folioColors.hairlineStrong)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClearSelection) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "取消多选",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = "已选 $selectedCount",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(6.dp))

            if (isPickerMode) {
                Surface(
                    onClick = onConfirmPickerSelection,
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("picker_confirm_multi_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "确认添加附件",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            } else {
                IconButton(onClick = onShareSelected, modifier = Modifier.testTag("multi_share_button")) {
                    Icon(Icons.Rounded.Share, contentDescription = "分享", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onMoveSelected, modifier = Modifier.testTag("multi_move_button")) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "移动", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onCopySelected, modifier = Modifier.testTag("multi_copy_button")) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onDeleteSelected, modifier = Modifier.testTag("multi_delete_button")) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = FolioDangerRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
