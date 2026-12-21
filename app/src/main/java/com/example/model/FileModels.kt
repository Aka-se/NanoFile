package com.example.model

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StorageSource {
    WORKSPACE,
    DEVICE_STORAGE,
    SAF_MOUNT
}

data class StorageShortcut(
    val id: String,
    val title: String,
    val subtitle: String,
    val path: String
)

enum class FileCategory(val label: String) {
    ALL("全部"),
    IMAGE("图片"),
    PDF("PDF"),
    OFFICE("办公"),
    TEXT("文档"),
    TABLE("表格"),
    CAD("图纸"),
    MEDIA("影音"),
    ARCHIVE("压缩包"),
    OTHER("其他")
}

enum class QuickFilter(val label: String) {
    NONE("不限"),
    RECENT_7D("近7天"),
    LARGE_10MB("大文件")
}

data class ZipEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long
)

enum class SortOption(val label: String, val shortLabel: String) {
    NEWEST("最新修改优先", "最新"),
    OLDEST("最早修改优先", "最早"),
    NAME_ASC("名称 A → Z", "名称正序"),
    NAME_DESC("名称 Z → A", "名称倒序"),
    SIZE_DESC("文件从大到小", "大小")
}

enum class SearchScope(val label: String, val shortLabel: String) {
    CURRENT_FOLDER("仅当前目录", "当前目录"),
    CURRENT_PROJECT("当前项目(含子目录)", "当前项目"),
    ALL_LOCATIONS("全部工作区与挂载目录", "全部目录")
}

enum class DockViewMode {
    DIRECTORY,
    CONTENT
}

enum class LayoutMode {
    GRID,
    LIST
}

enum class NavDirection {
    ENTER,
    EXIT,
    LATERAL,
    NONE
}

data class FolderPeekItem(
    val id: String,
    val name: String,
    val category: FileCategory,
    val localPath: String? = null,
    val contentUri: Uri? = null,
    val snippet: String? = null,
    val isSubfolder: Boolean = false,
    val sizeBytes: Long = 0L
)

data class FolderSummary(
    val totalItems: Int,
    val subfolderCount: Int,
    val imageCount: Int,
    val pdfCount: Int,
    val docCount: Int,
    val tableCount: Int,
    val peekItems: List<FolderPeekItem>,
    val categoryTag: String
) {
    fun breakdownText(): String {
        if (totalItems == 0) return "空文件夹"
        val parts = mutableListOf<String>()
        if (subfolderCount > 0) parts.add("${subfolderCount} 目录")
        if (imageCount > 0) parts.add("${imageCount} 图")
        if (pdfCount > 0) parts.add("${pdfCount} PDF")
        if (tableCount > 0) parts.add("${tableCount} 表格")
        if (docCount > 0) parts.add("${docCount} 文档")
        return if (parts.isEmpty()) "${totalItems} 项" else "${totalItems} 项 · ${parts.take(2).joinToString(" ")}"
    }
}

data class FileNode(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val category: FileCategory,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val source: StorageSource,
    val localPath: String? = null,
    val contentUri: Uri? = null,
    val parentId: String? = null,
    val relativePath: String = "",
    val folderSummary: FolderSummary? = null,
    val textPreviewSnippet: String? = null,
    val tablePreviewRows: List<List<String>>? = null
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
}

data class BreadcrumbSegment(
    val id: String,
    val label: String,
    val source: StorageSource,
    val localPath: String? = null,
    val contentUri: Uri? = null
)

data class MountedFolder(
    val uriString: String,
    val displayName: String
)

data class DirectoryTreeEntry(
    val node: FileNode,
    val depth: Int,
    val hasSubfolders: Boolean,
    val isExpanded: Boolean,
    val isCurrent: Boolean,
    val isPinned: Boolean
)

data class PickerConfig(
    val isPickerMode: Boolean = false,
    val allowMultiple: Boolean = false,
    val mimeTypeFilter: String = "*/*"
)

data class FileDetailsMeta(
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val pdfPageCount: Int? = null,
    val textLineCount: Int? = null,
    val tableRowCount: Int? = null,
    val tableColumnCount: Int? = null
)

object FileFormatting {
    private val dateShortFormat = SimpleDateFormat("M月d日", Locale.CHINA)
    private val dateFullFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)

    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatShortDate(timestamp: Long): String {
        if (timestamp <= 0L) return "未知日期"
        return dateShortFormat.format(Date(timestamp))
    }

    fun formatFullDate(timestamp: Long): String {
        if (timestamp <= 0L) return "未知时间"
        return dateFullFormat.format(Date(timestamp))
    }

    fun categorizeFile(name: String, mimeType: String): FileCategory {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            mimeType.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "bmp", "svg") ->
                FileCategory.IMAGE
            mimeType == "application/pdf" || ext == "pdf" ->
                FileCategory.PDF
            ext in setOf("ppt", "pptx", "pps", "ppsx", "odp", "doc", "docx", "odt", "rtf") ||
                mimeType.contains("presentation") || mimeType.contains("powerpoint") ||
                mimeType.contains("wordprocessingml") || mimeType == "application/msword" ->
                FileCategory.OFFICE
            ext in setOf("csv", "tsv", "xlsx", "xls", "ods") ||
                mimeType.contains("csv") || mimeType.contains("spreadsheet") || mimeType.contains("excel") ->
                FileCategory.TABLE
            ext in setOf("dwg", "dxf") || mimeType.contains("acad") || mimeType.contains("dwg") || mimeType.contains("dxf") ->
                FileCategory.CAD
            mimeType.startsWith("video/") || mimeType.startsWith("audio/") ||
                ext in setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "mp3", "m4a", "wav", "flac", "ogg", "aac") ->
                FileCategory.MEDIA
            ext in setOf("zip", "jar", "apk") || mimeType == "application/zip" ->
                FileCategory.ARCHIVE
            mimeType.startsWith("text/") || ext in setOf(
                "txt", "md", "markdown", "json", "xml", "log", "yaml", "yml",
                "kt", "java", "py", "js", "ts", "tsx", "jsx", "html", "htm", "css", "sh", "sql", "ini", "conf", "toml", "properties"
            ) ->
                FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }

    fun isPresentationFile(name: String, mimeType: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("ppt", "pptx", "pps", "ppsx", "odp") ||
            mimeType.contains("presentation") || mimeType.contains("powerpoint")
    }

    fun isWordFile(name: String, mimeType: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("doc", "docx", "odt", "rtf") ||
            mimeType.contains("wordprocessingml") || mimeType == "application/msword"
    }

    fun isExcelFile(name: String, mimeType: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("xlsx", "xls", "ods") || mimeType.contains("spreadsheet") || mimeType.contains("excel")
    }

    fun isDwgFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "dwg"

    fun isDxfFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "dxf"

    fun isGifFile(name: String, mimeType: String = ""): Boolean {
        return name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "gif" ||
            mimeType.equals("image/gif", ignoreCase = true)
    }

    fun isSvgFile(name: String, mimeType: String = ""): Boolean {
        return name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "svg" ||
            mimeType.equals("image/svg+xml", ignoreCase = true)
    }

    fun isVideoFile(name: String, mimeType: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return mimeType.startsWith("video/") || ext in setOf("mp4", "mov", "mkv", "webm", "avi", "m4v")
    }

    fun isAudioFile(name: String, mimeType: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return mimeType.startsWith("audio/") || ext in setOf("mp3", "m4a", "wav", "flac", "ogg", "aac")
    }

    fun guessMimeType(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx", "ppsx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "rtf" -> "application/rtf"
            "dwg" -> "image/vnd.dwg"
            "dxf" -> "image/vnd.dxf"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "md", "markdown" -> "text/markdown"
            "txt", "log" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "html", "htm" -> "text/html"
            "mp4", "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "aac" -> "audio/aac"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}
