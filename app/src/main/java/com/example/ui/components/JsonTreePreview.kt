package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private val JsonKeyColor = Color(0xFF4338CA)
private val JsonStringColor = Color(0xFF047857)
private val JsonNumberColor = Color(0xFFB45309)
private val JsonBoolColor = Color(0xFF1D4ED8)
private val JsonNullColor = Color(0xFF6B7280)

private data class JsonRowNode(
    val path: String,
    val depth: Int,
    val keyLabel: String?,
    val summaryValue: String,
    val rawCopyValue: String,
    val valueType: JsonValueType,
    val isContainer: Boolean,
    val childCount: Int
)

private enum class JsonValueType {
    OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL
}

/**
 * Interactive collapsible JSON tree viewer with syntax highlighting, live search filtering,
 * expand/collapse all, and 1-tap copy-value support.
 */
@Composable
fun JsonTreePreview(
    rawJson: String,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current

    val parsedRoot = remember(rawJson) {
        runCatching { JSONTokener(rawJson.trim()).nextValue() }.getOrNull()
    }

    if (parsedRoot == null || (parsedRoot !is JSONObject && parsedRoot !is JSONArray)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "JSON 格式存在语法错误，请切换到「源码」视图查看或编辑修复。",
                style = MaterialTheme.typography.bodyMedium,
                color = folioColors.inkMuted
            )
        }
        return
    }

    var searchQuery by remember(rawJson) { mutableStateOf("") }
    var copiedFeedback by remember { mutableStateOf<String?>(null) }
    val expandedState = remember(rawJson) {
        mutableStateMapOf<String, Boolean>().apply {
            put("$", true)
        }
    }

    val visibleRows = remember(parsedRoot, searchQuery, expandedState.toMap()) {
        val out = mutableListOf<JsonRowNode>()
        val query = searchQuery.trim().lowercase()
        val forceExpand = query.isNotEmpty()

        fun traverse(node: Any?, path: String, keyLabel: String?, depth: Int) {
            if (out.size >= 1500) return
            when (node) {
                is JSONObject -> {
                    val count = node.length()
                    val isExp = forceExpand || (expandedState[path] ?: (depth < 1))
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = if (isExp) "{ $count }" else "{ … $count 项 }",
                            rawCopyValue = node.toString(2),
                            valueType = JsonValueType.OBJECT,
                            isContainer = true,
                            childCount = count
                        )
                    )
                    if (isExp) {
                        val keys = node.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            traverse(node.opt(k), "$path.$k", k, depth + 1)
                        }
                    }
                }
                is JSONArray -> {
                    val count = node.length()
                    val isExp = forceExpand || (expandedState[path] ?: (depth < 1))
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = if (isExp) "[ $count ]" else "[ … $count 项 ]",
                            rawCopyValue = node.toString(2),
                            valueType = JsonValueType.ARRAY,
                            isContainer = true,
                            childCount = count
                        )
                    )
                    if (isExp) {
                        for (i in 0 until count) {
                            traverse(node.opt(i), "$path[$i]", "[$i]", depth + 1)
                        }
                    }
                }
                is String -> {
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = "\"$node\"",
                            rawCopyValue = node,
                            valueType = JsonValueType.STRING,
                            isContainer = false,
                            childCount = 0
                        )
                    )
                }
                is Number -> {
                    val s = node.toString()
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = s,
                            rawCopyValue = s,
                            valueType = JsonValueType.NUMBER,
                            isContainer = false,
                            childCount = 0
                        )
                    )
                }
                is Boolean -> {
                    val s = node.toString()
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = s,
                            rawCopyValue = s,
                            valueType = JsonValueType.BOOLEAN,
                            isContainer = false,
                            childCount = 0
                        )
                    )
                }
                else -> {
                    out.add(
                        JsonRowNode(
                            path = path,
                            depth = depth,
                            keyLabel = keyLabel,
                            summaryValue = "null",
                            rawCopyValue = "null",
                            valueType = JsonValueType.NULL,
                            isContainer = false,
                            childCount = 0
                        )
                    )
                }
            }
        }

        traverse(parsedRoot, "$", "root", 0)
        if (query.isEmpty()) {
            out
        } else {
            out.filter { row ->
                (row.keyLabel?.lowercase()?.contains(query) == true) ||
                    row.summaryValue.lowercase().contains(query)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search & Expand/Collapse toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = folioColors.surfaceSubtle,
                border = BorderStroke(0.75.dp, folioColors.hairline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = folioColors.inkMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "筛选键名或值…",
                                style = MaterialTheme.typography.bodySmall,
                                color = folioColors.inkMuted
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FolioMonoFamily,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("json_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除筛选",
                                tint = folioColors.inkMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = {
                    fun expandAll(node: Any?, path: String, depth: Int) {
                        if (depth > 6) return
                        when (node) {
                            is JSONObject -> {
                                expandedState[path] = true
                                val keys = node.keys()
                                while (keys.hasNext()) {
                                    val k = keys.next()
                                    expandAll(node.opt(k), "$path.$k", depth + 1)
                                }
                            }
                            is JSONArray -> {
                                expandedState[path] = true
                                for (i in 0 until node.length().coerceAtMost(200)) {
                                    expandAll(node.opt(i), "$path[$i]", depth + 1)
                                }
                            }
                        }
                    }
                    expandAll(parsedRoot, "$", 0)
                }
            ) {
                Icon(Icons.Rounded.UnfoldMore, contentDescription = "全部展开", modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = {
                    expandedState.clear()
                    expandedState["$"] = true
                }
            ) {
                Icon(Icons.Rounded.UnfoldLess, contentDescription = "折叠节点", modifier = Modifier.size(18.dp))
            }
        }

        if (copiedFeedback != null) {
            Text(
                text = "已复制：$copiedFeedback",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("json_tree_list"),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(visibleRows, key = { it.path }) { row ->
                val isExp = expandedState[row.path] ?: (row.depth < 1)
                val indent = (row.depth.coerceAtMost(8) * 14).dp
                val valueColor = when (row.valueType) {
                    JsonValueType.STRING -> JsonStringColor
                    JsonValueType.NUMBER -> JsonNumberColor
                    JsonValueType.BOOLEAN -> JsonBoolColor
                    JsonValueType.NULL -> JsonNullColor
                    JsonValueType.OBJECT, JsonValueType.ARRAY -> folioColors.inkMuted
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            if (row.isContainer) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                expandedState[row.path] = !isExp
                            } else {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboard.setText(AnnotatedString(row.rawCopyValue))
                                copiedFeedback = row.rawCopyValue.take(40)
                            }
                        }
                        .padding(start = 6.dp + indent, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (row.isContainer) {
                        Icon(
                            imageVector = if (isExp) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = if (isExp) "折叠" else "展开",
                            tint = folioColors.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.width(16.dp))
                    }

                    if (!row.keyLabel.isNullOrBlank()) {
                        Text(
                            text = "${row.keyLabel}: ",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FolioMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            ),
                            color = JsonKeyColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = row.summaryValue,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FolioMonoFamily,
                            fontSize = 12.5.sp
                        ),
                        color = valueColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (!row.isContainer) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    clipboard.setText(AnnotatedString(row.rawCopyValue))
                                    copiedFeedback = row.rawCopyValue.take(40)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "复制值",
                                tint = folioColors.inkMuted.copy(alpha = 0.6f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
