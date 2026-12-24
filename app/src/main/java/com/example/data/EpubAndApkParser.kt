package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class EpubChapter(
    val index: Int,
    val title: String,
    val paragraphs: List<String>
)

data class EpubBook(
    val title: String,
    val author: String?,
    val chapters: List<EpubChapter>
)

data class ApkInspectInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val permissions: List<String>,
    val iconBitmap: Bitmap?
)

/**
 * Pure-Kotlin safe parsers for EPUB e-books, Android APK metadata (read-only, zero permissions),
 * and SVG vector sanitization before sandboxed rendering.
 */
object EpubAndApkParser {

    private const val MAX_EPUB_ENTRY_BYTES = 1_500_000
    private const val MAX_EPUB_TOTAL_BYTES = 12_000_000L
    private const val MAX_APK_CACHE_COPY_BYTES = 120L * 1024L * 1024L

    fun parseEpub(context: Context, localPath: String?, contentUri: Uri?): EpubBook? {
        val stream = openStream(context, localPath, contentUri) ?: return null
        return stream.use { raw ->
            val entries = HashMap<String, ByteArray>()
            var totalRead = 0L
            ZipInputStream(raw.buffered()).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null && totalRead < MAX_EPUB_TOTAL_BYTES) {
                    val normPath = normalizeZipPath(entry.name)
                    if (!entry.isDirectory && normPath != null) {
                        val lower = normPath.lowercase(Locale.ROOT)
                        val isRelevant = lower == "meta-inf/container.xml" ||
                            lower.endsWith(".opf") ||
                            lower.endsWith(".ncx") ||
                            lower.endsWith(".xhtml") ||
                            lower.endsWith(".html") ||
                            lower.endsWith(".htm")
                        if (isRelevant) {
                            val bytes = readBoundedEntry(zis, MAX_EPUB_ENTRY_BYTES)
                            totalRead += bytes.size
                            entries[normPath] = bytes
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (entries.isEmpty()) return null

            // 1. Locate OPF path via META-INF/container.xml or fallback *.opf
            val containerXml = entries["META-INF/container.xml"]?.let { HtmlContentLoader.decodeHtmlBytes(it) }
                ?: entries.entries.firstOrNull { it.key.equals("meta-inf/container.xml", ignoreCase = true) }
                    ?.value?.let { HtmlContentLoader.decodeHtmlBytes(it) }
            val opfPathFromContainer = containerXml?.let { xml ->
                Regex("full-path\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                    .find(xml)?.groupValues?.getOrNull(1)
            }?.let { normalizeZipPath(it) }

            val opfPath = opfPathFromContainer?.takeIf { entries.containsKey(it) }
                ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }

            val opfText = opfPath?.let { entries[it] }?.let { HtmlContentLoader.decodeHtmlBytes(it) }
            val opfDir = opfPath?.substringBeforeLast('/', "")?.takeIf { opfPath.contains('/') } ?: ""

            var bookTitle = opfText?.let { extractXmlTagValue(it, "dc:title") ?: extractXmlTagValue(it, "title") }
                ?.trim()?.takeIf { it.isNotBlank() } ?: "EPUB 电子书"
            val author = opfText?.let { extractXmlTagValue(it, "dc:creator") ?: extractXmlTagValue(it, "creator") }
                ?.trim()?.takeIf { it.isNotBlank() }

            // 2. Resolve ordered chapter paths from OPF manifest + spine
            val orderedPaths = ArrayList<String>()
            if (opfText != null) {
                val manifestById = HashMap<String, String>()
                val itemRegex = Regex("<item\\b([^>]+)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                for (m in itemRegex.findAll(opfText)) {
                    val attrs = m.groupValues[1]
                    val id = extractXmlAttr(attrs, "id") ?: continue
                    val href = extractXmlAttr(attrs, "href") ?: continue
                    val decodedHref = runCatching { URLDecoder.decode(href.substringBefore('#'), "UTF-8") }.getOrDefault(href.substringBefore('#'))
                    val resolved = resolveRelativeZipPath(opfDir, decodedHref) ?: continue
                    manifestById[id] = resolved
                }

                val itemRefRegex = Regex("<itemref\\b([^>]+)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                for (m in itemRefRegex.findAll(opfText)) {
                    val idref = extractXmlAttr(m.groupValues[1], "idref") ?: continue
                    val target = manifestById[idref] ?: continue
                    if (entries.containsKey(target) && target !in orderedPaths) {
                        orderedPaths.add(target)
                    }
                }
            }

            // Fallback: if OPF spine was missing/empty, order all xhtml/html entries alphabetically
            if (orderedPaths.isEmpty()) {
                entries.keys
                    .filter { k ->
                        val l = k.lowercase(Locale.ROOT)
                        l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm")
                    }
                    .sorted()
                    .forEach { orderedPaths.add(it) }
            }

            // 3. Parse chapters into clean paragraphs
            val chapters = ArrayList<EpubChapter>()
            orderedPaths.take(160).forEach { chapterPath ->
                val rawBytes = entries[chapterPath] ?: return@forEach
                val html = HtmlContentLoader.decodeHtmlBytes(rawBytes)
                val (chapTitle, paragraphs) = extractChapterContent(html, chapters.size + 1)
                if (paragraphs.isNotEmpty()) {
                    chapters.add(
                        EpubChapter(
                            index = chapters.size,
                            title = chapTitle,
                            paragraphs = paragraphs
                        )
                    )
                }
            }

            if (bookTitle == "EPUB 电子书" && chapters.isNotEmpty()) {
                bookTitle = chapters.first().title
            }

            EpubBook(
                title = bookTitle,
                author = author,
                chapters = chapters
            )
        }
    }

    /**
     * Read-only APK package metadata extraction via PackageManager.getPackageArchiveInfo.
     * Requires ZERO install permissions.
     */
    @Suppress("DEPRECATION")
    fun inspectApk(context: Context, localPath: String?, contentUri: Uri?): ApkInspectInfo? {
        var tempFile: File? = null
        return try {
            val archivePath = when {
                !localPath.isNullOrBlank() && File(localPath).exists() -> localPath
                contentUri != null -> {
                    val tmp = File(context.cacheDir, "apk_inspect_${System.nanoTime()}.apk")
                    context.contentResolver.openInputStream(contentUri)?.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(16384)
                            var copied = 0L
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                copied += r
                                if (copied > MAX_APK_CACHE_COPY_BYTES) return null
                                out.write(buf, 0, r)
                            }
                        }
                    } ?: return null
                    tempFile = tmp
                    tmp.absolutePath
                }
                else -> return null
            }

            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(archivePath, flags)
            } ?: return null

            val appInfo = pkgInfo.applicationInfo
            appInfo?.sourceDir = archivePath
            appInfo?.publicSourceDir = archivePath

            val appName = runCatching {
                appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: pkgInfo.packageName ?: "Android 应用"

            val iconBmp = runCatching {
                appInfo?.loadIcon(pm)?.let { drawableToBitmap(it, 128) }
            }.getOrNull()

            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                pkgInfo.versionCode.toLong()
            }

            val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appInfo?.minSdkVersion?.takeIf { it > 0 }
            } else null

            val targetSdk = appInfo?.targetSdkVersion?.takeIf { it > 0 }
            val perms = pkgInfo.requestedPermissions
                ?.map { it.substringAfterLast('.') }
                ?.distinct()
                ?.take(24)
                .orEmpty()

            ApkInspectInfo(
                appName = appName,
                packageName = pkgInfo.packageName ?: "未知包名",
                versionName = pkgInfo.versionName ?: "未知版本",
                versionCode = versionCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                permissions = perms,
                iconBitmap = iconBmp
            )
        } catch (_: Exception) {
            null
        } finally {
            tempFile?.delete()
        }
    }

    /**
     * Strips executable tags, foreignObject blocks, inline event handlers, and external URL references
     * from untrusted SVG XML before rendering in an offline, script-disabled sandboxed WebView.
     */
    fun sanitizeSvgForSandbox(rawSvg: String): String {
        var clean = rawSvg
            .replace(Regex("<script\\b[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<script\\b[^>]*/>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<foreignObject\\b[^>]*>.*?</foreignObject>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("\\son[a-zA-Z]+\\s*=\\s*\"[^\"]*\"", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\son[a-zA-Z]+\\s*=\\s*'[^']*'", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s(xlink:)?href\\s*=\\s*\"(?!#)[^\"]*\"", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s(xlink:)?href\\s*=\\s*'(?!#)[^']*'", RegexOption.IGNORE_CASE), "")
        clean = clean.replace(Regex("<\\?xml[^>]*\\?>", RegexOption.IGNORE_CASE), "").trim()
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0">
<style>
html, body {
  margin: 0; padding: 16px; width: 100%; height: 100%; box-sizing: border-box;
  display: flex; align-items: center; justify-content: center;
  background: transparent;
}
svg {
  max-width: 100%; max-height: 100%; width: auto; height: auto; display: block;
}
</style>
</head>
<body>
$clean
</body>
</html>"""
    }

    private fun openStream(context: Context, localPath: String?, contentUri: Uri?): InputStream? {
        return try {
            when {
                !localPath.isNullOrBlank() -> File(localPath).takeIf { it.exists() }?.inputStream()
                contentUri != null -> context.contentResolver.openInputStream(contentUri)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readBoundedEntry(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = zis.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun normalizeZipPath(raw: String): String? {
        val cleaned = raw.replace('\\', '/').trimStart('/')
        val parts = ArrayList<String>()
        for (seg in cleaned.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> continue
                seg == ".." -> return null // Reject path traversal
                else -> parts.add(seg)
            }
        }
        return if (parts.isEmpty()) null else parts.joinToString("/")
    }

    private fun resolveRelativeZipPath(baseDir: String, relative: String): String? {
        val combined = if (baseDir.isEmpty()) relative else "$baseDir/$relative"
        val cleaned = combined.replace('\\', '/').trimStart('/')
        val stack = ArrayList<String>()
        for (seg in cleaned.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> continue
                seg == ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else return null
                else -> stack.add(seg)
            }
        }
        return if (stack.isEmpty()) null else stack.joinToString("/")
    }

    private fun extractXmlTagValue(xml: String, tagName: String): String? {
        val regex = Regex("<$tagName\\b[^>]*>(.*?)</$tagName>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val raw = regex.find(xml)?.groupValues?.getOrNull(1) ?: return null
        return decodeXmlEntities(raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim())
    }

    private fun extractXmlAttr(attrBlock: String, name: String): String? {
        val regex = Regex("\\b$name\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        return regex.find(attrBlock)?.groupValues?.getOrNull(1)
    }

    private fun extractChapterContent(html: String, fallbackIndex: Int): Pair<String, List<String>> {
        val headingTitle = Regex("<h[1-3]\\b[^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("<[^>]+>"), " ")
            ?.let { decodeXmlEntities(it).replace(Regex("\\s+"), " ").trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 64 }

        val headTitle = Regex("<title\\b[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.let { decodeXmlEntities(it).replace(Regex("\\s+"), " ").trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 64 && !it.equals("unknown", ignoreCase = true) }

        val chapterTitle = headingTitle ?: headTitle ?: "第 $fallbackIndex 章"

        val body = Regex("<body\\b[^>]*>(.*?)</body>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1) ?: html

        val cleaned = body
            .replace(Regex("<script\\b[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style\\b[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<(br|hr)\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|h[1-6]|li|blockquote|tr|section|article)>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]+>"), "")

        val paragraphs = decodeXmlEntities(cleaned)
            .split(Regex("\\n\\s*\\n+"))
            .map { block -> block.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n") }
            .filter { it.isNotBlank() }
            .take(500)

        return chapterTitle to paragraphs
    }

    private fun decodeXmlEntities(raw: String): String {
        return raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
