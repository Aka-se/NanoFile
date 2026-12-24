package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.FileRepository
import com.example.model.FileNode
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors

private const val SANDBOX_BASE_URL = "https://local.folio.invalid/"

/**
 * Dedicated HTML / XHTML / MHTML previewer with:
 * - Sandboxed WebView rendering (offline, no file:// or content:// access, scripts disabled by default)
 * - Optional per-document script toggle for trusted interactive HTML reports (still isolated from filesystem/network)
 * - Clean Source Code viewer & inline HTML source editor
 */
@Composable
fun HtmlFilePreview(
    file: FileNode,
    repository: FileRepository,
    onSave: (String) -> Unit
) {
    val folioColors = LocalFolioColors.current
    val context = LocalContext.current

    var htmlContent by remember(file.id) { mutableStateOf<String?>(null) }
    var showRenderedView by remember(file.id) { mutableStateOf(true) }
    var enableInteractiveScripts by remember(file.id) { mutableStateOf(false) }
    var isEditing by remember(file.id) { mutableStateOf(false) }
    var draftText by remember(file.id) { mutableStateOf("") }
    var searchOpen by remember(file.id) { mutableStateOf(false) }
    var searchQuery by remember(file.id) { mutableStateOf("") }
    var activeMatchIdx by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(file.id) {
        val loaded = repository.readHtmlContent(file)
        htmlContent = loaded
        draftText = loaded
    }

    val loaded = htmlContent
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    val sourceLines = remember(loaded) { loaded.lines() }
    val sourceMatches = remember(sourceLines, searchQuery) { findLineMatches(sourceLines, searchQuery) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp)
    ) {
        // Top control bar: 网页渲染 / 源码 + 安全模式开关 + 编辑
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isEditing) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, folioColors.hairline, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HtmlModePill(
                        label = "网页渲染",
                        selected = showRenderedView,
                        onClick = { showRenderedView = true },
                        tag = "html_render_tab"
                    )
                    HtmlModePill(
                        label = "源码",
                        selected = !showRenderedView,
                        onClick = { showRenderedView = false },
                        tag = "html_source_tab"
                    )
                }
            } else {
                Text(
                    text = "编辑 HTML · ${draftText.lines().size} 行",
                    style = MaterialTheme.typography.labelMedium,
                    color = folioColors.inkMuted
                )
            }

            if (isEditing) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        draftText = loaded
                        isEditing = false
                    }) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            onSave(draftText)
                            htmlContent = draftText
                            isEditing = false
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存")
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showRenderedView) {
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { enableInteractiveScripts = !enableInteractiveScripts }
                                .testTag("html_script_toggle"),
                            shape = RoundedCornerShape(9.dp),
                            color = if (enableInteractiveScripts) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                0.75.dp,
                                if (enableInteractiveScripts) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                } else {
                                    folioColors.hairline
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (enableInteractiveScripts) Icons.Rounded.Code else Icons.Rounded.Shield,
                                    contentDescription = if (enableInteractiveScripts) "已启用离线脚本" else "安全渲染模式",
                                    tint = if (enableInteractiveScripts) MaterialTheme.colorScheme.primary else Color(0xFF0E7A78),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (enableInteractiveScripts) "脚本已开" else "安全渲染",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (enableInteractiveScripts) MaterialTheme.colorScheme.primary else Color(0xFF0E7A78)
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) searchQuery = ""
                            },
                            modifier = Modifier.testTag("html_source_search_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "查找 HTML 源码",
                                tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    TextButton(onClick = { isEditing = true }) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("编辑")
                    }
                }
            }
        }

        if (!isEditing && !showRenderedView && searchOpen) {
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    activeMatchIdx = 0
                },
                matchCount = sourceMatches.size,
                activeMatchIndex = activeMatchIdx.coerceIn(0, (sourceMatches.size - 1).coerceAtLeast(0)),
                onPrevMatch = {
                    if (sourceMatches.isNotEmpty()) {
                        activeMatchIdx = if (activeMatchIdx <= 0) sourceMatches.lastIndex else activeMatchIdx - 1
                    }
                },
                onNextMatch = {
                    if (sourceMatches.isNotEmpty()) {
                        activeMatchIdx = (activeMatchIdx + 1) % sourceMatches.size
                    }
                },
                onClose = {
                    searchOpen = false
                    searchQuery = ""
                },
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            when {
                isEditing -> {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FolioMonoFamily,
                            lineHeight = 22.sp
                        )
                    )
                }
                showRenderedView -> {
                    if (loaded.isBlank()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = folioColors.inkMuted,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text("空 HTML 网页文档", color = folioColors.inkMuted)
                            }
                        }
                    } else {
                        SandboxedHtmlWebView(
                            html = loaded,
                            scriptsEnabled = enableInteractiveScripts,
                            onOpenExternalHttpLink = { url ->
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    context.startActivity(intent)
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("html_sandbox_webview")
                        )
                    }
                }
                else -> {
                    HighlightedCodeViewer(
                        text = loaded,
                        extension = "html",
                        showLineNumbers = true,
                        enableSyntaxHighlight = true,
                        searchQuery = searchQuery,
                        matches = sourceMatches,
                        activeMatchIndex = activeMatchIdx
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedHtmlWebView(
    html: String,
    scriptsEnabled: Boolean,
    onOpenExternalHttpLink: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val webViewHolder = remember { mutableStateOf<WebView?>(null) }
    val lastRenderedKey = remember { mutableStateOf("") }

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

    val wrappedHtml = remember(html) { ensureMobileViewport(html) }
    val renderKey = remember(wrappedHtml, scriptsEnabled) {
        "${wrappedHtml.hashCode()}:$scriptsEnabled"
    }

    AndroidView(
        factory = {
            WebView(context).apply {
                setBackgroundColor(AndroidColor.WHITE)
                applyStrictSandboxSettings(settings, scriptsEnabled)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return true
                        val scheme = uri.scheme?.lowercase() ?: return true
                        // Allow in-document hash links on our inert sandbox origin
                        if (uri.toString().startsWith("$SANDBOX_BASE_URL#")) {
                            return false
                        }
                        // Only allow user-tapped http/https links to open externally; strictly block file/content/javascript/intent
                        if ((scheme == "http" || scheme == "https") && request.hasGesture()) {
                            onOpenExternalHttpLink(uri.toString())
                        }
                        return true
                    }
                }
                loadDataWithBaseURL(SANDBOX_BASE_URL, wrappedHtml, "text/html", "UTF-8", null)
                lastRenderedKey.value = renderKey
                webViewHolder.value = this
            }
        },
        update = { webView ->
            if (lastRenderedKey.value != renderKey) {
                applyStrictSandboxSettings(webView.settings, scriptsEnabled)
                webView.loadDataWithBaseURL(SANDBOX_BASE_URL, wrappedHtml, "text/html", "UTF-8", null)
                lastRenderedKey.value = renderKey
            }
        },
        modifier = modifier
    )
}

@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled")
private fun applyStrictSandboxSettings(settings: WebSettings, scriptsEnabled: Boolean) {
    settings.javaScriptEnabled = scriptsEnabled
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.allowFileAccessFromFileURLs = false
    settings.allowUniversalAccessFromFileURLs = false
    settings.domStorageEnabled = false
    settings.databaseEnabled = false
    settings.setGeolocationEnabled(false)
    settings.blockNetworkLoads = true
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(false)
    settings.cacheMode = WebSettings.LOAD_NO_CACHE
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.defaultTextEncodingName = "UTF-8"
}

/**
 * Ensures desktop-exported HTML documents scale gracefully on mobile screens without tiny text.
 */
private fun ensureMobileViewport(rawHtml: String): String {
    val lower = rawHtml.lowercase()
    if (lower.contains("name=\"viewport\"") || lower.contains("name='viewport'")) {
        return rawHtml
    }
    val viewportMeta = """<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=4.0">"""
    val headIdx = lower.indexOf("<head>")
    return if (headIdx >= 0) {
        val insertPos = headIdx + "<head>".length
        rawHtml.substring(0, insertPos) + viewportMeta + rawHtml.substring(insertPos)
    } else if (lower.contains("<html")) {
        rawHtml
    } else {
        """<!DOCTYPE html><html><head><meta charset="UTF-8">$viewportMeta<style>body{font-family:sans-serif;line-height:1.65;padding:16px;color:#1F2633;word-break:break-word;}img,table,pre{max-width:100%;height:auto;}</style></head><body>$rawHtml</body></html>"""
    }
}

@Composable
private fun HtmlModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(tag),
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
