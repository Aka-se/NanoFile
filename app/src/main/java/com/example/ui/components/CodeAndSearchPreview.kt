package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors
import java.util.Locale

/**
 * Compact in-document Ctrl+F search bar with live match count and Prev/Next jump arrows.
 */
@Composable
fun DocumentSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    activeMatchIndex: Int,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "文内查找关键词…",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_search_input")
                )
            }

            if (query.isNotEmpty()) {
                Text(
                    text = if (matchCount > 0) "${activeMatchIndex + 1}/$matchCount" else "0/0",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FolioMonoFamily
                    ),
                    color = if (matchCount > 0) MaterialTheme.colorScheme.primary else folioColors.inkMuted,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = matchCount > 0, onClick = onPrevMatch)
                        .testTag("doc_search_prev"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "上一个匹配",
                        tint = if (matchCount > 0) MaterialTheme.colorScheme.onSurface else folioColors.inkMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = matchCount > 0, onClick = onNextMatch)
                        .testTag("doc_search_next"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "下一个匹配",
                        tint = if (matchCount > 0) MaterialTheme.colorScheme.onSurface else folioColors.inkMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClose)
                    .testTag("doc_search_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭文内搜索",
                    tint = folioColors.inkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

data class LineSearchMatch(
    val lineIndex: Int,
    val startInLine: Int,
    val endExclusiveInLine: Int
)

fun findLineMatches(lines: List<String>, query: String): List<LineSearchMatch> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val matches = ArrayList<LineSearchMatch>()
    lines.forEachIndexed { lineIdx, line ->
        var start = 0
        while (start <= line.length - q.length) {
            val found = line.indexOf(q, startIndex = start, ignoreCase = true)
            if (found < 0) break
            matches.add(LineSearchMatch(lineIdx, found, found + q.length))
            start = found + q.length.coerceAtLeast(1)
            if (matches.size >= 500) return matches
        }
    }
    return matches
}

/**
 * Virtualized line-numbered code & text viewer with lightweight syntax highlighting
 * (Kotlin/Java/JS/TS/Python/JSON/XML/HTML/CSS/YAML/SQL/LOG) and live search-match highlighting
 * that automatically scrolls to the active search match.
 */
@Composable
fun HighlightedCodeViewer(
    text: String,
    extension: String,
    showLineNumbers: Boolean,
    enableSyntaxHighlight: Boolean,
    searchQuery: String,
    matches: List<LineSearchMatch>,
    activeMatchIndex: Int,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val lines = remember(text) { if (text.isEmpty()) listOf("（空文档）") else text.lines() }
    val listState = rememberLazyListState()
    val horizontalScroll = rememberScrollState()

    val matchesByLine = remember(matches) {
        matches.withIndex().groupBy { it.value.lineIndex }
    }

    val activeMatch = matches.getOrNull(activeMatchIndex)
    LaunchedEffect(activeMatch?.lineIndex, activeMatchIndex) {
        if (activeMatch != null) {
            listState.animateScrollToItem((activeMatch.lineIndex - 2).coerceAtLeast(0))
        }
    }

    val lineNumWidth = remember(lines.size) {
        when {
            lines.size >= 10000 -> 48.dp
            lines.size >= 1000 -> 42.dp
            lines.size >= 100 -> 36.dp
            else -> 30.dp
        }
    }

    SelectionContainer(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 10.dp)
        ) {
            itemsIndexed(lines, key = { idx, _ -> idx }) { lineIdx, rawLine ->
                val lineMatches = matchesByLine[lineIdx].orEmpty()
                val isLineActive = activeMatch?.lineIndex == lineIdx
                val styledLine = remember(rawLine, extension, enableSyntaxHighlight, lineMatches, activeMatchIndex) {
                    buildHighlightedLine(
                        line = rawLine,
                        ext = extension.lowercase(Locale.ROOT),
                        enableSyntax = enableSyntaxHighlight,
                        lineMatches = lineMatches,
                        activeMatchGlobalIdx = activeMatchIndex
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isLineActive) Color(0xFFFFF8DC)
                            else Color.Transparent
                        )
                        .padding(horizontal = 10.dp, vertical = 1.5.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    if (showLineNumbers) {
                        Text(
                            text = "${lineIdx + 1}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FolioMonoFamily,
                                fontSize = 11.5.sp,
                                lineHeight = 20.sp
                            ),
                            color = if (isLineActive) MaterialTheme.colorScheme.primary else folioColors.inkMuted.copy(alpha = 0.65f),
                            modifier = Modifier.width(lineNumWidth)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = styledLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FolioMonoFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = if (showLineNumbers) {
                            Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalScroll)
                        } else {
                            Modifier.weight(1f)
                        }
                    )
                }
            }
        }
    }
}

private val CODE_KEYWORD_REGEX = Regex(
    "\\b(fun|val|var|class|object|interface|data|sealed|enum|when|if|else|for|while|return|import|package|private|public|protected|internal|override|suspend|async|await|const|let|function|export|default|from|def|try|catch|finally|throw|new|null|true|false|SELECT|FROM|WHERE|INSERT|UPDATE|DELETE|JOIN|ORDER|GROUP|BY|LIMIT)\\b"
)
private val CODE_STRING_REGEX = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
private val CODE_NUMBER_REGEX = Regex("\\b\\d+(\\.\\d+)?\\b")
private val XML_TAG_REGEX = Regex("</?[a-zA-Z0-9:_-]+|/?>")
private val XML_ATTR_REGEX = Regex("\\b([a-zA-Z0-9:_-]+)(?=\\s*=)")
private val JSON_KEY_REGEX = Regex("\"([^\"\\\\]|\\\\.)*\"(?=\\s*:)")
private val LOG_LEVEL_REGEX = Regex("\\b(ERROR|FATAL|EXCEPTION|WARN|WARNING|INFO|DEBUG)\\b")

private val ColorKeyword = Color(0xFF7B2CBF)
private val ColorString = Color(0xFF0F7B5A)
private val ColorComment = Color(0xFF8A94A6)
private val ColorNumber = Color(0xFFB45309)
private val ColorTag = Color(0xFF1D4ED8)
private val ColorAttr = Color(0xFF0E7A78)
private val ColorErrorLog = Color(0xFFDC2626)
private val ColorWarnLog = Color(0xFFD97706)
private val ColorInfoLog = Color(0xFF2563EB)

private fun buildHighlightedLine(
    line: String,
    ext: String,
    enableSyntax: Boolean,
    lineMatches: List<IndexedValue<LineSearchMatch>>,
    activeMatchGlobalIdx: Int
): AnnotatedString {
    return buildAnnotatedString {
        append(line)

        if (enableSyntax && line.isNotEmpty() && line.length <= 2000) {
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("--") || trimmed.startsWith("<!--") -> {
                    addStyle(SpanStyle(color = ColorComment), 0, line.length)
                }
                ext == "log" -> {
                    LOG_LEVEL_REGEX.findAll(line).forEach { m ->
                        val c = when (m.value) {
                            "ERROR", "FATAL", "EXCEPTION" -> ColorErrorLog
                            "WARN", "WARNING" -> ColorWarnLog
                            else -> ColorInfoLog
                        }
                        addStyle(SpanStyle(color = c, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                    }
                    CODE_NUMBER_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorNumber), m.range.first, m.range.last + 1)
                    }
                }
                ext in setOf("html", "htm", "xhtml", "xml", "svg") -> {
                    XML_TAG_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorTag, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
                    }
                    XML_ATTR_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorAttr), m.range.first, m.range.last + 1)
                    }
                    CODE_STRING_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorString), m.range.first, m.range.last + 1)
                    }
                }
                ext == "json" -> {
                    CODE_STRING_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorString), m.range.first, m.range.last + 1)
                    }
                    JSON_KEY_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorTag, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
                    }
                    CODE_NUMBER_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorNumber), m.range.first, m.range.last + 1)
                    }
                }
                else -> {
                    CODE_KEYWORD_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorKeyword, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                    }
                    CODE_NUMBER_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorNumber), m.range.first, m.range.last + 1)
                    }
                    CODE_STRING_REGEX.findAll(line).forEach { m ->
                        addStyle(SpanStyle(color = ColorString), m.range.first, m.range.last + 1)
                    }
                    val commentIdx = line.indexOf("//")
                    if (commentIdx >= 0 && !line.substring(0, commentIdx).contains("://")) {
                        addStyle(SpanStyle(color = ColorComment), commentIdx, line.length)
                    }
                }
            }
        }

        // Apply search highlights on top so they always remain super crisp
        for ((globalIdx, m) in lineMatches) {
            val isActive = globalIdx == activeMatchGlobalIdx
            val bg = if (isActive) Color(0xFFFFB74D) else Color(0xFFFFF176)
            addStyle(
                SpanStyle(
                    background = bg,
                    color = Color(0xFF14171F),
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                ),
                m.startInLine.coerceIn(0, line.length),
                m.endExclusiveInLine.coerceIn(0, line.length)
            )
        }
    }
}
