package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Right-edge floating page-jump scrubber for multi-page PDF & PPTX viewers (> 3 pages).
 * Dragging the thumb smoothly jumps to any page and displays a crisp "第 X / Y 页" pill.
 */
@Composable
fun VerticalPageScrubber(
    listState: LazyListState,
    totalPages: Int,
    modifier: Modifier = Modifier
) {
    if (totalPages <= 3) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val currentPageIndex by remember(listState, totalPages) {
        derivedStateOf {
            listState.firstVisibleItemIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        }
    }

    val effectiveFraction = if (isDragging) {
        dragFraction
    } else {
        if (totalPages <= 1) 0f else currentPageIndex.toFloat() / (totalPages - 1).toFloat()
    }
    val activePageNumber = (effectiveFraction * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1) + 1

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 20.dp, horizontal = 4.dp)
            .testTag("page_scrubber")
    ) {
        val trackHeightPx = with(density) { (maxHeight - 44.dp).toPx() }.coerceAtLeast(1f)
        val thumbOffsetY = (effectiveFraction * trackHeightPx).roundToInt()

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbOffsetY) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(
                visible = isDragging || listState.isScrollInProgress,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xE6141923),
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.shadow(6.dp, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = "第 $activePageNumber / $totalPages 页",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // 48dp wide invisible touch column housing the sleek 6dp scrubber thumb
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(44.dp)
                    .pointerInput(totalPages, trackHeightPx) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragFraction = if (totalPages <= 1) 0f else currentPageIndex.toFloat() / (totalPages - 1).toFloat()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val next = (dragFraction + dragAmount / trackHeightPx).coerceIn(0f, 1f)
                                dragFraction = next
                                val targetIdx = (next * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1)
                                scope.launch {
                                    listState.scrollToItem(targetIdx)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .width(if (isDragging) 7.dp else 5.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isDragging) MaterialTheme.colorScheme.primary
                            else Color(0xAA4A5568)
                        )
                )
            }
        }
    }
}
