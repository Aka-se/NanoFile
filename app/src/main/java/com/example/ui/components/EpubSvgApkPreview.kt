package com.example.ui.components

import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.ApkInspectInfo
import com.example.data.EpubAndApkParser
import com.example.data.EpubBook
import com.example.data.FileRepository
import com.example.model.ExtractMode
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SVG_SANDBOX_BASE_URL = "https://svg.folio.invalid/"

/**
 * Clean native Compose EPUB e-book reader with chapter selector, prev/next navigation,
 * adjustable reading font size, and in-chapter keyword search.
 */
@Composable
fun EpubBookPreview(
    file: FileNode,
    onOpenExternal: () -> Unit
) {
    val context = LocalContext.current
    val folioColors = LocalFolioColors.current
    var book by remember(file.id) { mutableStateOf<EpubBook?>(null) }
    var isLoading by remember(file.id) { mutableStateOf(true) }
    var chapterIndex by remember(file.id) { mutableIntStateOf(0) }
    var tocExpanded by remember(file.id) { mutableStateOf(false) }
    var fontSizeSp by remember(file.id) { mutableFloatStateOf(16f) }
    var searchOpen by remember(file.id) { mutableStateOf(false) }
    var searchQuery by remember(file.id) { mutableStateOf("") }
    var activeMatchIdx by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(file.id) {
        isLoading = true
        book = withContext(Dispatchers.IO) {
            EpubAndApkParser.parseEpub(context, file.localPath, file.contentUri)
        }
        chapterIndex = 0
        isLoading = false
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }

    val loaded = book
    if (loaded == null || loaded.chapters.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.MenuBook,
                contentDescription = null,
                tint = folioColors.inkMuted,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text("暂无法解析此 EPUB 电子书", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onOpenExternal) {
                Text("使用其他阅读器打开")
            }
        }
        return
    }

    val safeChapIdx = chapterIndex.coerceIn(0, loaded.chapters.lastIndex)
    val chapter = loaded.chapters[safeChapIdx]
    val listState = rememberLazyListState()
    val matches = remember(chapter.paragraphs, searchQuery) {
        findLineMatches(chapter.paragraphs, searchQuery)
    }

    LaunchedEffect(safeChapIdx) {
        listState.scrollToItem(0)
        activeMatchIdx = 0
    }

    LaunchedEffect(activeMatchIdx, matches) {
        val m = matches.getOrNull(activeMatchIdx)
        if (m != null) {
            listState.animateScrollToItem((m.lineIndex + 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Reader toolbar: Chapter TOC + Font Size + Search
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { tocExpanded = true }
                        .testTag("epub_toc_button"),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, folioColors.hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = "目录章节",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "目录 ${safeChapIdx + 1}/${loaded.chapters.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                FolioDropdownMenu(
                    expanded = tocExpanded,
                    onDismissRequest = { tocExpanded = false },
                    alignment = Alignment.TopStart,
                    headerLabel = loaded.title.take(20),
                    minWidth = 220.dp,
                    maxWidth = 290.dp
                ) {
                    loaded.chapters.take(60).forEach { ch ->
                        FolioDropdownItem(
                            label = ch.title,
                            subtitle = "第 ${ch.index + 1} 章",
                            selected = ch.index == safeChapIdx,
                            onClick = {
                                chapterIndex = ch.index
                                tocExpanded = false
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(13f) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, folioColors.hairline)
                ) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(24f) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, folioColors.hairline)
                ) {
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    },
                    modifier = Modifier.testTag("epub_search_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "章内搜索",
                        tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (searchOpen) {
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    activeMatchIdx = 0
                },
                matchCount = matches.size,
                activeMatchIndex = activeMatchIdx.coerceIn(0, (matches.size - 1).coerceAtLeast(0)),
                onPrevMatch = {
                    if (matches.isNotEmpty()) {
                        activeMatchIdx = if (activeMatchIdx <= 0) matches.lastIndex else activeMatchIdx - 1
                    }
                },
                onNextMatch = {
                    if (matches.isNotEmpty()) {
                        activeMatchIdx = (activeMatchIdx + 1) % matches.size
                    }
                },
                onClose = {
                    searchOpen = false
                    searchQuery = ""
                }
            )
        }

        // Editorial warm paper reading canvas
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFFFDFBF7),
            border = BorderStroke(1.dp, Color(0xFFEAE3D5))
        ) {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "chapter_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 28.sp
                                ),
                                color = Color(0xFF1E1B16)
                            )
                            if (!loaded.author.isNullOrBlank()) {
                                Text(
                                    text = "${loaded.title} · ${loaded.author}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF8C7E6A)
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = Color(0xFFE7DEC9),
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                    itemsIndexed(chapter.paragraphs, key = { idx, _ -> "p_$idx" }) { pIdx, para ->
                        val q = searchQuery.trim()
                        val display = remember(para, q) {
                            if (q.isEmpty()) {
                                buildAnnotatedString { append(para) }
                            } else {
                                buildAnnotatedString {
                                    append(para)
                                    var pos = 0
                                    while (pos <= para.length - q.length) {
                                        val hit = para.indexOf(q, startIndex = pos, ignoreCase = true)
                                        if (hit < 0) break
                                        addStyle(
                                            SpanStyle(background = Color(0xFFFFE082), fontWeight = FontWeight.SemiBold),
                                            hit,
                                            hit + q.length
                                        )
                                        pos = hit + q.length
                                    }
                                }
                            }
                        }
                        Text(
                            text = display,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.68f).sp
                            ),
                            color = Color(0xFF2B261E)
                        )
                    }

                    item(key = "chapter_footer_nav") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { if (safeChapIdx > 0) chapterIndex = safeChapIdx - 1 },
                                enabled = safeChapIdx > 0
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("上一章")
                            }
                            Text(
                                text = "${safeChapIdx + 1} / ${loaded.chapters.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8C7E6A)
                            )
                            TextButton(
                                onClick = { if (safeChapIdx < loaded.chapters.lastIndex) chapterIndex = safeChapIdx + 1 },
                                enabled = safeChapIdx < loaded.chapters.lastIndex
                            ) {
                                Text("下一章")
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sandboxed SVG vector graphic renderer (scripts & external URLs stripped, offline non-JS WebView)
 * with Vector / SVG Source toggle and in-source keyword search.
 */
@Composable
fun SvgFilePreview(
    file: FileNode,
    repository: FileRepository
) {
    val folioColors = LocalFolioColors.current
    val context = LocalContext.current
    var rawSvg by remember(file.id) { mutableStateOf<String?>(null) }
    var showVector by remember(file.id) { mutableStateOf(true) }
    var darkCanvas by remember(file.id) { mutableStateOf(false) }
    var searchOpen by remember(file.id) { mutableStateOf(false) }
    var searchQuery by remember(file.id) { mutableStateOf("") }
    var activeMatchIdx by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(file.id) {
        rawSvg = repository.readHtmlContent(file)
    }

    val loaded = rawSvg
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    val lines = remember(loaded) { loaded.lines() }
    val matches = remember(lines, searchQuery) { findLineMatches(lines, searchQuery) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.8.dp, folioColors.hairline, RoundedCornerShape(10.dp))
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SvgModePill(label = "矢量预览", selected = showVector, onClick = { showVector = true })
                SvgModePill(label = "SVG 源码", selected = !showVector, onClick = { showVector = false })
            }

            if (showVector) {
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { darkCanvas = !darkCanvas },
                    shape = RoundedCornerShape(9.dp),
                    color = if (darkCanvas) Color(0xFF1C222D) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, folioColors.hairline)
                ) {
                    Text(
                        text = if (darkCanvas) "深色底板" else "浅色底板",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (darkCanvas) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "搜索 SVG 源码",
                        tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (!showVector && searchOpen) {
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    activeMatchIdx = 0
                },
                matchCount = matches.size,
                activeMatchIndex = activeMatchIdx.coerceIn(0, (matches.size - 1).coerceAtLeast(0)),
                onPrevMatch = {
                    if (matches.isNotEmpty()) {
                        activeMatchIdx = if (activeMatchIdx <= 0) matches.lastIndex else activeMatchIdx - 1
                    }
                },
                onNextMatch = {
                    if (matches.isNotEmpty()) {
                        activeMatchIdx = (activeMatchIdx + 1) % matches.size
                    }
                },
                onClose = {
                    searchOpen = false
                    searchQuery = ""
                }
            )
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (showVector && darkCanvas) Color(0xFF181D26) else Color.White,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            if (showVector) {
                val safeHtml = remember(loaded) { EpubAndApkParser.sanitizeSvgForSandbox(loaded) }
                val webViewHolder = remember { mutableStateOf<WebView?>(null) }

                DisposableEffect(Unit) {
                    onDispose {
                        webViewHolder.value?.apply {
                            stopLoading()
                            loadUrl("about:blank")
                            destroy()
                        }
                        webViewHolder.value = null
                    }
                }

                AndroidView(
                    factory = {
                        WebView(context).apply {
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.domStorageEnabled = false
                            settings.blockNetworkLoads = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                            }
                            loadDataWithBaseURL(SVG_SANDBOX_BASE_URL, safeHtml, "text/html", "UTF-8", null)
                            webViewHolder.value = this
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("svg_sandbox_webview")
                )
            } else {
                HighlightedCodeViewer(
                    text = loaded,
                    extension = "svg",
                    showLineNumbers = true,
                    enableSyntaxHighlight = true,
                    searchQuery = searchQuery,
                    matches = matches,
                    activeMatchIndex = activeMatchIdx
                )
            }
        }
    }
}

@Composable
private fun SvgModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Read-only Android APK Inspector card (zero install permissions):
 * Displays app icon, app name, version, package name, target/min SDK, requested permissions,
 * a toggle to inspect inner ZIP archive contents, and a system open handoff button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApkFilePreview(
    file: FileNode,
    repository: FileRepository,
    onOpenExternal: () -> Unit,
    onExtractArchive: (FileNode, ExtractMode, String?) -> Unit,
    onPreviewInnerFile: (FileNode) -> Unit
) {
    val context = LocalContext.current
    val folioColors = LocalFolioColors.current
    var info by remember(file.id) { mutableStateOf<ApkInspectInfo?>(null) }
    var isLoading by remember(file.id) { mutableStateOf(true) }
    var showInnerArchive by remember(file.id) { mutableStateOf(false) }

    LaunchedEffect(file.id) {
        isLoading = true
        info = withContext(Dispatchers.IO) {
            EpubAndApkParser.inspectApk(context, file.localPath, file.contentUri)
        }
        isLoading = false
    }

    if (showInnerArchive) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(folioColors.surfaceSubtle)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APK 内部包结构",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = { showInnerArchive = false }) {
                    Text("返回应用信息")
                }
            }
            ZipArchivePreview(
                file = file,
                repository = repository,
                onExtractArchive = onExtractArchive,
                onPreviewInnerFile = onPreviewInnerFile
            )
        }
        return
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }

    val loaded = info
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero App Identity Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apk_inspect_card")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFEBF7EE),
                        border = BorderStroke(0.75.dp, Color(0xFFC8E9D0)),
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (loaded?.iconBitmap != null) {
                                Image(
                                    bitmap = loaded.iconBitmap.asImageBitmap(),
                                    contentDescription = loaded.appName,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Android,
                                    contentDescription = null,
                                    tint = Color(0xFF2A9D5C),
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = loaded?.appName ?: file.name.substringBeforeLast('.'),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (loaded != null) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = Color(0xFFEBF7EE)
                            ) {
                                Text(
                                    text = "v${loaded.versionName} (${loaded.versionCode})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFF1F7A46),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = folioColors.hairline)

                ApkInfoLine("应用包名", loaded?.packageName ?: "无法解析包名")
                ApkInfoLine("安装包大小", FileFormatting.formatSize(file.sizeBytes))
                if (loaded?.minSdk != null || loaded?.targetSdk != null) {
                    ApkInfoLine(
                        "兼容版本",
                        "最低 API ${loaded.minSdk ?: "未知"} · 目标 API ${loaded.targetSdk ?: "未知"}"
                    )
                }
                ApkInfoLine("修改时间", FileFormatting.formatFullDate(file.lastModified))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenExternal,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("使用系统打开")
                    }
                    Surface(
                        onClick = { showInnerArchive = true },
                        shape = RoundedCornerShape(12.dp),
                        color = folioColors.surfaceSubtle,
                        border = BorderStroke(0.8.dp, folioColors.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "查包内文件",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Permissions Inspection Card
        if (loaded != null && loaded.permissions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, folioColors.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "声明权限 (${loaded.permissions.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        loaded.permissions.forEach { perm ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = folioColors.surfaceSubtle,
                                border = BorderStroke(0.6.dp, folioColors.hairline)
                            ) {
                                Text(
                                    text = perm,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
private fun ApkInfoLine(label: String, value: String) {
    val folioColors = LocalFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = folioColors.inkMuted,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
