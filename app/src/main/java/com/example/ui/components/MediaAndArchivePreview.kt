package com.example.ui.components

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.ArchiveListingResult
import com.example.data.FileRepository
import com.example.model.ExtractMode
import com.example.model.FileFormatting
import com.example.model.FileNode
import com.example.ui.theme.FolioAccentBlue
import com.example.ui.theme.FolioAccentBlueSoft
import com.example.ui.theme.FolioMonoFamily
import com.example.ui.theme.LocalFolioColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private val ArchiveAmber = Color(0xFFB56E18)
private val ArchiveAmberSoft = Color(0xFFFFF5E8)
private val MediaViolet = Color(0xFF5D50D6)
private val MediaVioletSoft = Color(0xFFF1EFFE)

/**
 * Multi-format archive inspector (ZIP/7Z/TAR/TGZ/GZ/RAR/APK/JAR) with Windows GBK support,
 * password prompt for encrypted archives, extract mode popover, and 1-tap single-entry inline preview.
 */
@Composable
fun ZipArchivePreview(
    file: FileNode,
    repository: FileRepository,
    onExtractArchive: (FileNode, ExtractMode, String?) -> Unit,
    onPreviewInnerFile: (FileNode) -> Unit = {}
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var listing by remember(file.id) { mutableStateOf<ArchiveListingResult?>(null) }
    var activePassword by remember(file.id) { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember(file.id) { mutableStateOf(false) }
    var extractMenuExpanded by remember(file.id) { mutableStateOf(false) }
    var pendingExtractMode by remember(file.id) { mutableStateOf<ExtractMode?>(null) }
    var openingEntryName by remember(file.id) { mutableStateOf<String?>(null) }
    var entryError by remember(file.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.id, activePassword) {
        listing = null
        listing = repository.listArchiveEntries(file, activePassword)
    }

    val loaded = listing
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        return
    }

    val entries = loaded.entries
    val fileCount = remember(entries) { entries.count { !it.isDirectory } }
    val dirCount = remember(entries) { entries.count { it.isDirectory } }
    val totalUnpacked = remember(entries) { entries.sumOf { it.sizeBytes } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Editorial summary card with Extract Mode popover
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ArchiveAmberSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (loaded.isEncrypted) Icons.Rounded.Lock else Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = ArchiveAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${loaded.formatLabel} 压缩包 · 共 ${entries.size} 项",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = buildString {
                            if (loaded.isEncrypted) append("已加密 · ")
                            if (dirCount > 0) append("$dirCount 目录 · ")
                            append("$fileCount 文件")
                            if (totalUnpacked > 0L) append(" · 约 ${FileFormatting.formatSize(totalUnpacked)}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            extractMenuExpanded = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("zip_extract_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Unarchive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "解压",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    FolioDropdownMenu(
                        expanded = extractMenuExpanded,
                        onDismissRequest = { extractMenuExpanded = false },
                        alignment = Alignment.TopEnd,
                        headerLabel = "选择解压方式"
                    ) {
                        FolioDropdownItem(
                            label = "解压到同名文件夹",
                            subtitle = "保持当前目录整洁（推荐）",
                            leadingIcon = Icons.Rounded.CreateNewFolder,
                            onClick = {
                                extractMenuExpanded = false
                                if (loaded.isEncrypted && activePassword.isNullOrEmpty()) {
                                    pendingExtractMode = ExtractMode.SUBFOLDER
                                    showPasswordDialog = true
                                } else {
                                    onExtractArchive(file, ExtractMode.SUBFOLDER, activePassword)
                                }
                            }
                        )
                        FolioDropdownItem(
                            label = "解压到当前目录",
                            subtitle = "直接释放到压缩包所在目录",
                            leadingIcon = Icons.Rounded.FolderOpen,
                            onClick = {
                                extractMenuExpanded = false
                                if (loaded.isEncrypted && activePassword.isNullOrEmpty()) {
                                    pendingExtractMode = ExtractMode.CURRENT_DIR
                                    showPasswordDialog = true
                                } else {
                                    onExtractArchive(file, ExtractMode.CURRENT_DIR, activePassword)
                                }
                            }
                        )
                        FolioDropdownItem(
                            label = "解压到指定位置…",
                            subtitle = "自由选择目标目录",
                            leadingIcon = Icons.Rounded.DriveFileMove,
                            onClick = {
                                extractMenuExpanded = false
                                if (loaded.isEncrypted && activePassword.isNullOrEmpty()) {
                                    pendingExtractMode = ExtractMode.PICK_DESTINATION
                                    showPasswordDialog = true
                                } else {
                                    onExtractArchive(file, ExtractMode.PICK_DESTINATION, activePassword)
                                }
                            }
                        )
                    }
                }
            }
        }

        if (entryError != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFFFF1F2),
                border = BorderStroke(0.75.dp, Color(0xFFFECDD3))
            ) {
                Text(
                    text = entryError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFBE123C),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Virtualized archive entries card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            if (loaded.errorMessage != null && entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (loaded.requiresPasswordToList) Icons.Rounded.Lock else Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = ArchiveAmber,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = loaded.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (loaded.requiresPasswordToList) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(onClick = { showPasswordDialog = true }) {
                            Text("输入解压密码")
                        }
                    }
                }
            } else if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "压缩包为空",
                        style = MaterialTheme.typography.bodyMedium,
                        color = folioColors.inkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("zip_entries_list"),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    item(key = "hint_bar") {
                        Text(
                            text = "点按任意文件可免全量解压直接预览",
                            style = MaterialTheme.typography.labelSmall,
                            color = folioColors.inkMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    items(entries, key = { "${it.isDirectory}:${it.name}" }) { entry ->
                        val depth = entry.name.count { it == '/' }.coerceAtMost(5)
                        val shortName = entry.name.substringAfterLast('/')
                        val isOpening = openingEntryName == entry.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !entry.isDirectory && openingEntryName == null) {
                                    entryError = null
                                    if (entry.isEncrypted && activePassword.isNullOrEmpty()) {
                                        showPasswordDialog = true
                                    } else {
                                        openingEntryName = entry.name
                                        scope.launch {
                                            val res = repository.extractSingleArchiveEntryToNode(file, entry.name, activePassword)
                                            openingEntryName = null
                                            if (res.isSuccess) {
                                                res.getOrNull()?.let { onPreviewInnerFile(it) }
                                            } else {
                                                entryError = res.exceptionOrNull()?.message ?: "无法预览该条目"
                                            }
                                        }
                                    }
                                }
                                .padding(
                                    start = (14 + depth * 14).dp,
                                    end = 14.dp,
                                    top = 9.dp,
                                    bottom = 9.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when {
                                    entry.isDirectory -> Icons.Rounded.Folder
                                    entry.isEncrypted -> Icons.Rounded.Lock
                                    else -> Icons.Rounded.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = if (entry.isDirectory || entry.isEncrypted) ArchiveAmber else folioColors.inkMuted,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shortName.ifBlank { entry.name },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (entry.isDirectory) FontWeight.Medium else FontWeight.Normal,
                                        fontSize = 13.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (depth > 0) {
                                    Text(
                                        text = entry.name.substringBeforeLast('/'),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = folioColors.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isOpening) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else if (!entry.isDirectory) {
                                if (entry.sizeBytes > 0L) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = FileFormatting.formatSize(entry.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                                        color = folioColors.inkMuted
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = "快速预览",
                                    tint = folioColors.inkMuted.copy(alpha = 0.65f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = folioColors.hairline.copy(alpha = 0.65f),
                            modifier = Modifier.padding(start = (14 + depth * 14).dp, end = 14.dp)
                        )
                    }
                }
            }
        }
    }

    if (showPasswordDialog) {
        var pwdText by remember { mutableStateOf(activePassword.orEmpty()) }
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                pendingExtractMode = null
            },
            title = { Text("输入压缩包密码") },
            text = {
                OutlinedTextField(
                    value = pwdText,
                    onValueChange = { pwdText = it },
                    singleLine = true,
                    label = { Text("解压密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        activePassword = pwdText
                        showPasswordDialog = false
                        val mode = pendingExtractMode
                        pendingExtractMode = null
                        if (mode != null) {
                            onExtractArchive(file, mode, pwdText)
                        }
                    },
                    enabled = pwdText.isNotEmpty()
                ) {
                    Text("确认")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPasswordDialog = false
                    pendingExtractMode = null
                }) {
                    Text("取消")
                }
            }
        )
    }
}

/**
 * Built-in inline Video & Audio player with auto-pause when swiping away in HorizontalPager.
 */
@Composable
fun MediaFilePreview(
    file: FileNode,
    repository: FileRepository,
    isActivePage: Boolean
) {
    val isVideo = remember(file.id) { FileFormatting.isVideoFile(file.name, file.mimeType) }
    val mediaUri = remember(file.id) {
        when {
            file.localPath != null -> Uri.fromFile(File(file.localPath))
            file.contentUri != null -> file.contentUri
            else -> repository.getShareableUri(file)
        }
    }

    if (mediaUri == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("无法加载媒体文件", color = LocalFolioColors.current.inkMuted)
        }
        return
    }

    if (isVideo) {
        VideoFilePlayer(
            file = file,
            mediaUri = mediaUri,
            isActivePage = isActivePage
        )
    } else {
        AudioFilePlayer(
            file = file,
            mediaUri = mediaUri,
            isActivePage = isActivePage
        )
    }
}

@Composable
private fun VideoFilePlayer(
    file: FileNode,
    mediaUri: Uri,
    isActivePage: Boolean
) {
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current
    var videoViewRef by remember(file.id) { mutableStateOf<VideoView?>(null) }
    var isPrepared by remember(file.id) { mutableStateOf(false) }
    var isPlaying by remember(file.id) { mutableStateOf(false) }
    var hasError by remember(file.id) { mutableStateOf(false) }
    var durationMs by remember(file.id) { mutableIntStateOf(0) }
    var positionMs by remember(file.id) { mutableIntStateOf(0) }
    var showOverlayControls by remember(file.id) { mutableStateOf(true) }
    var isScrubbing by remember(file.id) { mutableStateOf(false) }
    var scrubFraction by remember(file.id) { mutableFloatStateOf(0f) }

    // Auto-pause when user swipes away in HorizontalPager
    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            videoViewRef?.let { vv ->
                if (vv.isPlaying) {
                    vv.pause()
                    isPlaying = false
                    showOverlayControls = true
                }
            }
        }
    }

    // Periodic progress ticker while playing
    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            videoViewRef?.let { vv ->
                if (!isScrubbing) {
                    positionMs = vv.currentPosition.coerceAtLeast(0)
                }
            }
            delay(250)
        }
    }

    DisposableEffect(file.id) {
        onDispose {
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {
            }
            videoViewRef = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .shadow(12.dp, RoundedCornerShape(20.dp), ambientColor = Color(0x22101828)),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0E1117),
            border = BorderStroke(0.8.dp, folioColors.hairline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showOverlayControls = !showOverlayControls
                    },
                contentAlignment = Alignment.Center
            ) {
                if (hasError) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "该视频编码暂不支持内置播放，请点击底部「打开」",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(mediaUri)
                                setOnPreparedListener { mp ->
                                    isPrepared = true
                                    durationMs = mp.duration.coerceAtLeast(0)
                                    // Show first frame immediately instead of black screen
                                    seekTo(1)
                                }
                                setOnCompletionListener {
                                    isPlaying = false
                                    positionMs = durationMs
                                    showOverlayControls = true
                                }
                                setOnErrorListener { _, _, _ ->
                                    hasError = true
                                    isPlaying = false
                                    true
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (!isPrepared) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Minimalist frosted center play/pause toggle
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isPrepared && (showOverlayControls || !isPlaying),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                videoViewRef?.let { vv ->
                                    if (vv.isPlaying) {
                                        vv.pause()
                                        isPlaying = false
                                    } else {
                                        if (positionMs >= durationMs - 200 && durationMs > 0) {
                                            vv.seekTo(0)
                                            positionMs = 0
                                        }
                                        vv.start()
                                        isPlaying = true
                                        showOverlayControls = false
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("video_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "暂停视频" else "播放视频",
                                    tint = Color(0xFF14171F),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!hasError && isPrepared) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.9.dp, folioColors.hairline)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    val progress = if (durationMs > 0) {
                        if (isScrubbing) scrubFraction else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Slider(
                        value = progress,
                        onValueChange = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                            positionMs = (fraction * durationMs).toInt()
                        },
                        onValueChangeFinished = {
                            val seekTarget = (scrubFraction * durationMs).toInt()
                            videoViewRef?.seekTo(seekTarget)
                            positionMs = seekTarget
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = FolioAccentBlue,
                            activeTrackColor = FolioAccentBlue,
                            inactiveTrackColor = folioColors.hairlineStrong
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatMediaTime(positionMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                            color = folioColors.inkMuted
                        )
                        Text(
                            text = file.extension.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = FolioAccentBlue
                        )
                        Text(
                            text = formatMediaTime(durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                            color = folioColors.inkMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioFilePlayer(
    file: FileNode,
    mediaUri: Uri,
    isActivePage: Boolean
) {
    val context = LocalContext.current
    val folioColors = LocalFolioColors.current
    val haptics = LocalHapticFeedback.current

    var player by remember(file.id) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(file.id) { mutableStateOf(false) }
    var isPlaying by remember(file.id) { mutableStateOf(false) }
    var hasError by remember(file.id) { mutableStateOf(false) }
    var durationMs by remember(file.id) { mutableIntStateOf(0) }
    var positionMs by remember(file.id) { mutableIntStateOf(0) }
    var isScrubbing by remember(file.id) { mutableStateOf(false) }
    var scrubFraction by remember(file.id) { mutableFloatStateOf(0f) }

    DisposableEffect(file.id) {
        val mp = MediaPlayer()
        try {
            mp.setDataSource(context, mediaUri)
            mp.setOnPreparedListener { prepared ->
                isPrepared = true
                durationMs = prepared.duration.coerceAtLeast(0)
            }
            mp.setOnCompletionListener {
                isPlaying = false
                positionMs = durationMs
            }
            mp.setOnErrorListener { _, _, _ ->
                hasError = true
                isPlaying = false
                true
            }
            mp.prepareAsync()
            player = mp
        } catch (_: Exception) {
            hasError = true
            try {
                mp.release()
            } catch (_: Exception) {
            }
        }

        onDispose {
            try {
                if (mp.isPlaying) mp.stop()
                mp.release()
            } catch (_: Exception) {
            }
            player = null
        }
    }

    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            player?.let { mp ->
                if (isPrepared && mp.isPlaying) {
                    mp.pause()
                    isPlaying = false
                }
            }
        }
    }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            player?.let { mp ->
                if (!isScrubbing) {
                    positionMs = try {
                        mp.currentPosition.coerceAtLeast(0)
                    } catch (_: Exception) {
                        positionMs
                    }
                }
            }
            delay(250)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(folioColors.surfaceSubtle)
            .padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x1E141C2B)),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, folioColors.hairline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Luminous frosted disc medallion
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(MediaVioletSoft, FolioAccentBlueSoft)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MediaViolet,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = file.name.substringBeforeLast('.').ifBlank { file.name },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${file.extension.uppercase(Locale.ROOT)} 音频 · ${FileFormatting.formatSize(file.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = folioColors.inkMuted
                )

                Spacer(modifier = Modifier.height(20.dp))

                if (hasError) {
                    Text(
                        text = "音频暂不支持内置解码，可点击底部「打开」",
                        style = MaterialTheme.typography.bodySmall,
                        color = folioColors.inkMuted
                    )
                } else if (!isPrepared) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                } else {
                    val progress = if (durationMs > 0) {
                        if (isScrubbing) scrubFraction else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Slider(
                        value = progress,
                        onValueChange = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                            positionMs = (fraction * durationMs).toInt()
                        },
                        onValueChangeFinished = {
                            val target = (scrubFraction * durationMs).toInt()
                            player?.seekTo(target)
                            positionMs = target
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MediaViolet,
                            activeTrackColor = MediaViolet,
                            inactiveTrackColor = folioColors.hairlineStrong
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMediaTime(positionMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                            color = folioColors.inkMuted
                        )
                        Text(
                            text = formatMediaTime(durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FolioMonoFamily),
                            color = folioColors.inkMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val target = (positionMs - 10_000).coerceAtLeast(0)
                                player?.seekTo(target)
                                positionMs = target
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = "快退 10 秒",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                player?.let { mp ->
                                    if (mp.isPlaying) {
                                        mp.pause()
                                        isPlaying = false
                                    } else {
                                        if (positionMs >= durationMs - 200 && durationMs > 0) {
                                            mp.seekTo(0)
                                            positionMs = 0
                                        }
                                        mp.start()
                                        isPlaying = true
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("audio_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "暂停音频" else "播放音频",
                                    tint = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val target = (positionMs + 10_000).coerceAtMost(durationMs)
                                player?.seekTo(target)
                                positionMs = target
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = "快进 10 秒",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatMediaTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
