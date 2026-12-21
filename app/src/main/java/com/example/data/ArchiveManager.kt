package com.example.data

import android.content.Context
import com.example.model.FileNode
import com.example.model.ZipEntryInfo
import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

data class ArchiveListingResult(
    val entries: List<ZipEntryInfo> = emptyList(),
    val isEncrypted: Boolean = false,
    val requiresPasswordToList: Boolean = false,
    val formatLabel: String = "ZIP",
    val errorMessage: String? = null
)

/**
 * Multi-format archive manager supporting ZIP (UTF-8 + Windows GBK auto-fallback + password encryption),
 * 7Z (including password-protected 7z), TAR / TAR.GZ / TGZ / GZ / TAR.BZ2 / TAR.XZ, and RAR (v4).
 */
object ArchiveManager {

    private val GBK_CHARSET: Charset = runCatching { Charset.forName("GBK") }.getOrElse { Charsets.UTF_8 }

    private fun detectArchiveFormat(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> "TAR.GZ"
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> "TAR.BZ2"
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> "TAR.XZ"
            lower.endsWith(".tar") -> "TAR"
            lower.endsWith(".gz") -> "GZ"
            lower.endsWith(".7z") -> "7Z"
            lower.endsWith(".rar") -> "RAR"
            lower.endsWith(".apk") -> "APK"
            lower.endsWith(".jar") -> "JAR"
            else -> "ZIP"
        }
    }

    /**
     * Resolves a local File for the archive (copies SAF contentUri into a cached file if needed).
     */
    private fun resolveReadableLocalArchive(context: Context, node: FileNode): File? {
        if (node.localPath != null) {
            val f = File(node.localPath)
            if (f.exists() && f.canRead()) return f
        }
        val uri = node.contentUri ?: return null
        val cacheDir = File(context.cacheDir, "archive_sources").apply { mkdirs() }
        val key = "${uri.toString().hashCode()}_${node.sizeBytes}_${node.lastModified}"
        val cached = File(cacheDir, "${key}_${node.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        if (cached.exists() && cached.length() > 0L) return cached
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                cached.outputStream().use { out -> input.copyTo(out) }
            }
            cached.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Exception) {
            cached.delete()
            null
        }
    }

    private fun openZipWithBestCharset(file: File, password: String?): ZipFile {
        val utf8Zip = ZipFile(file)
        if (!password.isNullOrEmpty()) utf8Zip.setPassword(password.toCharArray())
        val headers = runCatching { utf8Zip.fileHeaders }.getOrNull()
        val needsGbk = headers != null && headers.any { h ->
            !h.isFileNameUTF8Encoded && (
                h.fileName.contains('\uFFFD') ||
                    h.fileName.any { ch -> ch.code in 0x80..0xFF }
                )
        }
        if (needsGbk) {
            val gbkZip = ZipFile(file)
            gbkZip.charset = GBK_CHARSET
            if (!password.isNullOrEmpty()) gbkZip.setPassword(password.toCharArray())
            return gbkZip
        }
        return utf8Zip
    }

    suspend fun listArchiveEntries(
        context: Context,
        node: FileNode,
        password: String? = null
    ): ArchiveListingResult = withContext(Dispatchers.IO) {
        val format = detectArchiveFormat(node.name)
        val file = resolveReadableLocalArchive(context, node)
            ?: return@withContext ArchiveListingResult(
                formatLabel = format,
                errorMessage = "无法读取该压缩包文件"
            )

        try {
            when (format) {
                "ZIP", "APK", "JAR" -> listZipEntries(file, format, password)
                "7Z" -> listSevenZEntries(file, password)
                "RAR" -> listRarEntries(file)
                "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> listTarEntries(file, format)
                "GZ" -> {
                    val innerName = node.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "file" }
                    ArchiveListingResult(
                        entries = listOf(ZipEntryInfo(innerName, isDirectory = false, sizeBytes = node.sizeBytes * 2, compressedBytes = node.sizeBytes)),
                        formatLabel = format
                    )
                }
                else -> ArchiveListingResult(formatLabel = format, errorMessage = "暂不支持此压缩格式")
            }
        } catch (e: Exception) {
            val msg = e.message ?: "无法解析压缩包"
            if (msg.contains("password", ignoreCase = true) || msg.contains("encrypt", ignoreCase = true)) {
                ArchiveListingResult(
                    isEncrypted = true,
                    requiresPasswordToList = true,
                    formatLabel = format,
                    errorMessage = "压缩包已加密，请输入解压密码"
                )
            } else {
                ArchiveListingResult(formatLabel = format, errorMessage = msg)
            }
        }
    }

    private fun listZipEntries(file: File, format: String, password: String?): ArchiveListingResult {
        val zip = openZipWithBestCharset(file, password)
        val headers = zip.fileHeaders
        val list = mutableListOf<ZipEntryInfo>()
        var anyEncrypted = false
        for (h in headers) {
            if (list.size >= 400) break
            val cleanName = h.fileName.replace('\\', '/').trimEnd('/')
            if (cleanName.isBlank() || cleanName.startsWith("__MACOSX/")) continue
            if (h.isEncrypted) anyEncrypted = true
            list.add(
                ZipEntryInfo(
                    name = cleanName,
                    isDirectory = h.isDirectory,
                    sizeBytes = h.uncompressedSize.coerceAtLeast(0L),
                    compressedBytes = h.compressedSize.coerceAtLeast(0L),
                    isEncrypted = h.isEncrypted
                )
            )
        }
        return ArchiveListingResult(
            entries = list.sortedWith(compareBy<ZipEntryInfo> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }),
            isEncrypted = anyEncrypted,
            formatLabel = format
        )
    }

    private fun listSevenZEntries(file: File, password: String?): ArchiveListingResult {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) {
            builder.setPassword(password.toCharArray())
        }
        val list = mutableListOf<ZipEntryInfo>()
        var anyEncrypted = false
        builder.get().use { sz ->
            for (entry in sz.entries) {
                if (list.size >= 400) break
                val cleanName = (entry.name ?: "").replace('\\', '/').trimEnd('/')
                if (cleanName.isBlank() || cleanName.startsWith("__MACOSX/")) continue
                list.add(
                    ZipEntryInfo(
                        name = cleanName,
                        isDirectory = entry.isDirectory,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedBytes = 0L,
                        isEncrypted = !password.isNullOrEmpty()
                    )
                )
            }
        }
        return ArchiveListingResult(
            entries = list.sortedWith(compareBy<ZipEntryInfo> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }),
            isEncrypted = anyEncrypted || !password.isNullOrEmpty(),
            formatLabel = "7Z"
        )
    }

    private fun listRarEntries(file: File): ArchiveListingResult {
        return try {
            val list = mutableListOf<ZipEntryInfo>()
            var anyEncrypted = false
            Archive(file).use { archive ->
                if (archive.isEncrypted) {
                    return ArchiveListingResult(
                        isEncrypted = true,
                        requiresPasswordToList = true,
                        formatLabel = "RAR",
                        errorMessage = "加密 RAR 暂不支持内置密码解密，可用其他应用打开"
                    )
                }
                for (fh in archive.fileHeaders) {
                    if (list.size >= 400) break
                    val rawName = fh.fileName.replace('\\', '/').trimEnd('/')
                    if (rawName.isBlank() || rawName.startsWith("__MACOSX/")) continue
                    if (fh.isEncrypted) anyEncrypted = true
                    list.add(
                        ZipEntryInfo(
                            name = rawName,
                            isDirectory = fh.isDirectory,
                            sizeBytes = fh.fullUnpackSize.coerceAtLeast(0L),
                            compressedBytes = fh.fullPackSize.coerceAtLeast(0L),
                            isEncrypted = fh.isEncrypted
                        )
                    )
                }
            }
            ArchiveListingResult(
                entries = list.sortedWith(compareBy<ZipEntryInfo> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }),
                isEncrypted = anyEncrypted,
                formatLabel = "RAR"
            )
        } catch (_: UnsupportedRarV5Exception) {
            ArchiveListingResult(
                formatLabel = "RAR5",
                errorMessage = "此文件为新版 RAR5 格式，建议点底部「打开」使用专业解压工具"
            )
        }
    }

    private fun openTarStream(file: File, format: String): TarArchiveInputStream {
        val raw: InputStream = BufferedInputStream(file.inputStream())
        val decompressed: InputStream = when (format) {
            "TAR.GZ" -> GzipCompressorInputStream(raw)
            "TAR.BZ2" -> BZip2CompressorInputStream(raw)
            "TAR.XZ" -> XZCompressorInputStream(raw)
            else -> raw
        }
        return TarArchiveInputStream(decompressed)
    }

    private fun listTarEntries(file: File, format: String): ArchiveListingResult {
        val list = mutableListOf<ZipEntryInfo>()
        openTarStream(file, format).use { tis ->
            var entry = tis.nextEntry
            while (entry != null && list.size < 400) {
                val cleanName = entry.name.replace('\\', '/').trimEnd('/')
                if (cleanName.isNotBlank() && !cleanName.startsWith("__MACOSX/")) {
                    list.add(
                        ZipEntryInfo(
                            name = cleanName,
                            isDirectory = entry.isDirectory,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            compressedBytes = 0L
                        )
                    )
                }
                entry = tis.nextEntry
            }
        }
        return ArchiveListingResult(
            entries = list.sortedWith(compareBy<ZipEntryInfo> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }),
            formatLabel = format
        )
    }

    /**
     * Extracts a single entry inside an archive to cacheDir so it can be previewed immediately
     * without extracting the entire archive.
     */
    suspend fun extractSingleEntryToCache(
        context: Context,
        node: FileNode,
        entryName: String,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        val format = detectArchiveFormat(node.name)
        val archiveFile = resolveReadableLocalArchive(context, node)
            ?: return@withContext Result.failure(IllegalStateException("无法读取压缩包"))

        val previewRoot = File(context.cacheDir, "archive_inline_preview").apply { mkdirs() }
        val safeLeaf = entryName.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
        val outFile = File(previewRoot, "${(node.id + entryName).hashCode()}_$safeLeaf")

        try {
            when (format) {
                "ZIP", "APK", "JAR" -> {
                    val zip = openZipWithBestCharset(archiveFile, password)
                    val targetHeader = zip.fileHeaders.firstOrNull {
                        it.fileName.replace('\\', '/').trimEnd('/') == entryName
                    } ?: return@withContext Result.failure(IllegalStateException("压缩包中未找到该条目"))
                    zip.getInputStream(targetHeader).use { input ->
                        outFile.outputStream().use { out -> input.copyTo(out) }
                    }
                }
                "7Z" -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    var found = false
                    builder.get().use { sz ->
                        var entry = sz.nextEntry
                        while (entry != null) {
                            val clean = (entry.name ?: "").replace('\\', '/').trimEnd('/')
                            if (clean == entryName && !entry.isDirectory) {
                                outFile.outputStream().use { out ->
                                    val buf = ByteArray(8192)
                                    var n = sz.read(buf)
                                    while (n > 0) {
                                        out.write(buf, 0, n)
                                        n = sz.read(buf)
                                    }
                                }
                                found = true
                                break
                            }
                            entry = sz.nextEntry
                        }
                    }
                    if (!found) return@withContext Result.failure(IllegalStateException("7Z 中未找到该文件"))
                }
                "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> {
                    var found = false
                    openTarStream(archiveFile, format).use { tis ->
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val clean = entry.name.replace('\\', '/').trimEnd('/')
                            if (clean == entryName && !entry.isDirectory) {
                                outFile.outputStream().use { out -> tis.copyTo(out) }
                                found = true
                                break
                            }
                            entry = tis.nextEntry
                        }
                    }
                    if (!found) return@withContext Result.failure(IllegalStateException("TAR 中未找到该文件"))
                }
                "GZ" -> {
                    GzipCompressorInputStream(BufferedInputStream(archiveFile.inputStream())).use { gzis ->
                        outFile.outputStream().use { out -> gzis.copyTo(out) }
                    }
                }
                "RAR" -> {
                    var found = false
                    Archive(archiveFile).use { archive ->
                        val fh = archive.fileHeaders.firstOrNull {
                            it.fileName.replace('\\', '/').trimEnd('/') == entryName && !it.isDirectory
                        }
                        if (fh != null) {
                            outFile.outputStream().use { out -> archive.extractFile(fh, out) }
                            found = true
                        }
                    }
                    if (!found) return@withContext Result.failure(IllegalStateException("RAR 中未找到该文件"))
                }
                else -> return@withContext Result.failure(IllegalStateException("暂不支持在线预览此压缩格式"))
            }
            Result.success(outFile)
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                Result.failure(IllegalArgumentException("密码错误，请重新输入"))
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Extracts all files in the archive into destinationDir with strict Zip-Slip protection.
     */
    suspend fun extractArchiveToDirectory(
        context: Context,
        node: FileNode,
        destinationDir: File,
        password: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val format = detectArchiveFormat(node.name)
        val archiveFile = resolveReadableLocalArchive(context, node)
            ?: return@withContext Result.failure(IllegalStateException("无法读取压缩包文件"))
        if (!destinationDir.exists() && !destinationDir.mkdirs()) {
            return@withContext Result.failure(IllegalStateException("无法创建目标目录"))
        }
        val destCanonical = destinationDir.canonicalPath + File.separator

        fun safeTarget(rawEntryName: String): File? {
            val clean = rawEntryName.replace('\\', '/').trimStart('/')
            if (clean.isBlank() || clean.startsWith("__MACOSX/") || clean.contains("..")) return null
            val f = File(destinationDir, clean)
            val canon = runCatching { f.canonicalPath }.getOrNull() ?: return null
            return if (canon.startsWith(destCanonical) || canon == destinationDir.canonicalPath) f else null
        }

        try {
            var count = 0
            when (format) {
                "ZIP", "APK", "JAR" -> {
                    val zip = openZipWithBestCharset(archiveFile, password)
                    for (header in zip.fileHeaders) {
                        val outFile = safeTarget(header.fileName) ?: continue
                        if (header.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            zip.getInputStream(header).use { input ->
                                outFile.outputStream().use { out -> input.copyTo(out) }
                            }
                            count++
                        }
                    }
                }
                "7Z" -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        val buf = ByteArray(8192)
                        var entry = sz.nextEntry
                        while (entry != null) {
                            val outFile = safeTarget(entry.name ?: "")
                            if (outFile != null) {
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    outFile.outputStream().use { out ->
                                        var n = sz.read(buf)
                                        while (n > 0) {
                                            out.write(buf, 0, n)
                                            n = sz.read(buf)
                                        }
                                    }
                                    count++
                                }
                            }
                            entry = sz.nextEntry
                        }
                    }
                }
                "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> {
                    openTarStream(archiveFile, format).use { tis ->
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val outFile = safeTarget(entry.name)
                            if (outFile != null) {
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    outFile.outputStream().use { out -> tis.copyTo(out) }
                                    count++
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
                "GZ" -> {
                    val outName = node.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "extracted_file" }
                    val outFile = safeTarget(outName) ?: return@withContext Result.failure(IllegalStateException("文件名不安全"))
                    GzipCompressorInputStream(BufferedInputStream(archiveFile.inputStream())).use { gzis ->
                        outFile.outputStream().use { out -> gzis.copyTo(out) }
                    }
                    count = 1
                }
                "RAR" -> {
                    try {
                        Archive(archiveFile).use { archive ->
                            if (archive.isEncrypted) {
                                return@withContext Result.failure(IllegalStateException("加密 RAR 暂不支持内置解压"))
                            }
                            for (fh in archive.fileHeaders) {
                                val outFile = safeTarget(fh.fileName) ?: continue
                                if (fh.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    outFile.outputStream().use { out -> archive.extractFile(fh, out) }
                                    count++
                                }
                            }
                        }
                    } catch (_: UnsupportedRarV5Exception) {
                        return@withContext Result.failure(IllegalStateException("RAR5 格式请使用系统其他应用解压"))
                    }
                }
                else -> return@withContext Result.failure(IllegalStateException("暂不支持解压此格式"))
            }
            Result.success(count)
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                Result.failure(IllegalArgumentException("解压密码错误，请重试"))
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            val msg = e.message ?: "解压失败"
            if (msg.contains("password", ignoreCase = true)) {
                Result.failure(IllegalArgumentException("需要正确的解压密码"))
            } else {
                Result.failure(e)
            }
        }
    }

    /**
     * Compresses one or more files/folders into a standard .zip archive (with optional password protection).
     */
    suspend fun compressNodesToZip(
        context: Context,
        nodes: List<FileNode>,
        destinationDir: File,
        archiveBaseName: String,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        if (nodes.isEmpty()) return@withContext Result.failure(IllegalArgumentException("未选择任何文件"))
        try {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            val cleanedName = archiveBaseName.trim()
                .removeSuffix(".zip").removeSuffix(".ZIP")
                .ifBlank { "归档_${System.currentTimeMillis() % 10000}" }
            var outZipFile = File(destinationDir, "$cleanedName.zip")
            var suffix = 1
            while (outZipFile.exists()) {
                outZipFile = File(destinationDir, "${cleanedName}_$suffix.zip")
                suffix++
            }

            val zipFile = if (!password.isNullOrEmpty()) {
                ZipFile(outZipFile, password.toCharArray())
            } else {
                ZipFile(outZipFile)
            }

            val baseParams = ZipParameters().apply {
                compressionMethod = CompressionMethod.DEFLATE
                compressionLevel = CompressionLevel.NORMAL
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.ZIP_STANDARD
                }
            }

            for (node in nodes) {
                if (node.localPath != null) {
                    val src = File(node.localPath)
                    if (!src.exists()) continue
                    if (src.isDirectory) {
                        zipFile.addFolder(src, ZipParameters(baseParams))
                    } else {
                        zipFile.addFile(src, ZipParameters(baseParams))
                    }
                } else if (node.contentUri != null && !node.isDirectory) {
                    context.contentResolver.openInputStream(node.contentUri)?.use { input ->
                        val p = ZipParameters(baseParams).apply {
                            fileNameInZip = node.name
                        }
                        zipFile.addStream(input, p)
                    }
                }
            }
            Result.success(outZipFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
