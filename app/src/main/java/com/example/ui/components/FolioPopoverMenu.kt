package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.FolioDangerRed
import com.example.ui.theme.LocalFolioColors

private val CrispPopoverEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * Custom macOS-minimalist frosted-glass popover menu replacing stock Android DropdownMenu.
 * Features luminous translucent white surface, cool hairline border, studio diffused shadow,
 * spring-feel corner-pivoted reveal, and generous touch targets.
 */
@Composable
fun FolioDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopStart,
    yOffset: Dp = 6.dp,
    headerLabel: String? = null,
    minWidth: Dp = 196.dp,
    maxWidth: Dp = 248.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = expanded

    if (transitionState.currentState || transitionState.targetState) {
        val density = LocalDensity.current
        val yOffsetPx = with(density) { yOffset.roundToPx() }
        val transformOrigin = remember(alignment) {
            when (alignment) {
                Alignment.TopEnd -> TransformOrigin(0.92f, 0f)
                Alignment.BottomEnd -> TransformOrigin(0.92f, 1f)
                Alignment.BottomStart -> TransformOrigin(0.08f, 1f)
                else -> TransformOrigin(0.08f, 0f)
            }
        }
        val folioColors = LocalFolioColors.current

        Popup(
            alignment = alignment,
            offset = IntOffset(0, yOffsetPx),
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(animationSpec = tween(150, easing = CrispPopoverEaseOut)) +
                    scaleIn(
                        initialScale = 0.91f,
                        transformOrigin = transformOrigin,
                        animationSpec = tween(180, easing = CrispPopoverEaseOut)
                    ),
                exit = fadeOut(animationSpec = tween(105)) +
                    scaleOut(
                        targetScale = 0.94f,
                        transformOrigin = transformOrigin,
                        animationSpec = tween(105)
                    )
            ) {
                Surface(
                    modifier = modifier
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .widthIn(min = minWidth, max = maxWidth)
                        .shadow(
                            elevation = 20.dp,
                            shape = RoundedCornerShape(18.dp),
                            ambientColor = Color(0x28141C2B),
                            spotColor = Color(0x22141C2B)
                        ),
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFAFFFFFF),
                    border = BorderStroke(0.85.dp, folioColors.hairlineStrong.copy(alpha = 0.78f))
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!headerLabel.isNullOrBlank()) {
                            Text(
                                text = headerLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.3.sp
                                ),
                                color = folioColors.inkMuted,
                                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                            )
                            HorizontalDivider(
                                thickness = 0.65.dp,
                                color = folioColors.hairline.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        content()
                    }
                }
            }
        }
    }
}

@Composable
fun FolioDropdownItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    destructive: Boolean = false
) {
    val folioColors = LocalFolioColors.current
    val itemBg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f)
        else -> Color.Transparent
    }
    val fgColor = when {
        destructive -> FolioDangerRed
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconBg = when {
        destructive -> FolioDangerRed.copy(alpha = 0.10f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> folioColors.surfaceSubtle
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(itemBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag("folio_menu_item_$label"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (destructive) FolioDangerRed else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 14.sp
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = folioColors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
fun FolioDropdownDivider() {
    val folioColors = LocalFolioColors.current
    HorizontalDivider(
        thickness = 0.65.dp,
        color = folioColors.hairline.copy(alpha = 0.85f),
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
