package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FolioAccentBlue
import com.example.ui.theme.FolioAccentBlueSoft
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay

data class MarkdownHeading(
    val index: Int,
    val level: Int,
    val text: String
)

fun extractMarkdownHeadings(markdown: String): List<MarkdownHeading> {
    val blocks = parseMarkdownBlocks(markdown)
    val result = mutableListOf<MarkdownHeading>()
    var idx = 0
    for (b in blocks) {
        if (b is MdBlock.Heading) {
            result.add(MarkdownHeading(index = idx, level = b.level, text = b.text))
            idx++
        }
    }
    return result
}

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val text: String, val indentLevel: Int) : MdBlock
    data class OrderedItem(val number: String, val text: String, val indentLevel: Int) : MdBlock
    data class TaskItem(val checked: Boolean, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

/**
 * Clean native Jetpack Compose Markdown formatter supporting headings (#..####),
 * bold/italic/inline-code/strikethrough/links, bullet & numbered lists, task checklists,
 * blockquotes, fenced code blocks, tables, and dividers.
 */
@Composable
fun MarkdownDocumentView(
    markdown: String,
    modifier: Modifier = Modifier,
    onHeadingPositioned: ((headingIndex: Int, yPx: Float) -> Unit)? = null
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val folioColors = LocalFolioColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onSurface
    val codeBg = folioColors.surfaceSubtle
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current

    SelectionContainer(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (blocks.isEmpty()) {
                Text(
                    text = "（空文档）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = folioColors.inkMuted
                )
            } else {
                var headingOrdinal = 0
                blocks.forEach { block ->
                    when (block) {
                        is MdBlock.Heading -> {
                            val currentHeadingIdx = headingOrdinal++
                            val topGap = when (block.level) {
                                1 -> 6.dp
                                2 -> 10.dp
                                else -> 6.dp
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (onHeadingPositioned != null) {
                                            Modifier.onGloballyPositioned { coords ->
                                                onHeadingPositioned(currentHeadingIdx, coords.positionInParent().y)
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(top = topGap)
                            ) {
                                Text(
                                    text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                    style = when (block.level) {
                                        1 -> MaterialTheme.typography.headlineSmall.copy(
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 30.sp
                                        )
                                        2 -> MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 18.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 26.sp
                                        )
                                        3 -> MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 23.sp
                                        )
                                        else -> MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    color = textColor
                                )
                                if (block.level <= 2) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(
                                        thickness = if (block.level == 1) 1.dp else 0.7.dp,
                                        color = folioColors.hairline
                                    )
                                }
                            }
                        }

                        is MdBlock.Paragraph -> {
                            Text(
                                text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 24.sp
                                ),
                                color = textColor
                            )
                        }

                        is MdBlock.BulletItem -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (block.indentLevel * 16).dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 9.dp, end = 10.dp, start = 4.dp)
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(if (block.indentLevel == 0) textColor.copy(alpha = 0.72f) else folioColors.inkMuted)
                                )
                                Text(
                                    text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp
                                    ),
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is MdBlock.OrderedItem -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (block.indentLevel * 16).dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "${block.number}.",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FolioMonoFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                                )
                                Text(
                                    text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp
                                    ),
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is MdBlock.TaskItem -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp, end = 10.dp)
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (block.checked) FolioAccentBlue else Color.Transparent)
                                        .border(
                                            1.2.dp,
                                            if (block.checked) FolioAccentBlue else folioColors.hairlineStrong,
                                            RoundedCornerShape(5.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (block.checked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "已完成",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp,
                                        textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (block.checked) folioColors.inkMuted else textColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is MdBlock.Quote -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(folioColors.surfaceSubtle)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .height(44.dp)
                                        .background(FolioAccentBlue.copy(alpha = 0.7f))
                                )
                                Text(
                                    text = parseInlineMarkdown(block.text, primaryColor, codeBg),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        lineHeight = 22.sp,
                                        fontStyle = FontStyle.Italic
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }

                        is MdBlock.CodeBlock -> {
                            var copied by remember(block.code) { mutableStateOf(false) }
                            LaunchedEffect(copied) {
                                if (copied) {
                                    delay(1500)
                                    copied = false
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFFF3F5F9),
                                border = BorderStroke(0.8.dp, folioColors.hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = block.language.ifBlank { "CODE" }.uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontFamily = FolioMonoFamily,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = folioColors.inkMuted
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (copied) FolioAccentBlueSoft else Color.White.copy(alpha = 0.88f),
                                            border = BorderStroke(
                                                0.6.dp,
                                                if (copied) FolioAccentBlue.copy(alpha = 0.4f) else folioColors.hairline
                                            ),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    clipboard.setText(AnnotatedString(block.code))
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    copied = true
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                    contentDescription = "复制代码",
                                                    tint = if (copied) FolioAccentBlue else folioColors.inkMuted,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = if (copied) "已复制" else "复制",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = if (copied) FolioAccentBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = block.code,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FolioMonoFamily,
                                            fontSize = 12.5.sp,
                                            lineHeight = 19.sp
                                        ),
                                        color = Color(0xFF1F2633),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    )
                                }
                            }
                        }

                        is MdBlock.Table -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, folioColors.hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    Row(
                                        modifier = Modifier
                                            .background(FolioAccentBlueSoft.copy(alpha = 0.7f))
                                            .border(0.4.dp, folioColors.hairline)
                                    ) {
                                        block.headers.forEach { head ->
                                            Text(
                                                text = head,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = FolioAccentBlue,
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                                            )
                                        }
                                    }
                                    block.rows.forEachIndexed { rIdx, row ->
                                        Row(
                                            modifier = Modifier
                                                .background(
                                                    if (rIdx % 2 == 1) folioColors.surfaceSubtle.copy(alpha = 0.55f)
                                                    else Color.White
                                                )
                                                .border(0.4.dp, folioColors.hairline.copy(alpha = 0.7f))
                                        ) {
                                            for (c in block.headers.indices) {
                                                Text(
                                                    text = row.getOrNull(c).orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = textColor,
                                                    modifier = Modifier
                                                        .width(120.dp)
                                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MdBlock.Divider -> {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = folioColors.hairline,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    if (raw.isBlank()) return emptyList()
    val lines = raw.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block ```
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        // Horizontal rule
        if (trimmed.matches(Regex("^([-*_])\\s*\\1\\s*\\1[\\s\\1]*$"))) {
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        // Headings (# to ######)
        val headingMatch = Regex("^(#{1,6})\\s+(.+)$").find(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length.coerceIn(1, 4)
            val content = headingMatch.groupValues[2].trim().trimEnd('#').trim()
            blocks.add(MdBlock.Heading(level, content))
            i++
            continue
        }

        // Markdown table
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("^\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?$"))) {
            val headers = splitPipeRow(trimmed)
            i += 2
            val tableRows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|")) {
                tableRows.add(splitPipeRow(lines[i].trim()))
                i++
            }
            blocks.add(MdBlock.Table(headers, tableRows))
            continue
        }

        // Blockquote
        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MdBlock.Quote(quoteLines.joinToString("\n")))
            continue
        }

        // Task list item - [x] or - [ ]
        val taskMatch = Regex("^[-*+]\\s+\\[([ xX])]\\s+(.+)$").find(trimmed)
        if (taskMatch != null) {
            blocks.add(
                MdBlock.TaskItem(
                    checked = taskMatch.groupValues[1].equals("x", ignoreCase = true),
                    text = taskMatch.groupValues[2]
                )
            )
            i++
            continue
        }

        // Unordered list item
        val bulletMatch = Regex("^(\\s*)[-*+]\\s+(.+)$").find(line)
        if (bulletMatch != null) {
            val indent = (bulletMatch.groupValues[1].length / 2).coerceIn(0, 3)
            blocks.add(MdBlock.BulletItem(bulletMatch.groupValues[2].trim(), indent))
            i++
            continue
        }

        // Ordered list item
        val orderedMatch = Regex("^(\\s*)(\\d+)\\.\\s+(.+)$").find(line)
        if (orderedMatch != null) {
            val indent = (orderedMatch.groupValues[1].length / 2).coerceIn(0, 3)
            blocks.add(MdBlock.OrderedItem(orderedMatch.groupValues[2], orderedMatch.groupValues[3].trim(), indent))
            i++
            continue
        }

        // Regular paragraph (merge consecutive plain lines)
        val para = mutableListOf(trimmed)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (next.isEmpty() ||
                next.startsWith("#") ||
                next.startsWith("```") ||
                next.startsWith(">") ||
                next.startsWith("- ") ||
                next.startsWith("* ") ||
                next.startsWith("+ ") ||
                next.matches(Regex("^\\d+\\.\\s+.*"))
            ) {
                break
            }
            para.add(next)
            i++
        }
        blocks.add(MdBlock.Paragraph(para.joinToString("\n")))
    }

    return blocks
}

private fun splitPipeRow(line: String): List<String> {
    return line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
}

private val inlineTokenRegex = Regex(
    "(\\*\\*[^*]+\\*\\*|__[^_]+__|~~[^~]+~~|`[^`]+`|\\[[^\\]]+]\\([^)]+\\)|\\*[^*\\n]+\\*)"
)

fun parseInlineMarkdown(
    text: String,
    linkColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in inlineTokenRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            (token.startsWith("**") && token.endsWith("**")) ||
                (token.startsWith("__") && token.endsWith("__")) -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = Color(0xFF7A8291))) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("`") && token.endsWith("`") -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FolioMonoFamily,
                        fontSize = 13.5.sp,
                        background = codeBg,
                        color = Color(0xFFC23A5B)
                    )
                ) {
                    append(" ${token.substring(1, token.length - 1)} ")
                }
            }
            token.startsWith("[") && token.contains("](") -> {
                val label = token.substringAfter("[").substringBefore("](")
                withStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium
                    )
                ) {
                    append(label)
                }
            }
            token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(token.substring(1, token.length - 1))
                }
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
