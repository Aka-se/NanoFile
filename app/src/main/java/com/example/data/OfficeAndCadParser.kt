package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min

data class SlideContent(
    val index: Int,
    val title: String,
    val paragraphs: List<String>,
    val notes: String? = null,
    val embeddedImageEntry: String? = null
)

data class PptxDocument(
    val slides: List<SlideContent>,
    val isLegacyBinary: Boolean = false
)

data class DocxBlock(
    val text: String,
    val isHeading: Boolean = false,
    val headingLevel: Int = 0,
    val isTableRow: Boolean = false,
    val cells: List<String> = emptyList()
)

data class DocxDocument(
    val blocks: List<DocxBlock>,
    val wordCount: Int,
    val isLegacyBinary: Boolean = false
)

data class ExcelSheet(
    val name: String,
    val rows: List<List<String>>
)

data class DwgInspection(
    val versionCode: String,
    val versionLabel: String,
    val previewBitmap: Bitmap?,
    val previewFormat: String?,
    val fileSizeBytes: Long
)

sealed interface DxfEntity {
    val colorIndex: Int
    val layer: String

    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        override val colorIndex: Int = 7,
        override val layer: String = "0"
    ) : DxfEntity

    data class Polyline(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean,
        override val colorIndex: Int = 7,
        override val layer: String = "0"
    ) : DxfEntity

    data class Circle(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        override val colorIndex: Int = 7,
        override val layer: String = "0"
    ) : DxfEntity

    data class Arc(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val startAngleDeg: Float,
        val endAngleDeg: Float,
        override val colorIndex: Int = 7,
        override val layer: String = "0"
    ) : DxfEntity

    data class TextLabel(
        val x: Float,
        val y: Float,
        val text: String,
        val height: Float = 2.5f,
        override val colorIndex: Int = 7,
        override val layer: String = "0"
    ) : DxfEntity
}

data class DxfDrawing(
    val entities: List<DxfEntity>,
    val layers: Set<String>,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
)

/**
 * Zero-dependency native Office (PPTX/PPT/DOCX/DOC/XLSX/RTF) & CAD (DWG/DXF) parser.
 * Built strictly on Android stdlib (ZipFile, XmlPullParser, BitmapFactory) for instant, lightweight previews.
 */
object OfficeAndCadParser {

    // Standard AutoCAD DWG embedded thumbnail sentinel (16 bytes, R13 through AC1032/AutoCAD 2025)
    private val DWG_IMAGE_SENTINEL = byteArrayOf(
        0x1F, 0x25, 0x6D, 0x07,
        0xD4.toByte(), 0x36, 0x28, 0x28,
        0x9D.toByte(), 0x57, 0xCA.toByte(), 0x3F,
        0x9D.toByte(), 0x44, 0x10, 0x2B
    )

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    private val JPEG_SIGNATURE = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()
    )

    // -------------------------------------------------------------------------
    // 1. QUICK SNIPPET & THUMBNAIL EXTRACTORS (for fast Grid/List Card previews)
    // -------------------------------------------------------------------------

    fun extractOfficeSnippet(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return try {
            when (ext) {
                "pptx", "ppsx" -> {
                    val doc = parsePptx(null, file.absolutePath, null, maxSlides = 3)
                    if (doc.slides.isEmpty()) return ""
                    val count = countPptxSlides(file)
                    val first = doc.slides.first()
                    buildString {
                        if (count > 0) append("${count} 页幻灯片")
                        if (first.title.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(first.title)
                        }
                        val body = first.paragraphs.firstOrNull { it.isNotBlank() }
                        if (!body.isNullOrBlank()) {
                            append("\n")
                            append(body.take(80))
                        }
                    }.trim()
                }
                "docx" -> {
                    val doc = parseDocx(null, file.absolutePath, null, maxBlocks = 6)
                    doc.blocks.asSequence()
                        .map { it.text.trim() }
                        .filter { it.isNotEmpty() }
                        .take(4)
                        .joinToString("\n")
                        .take(200)
                }
                "rtf" -> stripRtfToPlainText(file.readText(Charsets.ISO_8859_1).take(16_384)).take(200)
                "ppt", "doc" -> {
                    val extracted = extractLegacyBinaryText(file, maxBytes = 131_072, maxLines = 4)
                    if (extracted.isNotEmpty()) extracted.joinToString("\n").take(180)
                    else if (ext == "ppt") "旧版 PowerPoint 演示文稿 (.ppt)" else "旧版 Word 文档 (.doc)"
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun extractCadSnippet(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return try {
            when (ext) {
                "dwg" -> {
                    val (code, label) = readDwgVersion(file)
                    "$label ($code) · CAD 图纸"
                }
                "dxf" -> {
                    val drawing = parseDxf(null, file.absolutePath, null, maxEntities = 3000)
                    if (drawing != null && drawing.entities.isNotEmpty()) {
                        "DXF 矢量图纸 · ${drawing.entities.size} 图元 · ${drawing.layers.size.coerceAtLeast(1)} 图层"
                    } else {
                        "DXF 矢量图纸"
                    }
                }
                else -> "CAD 图纸"
            }
        } catch (_: Exception) {
            "CAD 图纸"
        }
    }

    fun extractOfficeThumbnail(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxWidth: Int = 360
    ): Bitmap? {
        val ext = (localPath ?: contentUri?.toString() ?: "").substringAfterLast('.', "").lowercase(Locale.ROOT)
        try {
            if (ext in setOf("pptx", "ppsx", "docx", "xlsx")) {
                val entries = readZipEntriesMap(
                    context = context,
                    localPath = localPath,
                    contentUri = contentUri,
                    predicate = { name ->
                        name.equals("docProps/thumbnail.jpeg", true) ||
                            name.equals("docProps/thumbnail.jpg", true) ||
                            name.equals("docProps/thumbnail.png", true) ||
                            name.startsWith("ppt/media/", true) ||
                            name.startsWith("word/media/", true)
                    },
                    maxEntries = 4,
                    maxEntryBytes = 2 * 1024 * 1024
                )
                val preferred = entries.entries.firstOrNull { it.key.startsWith("docProps/thumbnail", true) }?.value
                    ?: entries.entries.firstOrNull { (k, _) ->
                        val lower = k.lowercase(Locale.ROOT)
                        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
                    }?.value
                if (preferred != null) {
                    return decodeSampledBitmap(preferred, maxWidth)
                }
            } else if (ext == "ppt" || ext == "doc") {
                val bytes = readHeaderBytes(context, localPath, contentUri, maxBytes = 512 * 1024) ?: return null
                return extractEmbeddedPngOrJpeg(bytes, maxWidth)
            }
        } catch (_: Exception) {
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 2. PPTX / PPT PARSER
    // -------------------------------------------------------------------------

    fun parsePptx(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxSlides: Int = 80
    ): PptxDocument {
        val lowerName = (localPath ?: contentUri?.toString() ?: "").lowercase(Locale.ROOT)
        if (lowerName.endsWith(".ppt")) {
            val file = localPath?.let { File(it) }
            val lines = if (file != null && file.exists()) {
                extractLegacyBinaryText(file, maxBytes = 512 * 1024, maxLines = 120)
            } else emptyList()
            val slides = if (lines.isEmpty()) {
                emptyList()
            } else {
                lines.chunked(6).mapIndexed { idx, chunk ->
                    SlideContent(
                        index = idx + 1,
                        title = chunk.firstOrNull().orEmpty(),
                        paragraphs = chunk.drop(1)
                    )
                }
            }
            return PptxDocument(slides = slides, isLegacyBinary = true)
        }

        val slideXmlMap = mutableMapOf<Int, ByteArray>()
        val relsXmlMap = mutableMapOf<Int, ByteArray>()
        val notesXmlMap = mutableMapOf<Int, ByteArray>()
        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        val relsRegex = Regex("^ppt/slides/_rels/slide(\\d+)\\.xml\\.rels$", RegexOption.IGNORE_CASE)
        val notesRegex = Regex("^ppt/notesSlides/notesSlide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)

        val entries = readZipEntriesMap(
            context = context,
            localPath = localPath,
            contentUri = contentUri,
            predicate = { name ->
                slideRegex.matches(name) || relsRegex.matches(name) || notesRegex.matches(name)
            },
            maxEntries = maxSlides * 3,
            maxEntryBytes = 512 * 1024
        )

        entries.forEach { (name, bytes) ->
            slideRegex.matchEntire(name)?.let { m ->
                slideXmlMap[m.groupValues[1].toInt()] = bytes
            }
            relsRegex.matchEntire(name)?.let { m ->
                relsXmlMap[m.groupValues[1].toInt()] = bytes
            }
            notesRegex.matchEntire(name)?.let { m ->
                notesXmlMap[m.groupValues[1].toInt()] = bytes
            }
        }

        val sortedNumbers = slideXmlMap.keys.sorted().take(maxSlides)
        val slides = sortedNumbers.map { num ->
            val xmlBytes = slideXmlMap[num]!!
            val rawParagraphs = extractDrawingMlParagraphs(xmlBytes)
            val title = rawParagraphs.firstOrNull().orEmpty()
            val body = if (rawParagraphs.size > 1) rawParagraphs.drop(1) else emptyList()
            val notes = notesXmlMap[num]?.let { extractDrawingMlParagraphs(it) }
                ?.filter { it.isNotBlank() && !it.all(Char::isDigit) }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
            val imgTarget = relsXmlMap[num]?.let { findFirstSlideMediaTarget(it) }

            SlideContent(
                index = num,
                title = title,
                paragraphs = body,
                notes = notes,
                embeddedImageEntry = imgTarget
            )
        }
        return PptxDocument(slides = slides, isLegacyBinary = false)
    }

    fun loadZipEntryBitmap(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        entryPath: String,
        maxWidth: Int = 1080
    ): Bitmap? {
        val map = readZipEntriesMap(
            context = context,
            localPath = localPath,
            contentUri = contentUri,
            predicate = { it.equals(entryPath, ignoreCase = true) },
            maxEntries = 1,
            maxEntryBytes = 6 * 1024 * 1024
        )
        val bytes = map.values.firstOrNull() ?: return null
        return decodeSampledBitmap(bytes, maxWidth)
    }

    private fun countPptxSlides(file: File): Int {
        return try {
            ZipFile(file).use { zf ->
                val regex = Regex("^ppt/slides/slide\\d+\\.xml$", RegexOption.IGNORE_CASE)
                var count = 0
                val en = zf.entries()
                while (en.hasMoreElements()) {
                    if (regex.matches(en.nextElement().name)) count++
                }
                count
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun extractDrawingMlParagraphs(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

            var event = parser.eventType
            val currentPara = StringBuilder()
            var inPara = false
            var inText = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "p" -> {
                                inPara = true
                                currentPara.clear()
                            }
                            "t" -> if (inPara) inText = true
                            "br" -> if (inPara) currentPara.append('\n')
                            "tab" -> if (inPara) currentPara.append("  ")
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inPara && inText) {
                            currentPara.append(parser.text)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "t" -> inText = false
                            "p" -> {
                                val text = currentPara.toString().trim()
                                if (text.isNotEmpty()) result.add(text)
                                inPara = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun findFirstSlideMediaTarget(relsBytes: ByteArray): String? {
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(relsBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "Relationship") {
                    val target = parser.getAttributeValue(null, "Target") ?: ""
                    val lower = target.lowercase(Locale.ROOT)
                    if (lower.contains("media/") &&
                        (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp"))
                    ) {
                        val normalized = target.removePrefix("../").removePrefix("/")
                        return if (normalized.startsWith("ppt/")) normalized else "ppt/$normalized"
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 3. DOCX / DOC / RTF PARSER
    // -------------------------------------------------------------------------

    fun parseDocx(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxBlocks: Int = 500
    ): DocxDocument {
        val lower = (localPath ?: contentUri?.toString() ?: "").lowercase(Locale.ROOT)
        if (lower.endsWith(".rtf")) {
            val bytes = readHeaderBytes(context, localPath, contentUri, maxBytes = 256 * 1024) ?: ByteArray(0)
            val plain = stripRtfToPlainText(String(bytes, Charsets.ISO_8859_1))
            val blocks = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(maxBlocks)
                .map { DocxBlock(text = it) }
            return DocxDocument(blocks = blocks, wordCount = plain.length, isLegacyBinary = false)
        }
        if (lower.endsWith(".doc")) {
            val file = localPath?.let { File(it) }
            val lines = if (file != null && file.exists()) {
                extractLegacyBinaryText(file, maxBytes = 512 * 1024, maxLines = 180)
            } else emptyList()
            val blocks = lines.map { DocxBlock(text = it) }
            return DocxDocument(
                blocks = blocks,
                wordCount = blocks.sumOf { it.text.length },
                isLegacyBinary = true
            )
        }

        val entries = readZipEntriesMap(
            context = context,
            localPath = localPath,
            contentUri = contentUri,
            predicate = { it.equals("word/document.xml", true) || it.equals("content.xml", true) },
            maxEntries = 1,
            maxEntryBytes = 4 * 1024 * 1024
        )
        val xmlBytes = entries.values.firstOrNull() ?: return DocxDocument(emptyList(), 0)
        val blocks = mutableListOf<DocxBlock>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

            var event = parser.eventType
            var inTableRow = false
            var inTableCell = false
            var inPara = false
            var inText = false
            var headingLevel = 0
            val paraBuf = StringBuilder()
            val cellBuf = StringBuilder()
            val currentRowCells = mutableListOf<String>()

            while (event != XmlPullParser.END_DOCUMENT && blocks.size < maxBlocks) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "tr" -> {
                                inTableRow = true
                                currentRowCells.clear()
                            }
                            "tc" -> {
                                inTableCell = true
                                cellBuf.clear()
                            }
                            "p" -> {
                                inPara = true
                                headingLevel = 0
                                paraBuf.clear()
                            }
                            "pStyle" -> {
                                val styleVal = (parser.getAttributeValue(null, "w:val")
                                    ?: parser.getAttributeValue(null, "val")
                                    ?: "").lowercase(Locale.ROOT)
                                headingLevel = when {
                                    styleVal.contains("title") || styleVal == "heading1" || styleVal == "1" -> 1
                                    styleVal == "heading2" || styleVal == "2" -> 2
                                    styleVal == "heading3" || styleVal == "3" -> 3
                                    styleVal.startsWith("heading") || styleVal.contains("标题") -> 2
                                    else -> 0
                                }
                            }
                            "t" -> if (inPara) inText = true
                            "br" -> if (inPara) paraBuf.append('\n')
                            "tab" -> if (inPara) paraBuf.append("  ")
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inPara && inText) {
                            paraBuf.append(parser.text)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "t" -> inText = false
                            "p" -> {
                                val txt = paraBuf.toString().trim()
                                if (inTableCell) {
                                    if (txt.isNotEmpty()) {
                                        if (cellBuf.isNotEmpty()) cellBuf.append(' ')
                                        cellBuf.append(txt)
                                    }
                                } else if (txt.isNotEmpty()) {
                                    blocks.add(
                                        DocxBlock(
                                            text = txt,
                                            isHeading = headingLevel > 0,
                                            headingLevel = headingLevel
                                        )
                                    )
                                }
                                inPara = false
                            }
                            "tc" -> {
                                if (inTableRow) currentRowCells.add(cellBuf.toString().trim())
                                inTableCell = false
                            }
                            "tr" -> {
                                if (currentRowCells.any { it.isNotEmpty() }) {
                                    blocks.add(
                                        DocxBlock(
                                            text = currentRowCells.joinToString(" | "),
                                            isTableRow = true,
                                            cells = currentRowCells.toList()
                                        )
                                    )
                                }
                                inTableRow = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return DocxDocument(blocks = blocks, wordCount = blocks.sumOf { it.text.length })
    }

    // -------------------------------------------------------------------------
    // 4. XLSX MULTI-SHEET SPREADSHEET PARSER
    // -------------------------------------------------------------------------

    fun parseXlsx(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxSheets: Int = 8,
        maxRowsPerSheet: Int = 200
    ): List<ExcelSheet> {
        val sheetRegex = Regex("^xl/worksheets/sheet(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        val entries = readZipEntriesMap(
            context = context,
            localPath = localPath,
            contentUri = contentUri,
            predicate = { name ->
                name.equals("xl/workbook.xml", true) ||
                    name.equals("xl/sharedStrings.xml", true) ||
                    sheetRegex.matches(name)
            },
            maxEntries = maxSheets + 2,
            maxEntryBytes = 4 * 1024 * 1024
        )
        if (entries.isEmpty()) return emptyList()

        val sharedStrings = entries.entries.firstOrNull { it.key.equals("xl/sharedStrings.xml", true) }
            ?.value?.let { parseXlsxSharedStrings(it) } ?: emptyList()

        val sheetNames = entries.entries.firstOrNull { it.key.equals("xl/workbook.xml", true) }
            ?.value?.let { parseXlsxWorkbookNames(it) } ?: emptyList()

        val sheetXmlEntries = entries.entries
            .mapNotNull { (k, v) ->
                sheetRegex.matchEntire(k)?.let { m -> m.groupValues[1].toInt() to v }
            }
            .sortedBy { it.first }
            .take(maxSheets)

        return sheetXmlEntries.mapIndexed { idx, (sheetNum, xmlBytes) ->
            val name = sheetNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Sheet $sheetNum"
            val rows = parseXlsxWorksheetRows(xmlBytes, sharedStrings, maxRowsPerSheet)
            ExcelSheet(name = name, rows = rows)
        }
    }

    private fun parseXlsxSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var inSi = false
            var inT = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "si") {
                            inSi = true
                            buf.clear()
                        } else if (tag == "t" && inSi) {
                            inT = true
                        }
                    }
                    XmlPullParser.TEXT -> if (inSi && inT) buf.append(parser.text)
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "t") inT = false
                        else if (tag == "si") {
                            strings.add(buf.toString())
                            inSi = false
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return strings
    }

    private fun parseXlsxWorkbookNames(xmlBytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sheet") {
                    parser.getAttributeValue(null, "name")?.let { names.add(it) }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return names
    }

    private fun parseXlsxWorksheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        maxRows: Int
    ): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var inRow = false
            var cellType = ""
            var cellColIdx = -1
            var inVal = false
            var inInlineText = false
            val valBuf = StringBuilder()
            val rowCells = mutableMapOf<Int, String>()

            while (event != XmlPullParser.END_DOCUMENT && rows.size < maxRows) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "row" -> {
                                inRow = true
                                rowCells.clear()
                            }
                            "c" -> {
                                cellType = parser.getAttributeValue(null, "t") ?: ""
                                val ref = parser.getAttributeValue(null, "r") ?: ""
                                cellColIdx = excelColRefToIndex(ref, fallback = (rowCells.keys.maxOrNull() ?: -1) + 1)
                                valBuf.clear()
                            }
                            "v" -> inVal = true
                            "t" -> if (cellType == "inlineStr") inInlineText = true
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inVal || inInlineText) valBuf.append(parser.text)
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "v" -> inVal = false
                            "t" -> inInlineText = false
                            "c" -> {
                                if (inRow && cellColIdx in 0..35) {
                                    val raw = valBuf.toString()
                                    val resolved = when (cellType) {
                                        "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                        "b" -> if (raw == "1") "TRUE" else "FALSE"
                                        else -> formatNumericCell(raw)
                                    }
                                    if (resolved.isNotEmpty()) {
                                        rowCells[cellColIdx] = resolved
                                    }
                                }
                            }
                            "row" -> {
                                if (rowCells.isNotEmpty()) {
                                    val maxCol = (rowCells.keys.maxOrNull() ?: 0).coerceAtMost(30)
                                    rows.add(List(maxCol + 1) { col -> rowCells[col].orEmpty() })
                                }
                                inRow = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return rows
    }

    private fun excelColRefToIndex(ref: String, fallback: Int): Int {
        var col = 0
        var hasLetters = false
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
                hasLetters = true
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
                hasLetters = true
            } else {
                break
            }
        }
        return if (hasLetters) col - 1 else fallback
    }

    private fun formatNumericCell(raw: String): String {
        if (raw.isEmpty()) return ""
        if (raw.contains('.') && raw.endsWith(".0")) {
            val d = raw.toDoubleOrNull()
            if (d != null && d == d.toLong().toDouble()) return d.toLong().toString()
        }
        return raw
    }

    // -------------------------------------------------------------------------
    // 5. AUTOCAD .DWG VERSION & EMBEDDED PREVIEW BITMAP EXTRACTOR
    // -------------------------------------------------------------------------

    fun inspectDwg(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxPreviewWidth: Int = 1200
    ): DwgInspection {
        val file = localPath?.let { File(it) }
        val fileSize = file?.length() ?: 0L
        val (code, label) = if (file != null && file.exists()) {
            readDwgVersion(file)
        } else {
            val header = readHeaderBytes(context, localPath, contentUri, 32)
            parseDwgVersionCode(header)
        }
        val (bitmap, fmt) = extractDwgEmbeddedPreview(context, localPath, contentUri, maxPreviewWidth)
        return DwgInspection(
            versionCode = code,
            versionLabel = label,
            previewBitmap = bitmap,
            previewFormat = fmt,
            fileSizeBytes = fileSize
        )
    }

    private fun readDwgVersion(file: File): Pair<String, String> {
        return try {
            val header = ByteArray(16)
            file.inputStream().use { it.read(header) }
            parseDwgVersionCode(header)
        } catch (_: Exception) {
            "DWG" to "AutoCAD 图纸"
        }
    }

    private fun parseDwgVersionCode(header: ByteArray?): Pair<String, String> {
        if (header == null || header.size < 6) return "DWG" to "AutoCAD 图纸"
        val code = String(header, 0, 6, Charsets.US_ASCII).trim()
        val label = when (code) {
            "AC1032" -> "AutoCAD 2018–2025"
            "AC1027" -> "AutoCAD 2013–2017"
            "AC1024" -> "AutoCAD 2010–2012"
            "AC1021" -> "AutoCAD 2007–2009"
            "AC1018" -> "AutoCAD 2004–2006"
            "AC1015" -> "AutoCAD 2000–2002"
            "AC1014" -> "AutoCAD R14"
            "AC1012" -> "AutoCAD R13"
            else -> "AutoCAD 图纸"
        }
        return code to label
    }

    /**
     * Extracts AutoCAD's embedded DWG thumbnail image (DIB/BMP or PNG) via:
     * 1) Direct seek using the official 4-byte image-address pointer at offset 0x0D
     * 2) Fallback sentinel scan (1F 25 6D 07 D4 36 28 28 9D 57 CA 3F 9D 44 10 2B)
     */
    fun extractDwgEmbeddedPreview(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxWidth: Int = 1080
    ): Pair<Bitmap?, String?> {
        try {
            // Fast path for local files using RandomAccessFile direct seek (works even on 100MB+ DWG files!)
            if (localPath != null) {
                val file = File(localPath)
                if (file.exists() && file.length() > 32) {
                    RandomAccessFile(file, "r").use { raf ->
                        val hdr = ByteArray(24)
                        raf.readFully(hdr)
                        val imgSeekPos = ByteBuffer.wrap(hdr, 0x0D, 4)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .int.toLong() and 0xFFFFFFFFL

                        if (imgSeekPos in 24 until (file.length() - 24)) {
                            raf.seek(imgSeekPos)
                            val maxChunk = min(file.length() - imgSeekPos, 4L * 1024 * 1024).toInt()
                            val block = ByteArray(maxChunk)
                            raf.readFully(block)
                            val decoded = parseDwgImageSection(block, imgSeekPos, maxWidth)
                            if (decoded.first != null) return decoded
                        }
                    }

                    // Fallback: scan initial 4MB for the 16-byte AutoCAD image sentinel
                    val scanSize = min(file.length(), 4L * 1024 * 1024).toInt()
                    val buf = ByteArray(scanSize)
                    file.inputStream().use { input ->
                        var offset = 0
                        while (offset < scanSize) {
                            val r = input.read(buf, offset, scanSize - offset)
                            if (r <= 0) break
                            offset += r
                        }
                    }
                    val sentinelIdx = indexOfBytes(buf, DWG_IMAGE_SENTINEL)
                    if (sentinelIdx >= 0) {
                        val slice = buf.copyOfRange(sentinelIdx, buf.size)
                        val decoded = parseDwgImageSection(slice, sentinelIdx.toLong(), maxWidth)
                        if (decoded.first != null) return decoded
                    }
                }
            } else if (contentUri != null && context != null) {
                val buf = readHeaderBytes(context, null, contentUri, maxBytes = 4 * 1024 * 1024)
                if (buf != null && buf.size > 32) {
                    val imgSeekPos = ByteBuffer.wrap(buf, 0x0D, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int.toLong() and 0xFFFFFFFFL
                    if (imgSeekPos in 24 until (buf.size - 24)) {
                        val slice = buf.copyOfRange(imgSeekPos.toInt(), buf.size)
                        val decoded = parseDwgImageSection(slice, imgSeekPos, maxWidth)
                        if (decoded.first != null) return decoded
                    }
                    val sentinelIdx = indexOfBytes(buf, DWG_IMAGE_SENTINEL)
                    if (sentinelIdx >= 0) {
                        val slice = buf.copyOfRange(sentinelIdx, buf.size)
                        val decoded = parseDwgImageSection(slice, sentinelIdx.toLong(), maxWidth)
                        if (decoded.first != null) return decoded
                    }
                }
            }
        } catch (_: Exception) {
        }
        return null to null
    }

    private fun parseDwgImageSection(
        section: ByteArray,
        sectionFileOffset: Long,
        maxWidth: Int
    ): Pair<Bitmap?, String?> {
        if (section.size < 25) return null to null
        // Verify 16-byte sentinel at start
        var pos = 0
        val matchesSentinel = DWG_IMAGE_SENTINEL.indices.all { section[it] == DWG_IMAGE_SENTINEL[it] }
        if (matchesSentinel) {
            pos = 16
        }
        val bb = ByteBuffer.wrap(section).order(ByteOrder.LITTLE_ENDIAN)
        // 4 bytes overall size, 1 byte number of images
        if (pos + 5 >= section.size) return null to null
        pos += 4
        val imageCount = section[pos].toInt() and 0xFF
        pos += 1

        if (imageCount in 1..10 && pos + imageCount * 9 <= section.size) {
            for (i in 0 until imageCount) {
                val code = section[pos].toInt() and 0xFF
                val startAddr = bb.getInt(pos + 1).toLong() and 0xFFFFFFFFL
                val size = bb.getInt(pos + 5)
                pos += 9

                if ((code == 2 || code == 6) && size in 64..(3 * 1024 * 1024)) {
                    val relOffset = (startAddr - sectionFileOffset).toInt()
                    if (relOffset >= 0 && relOffset + size <= section.size) {
                        val rawImg = section.copyOfRange(relOffset, relOffset + size)
                        if (code == 6) {
                            // Embedded PNG
                            val bmp = decodeSampledBitmap(rawImg, maxWidth)
                            if (bmp != null) return bmp to "PNG"
                        } else if (code == 2) {
                            // Embedded DIB (BMP without 14-byte BITMAPFILEHEADER)
                            val fullBmp = prependBmpFileHeader(rawImg)
                            val bmp = decodeSampledBitmap(fullBmp, maxWidth)
                            if (bmp != null) return bmp to "BMP"
                        }
                    }
                }
            }
        }

        // Fallback: look for an embedded PNG stream right inside the thumbnail block
        val pngIdx = indexOfBytes(section, PNG_SIGNATURE)
        if (pngIdx >= 0 && pngIdx < section.size - 32) {
            val pngSlice = section.copyOfRange(pngIdx, section.size)
            val bmp = decodeSampledBitmap(pngSlice, maxWidth)
            if (bmp != null) return bmp to "PNG"
        }

        return null to null
    }

    private fun prependBmpFileHeader(dib: ByteArray): ByteArray {
        if (dib.size < 40) return dib
        val dibBuf = ByteBuffer.wrap(dib).order(ByteOrder.LITTLE_ENDIAN)
        val biSize = dibBuf.getInt(0).coerceAtLeast(40)
        val biBitCount = dibBuf.getShort(14).toInt() and 0xFFFF
        val biClrUsed = dibBuf.getInt(32).coerceAtLeast(0)
        val paletteEntries = when {
            biClrUsed > 0 -> biClrUsed
            biBitCount in 1..8 -> 1 shl biBitCount
            else -> 0
        }
        val pixelOffset = 14 + biSize + paletteEntries * 4
        val totalSize = 14 + dib.size

        val out = ByteArray(totalSize)
        val hdr = ByteBuffer.wrap(out, 0, 14).order(ByteOrder.LITTLE_ENDIAN)
        out[0] = 'B'.code.toByte()
        out[1] = 'M'.code.toByte()
        hdr.putInt(2, totalSize)
        hdr.putInt(6, 0)
        hdr.putInt(10, pixelOffset)
        System.arraycopy(dib, 0, out, 14, dib.size)
        return out
    }

    // -------------------------------------------------------------------------
    // 6. ASCII .DXF 2D VECTOR ENTITY PARSER
    // -------------------------------------------------------------------------

    fun parseDxf(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxEntities: Int = 12_000
    ): DxfDrawing? {
        val stream = openStream(context, localPath, contentUri) ?: return null
        val entities = mutableListOf<DxfEntity>()
        val layers = LinkedHashSet<String>()
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        fun expandBounds(x: Float, y: Float) {
            if (!x.isFinite() || !y.isFinite()) return
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }

        try {
            stream.use { input ->
                val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8), 16_384)
                var inEntities = false
                var currentType: String? = null
                var layer = "0"
                var colorIdx = 7
                var x1 = 0f
                var y1 = 0f
                var x2 = 0f
                var y2 = 0f
                var radius = 0f
                var startAngle = 0f
                var endAngle = 360f
                var textValue = ""
                var textHeight = 2.5f
                var polyClosed = false
                val polyPts = mutableListOf<Pair<Float, Float>>()
                var pendingPolyX: Float? = null

                fun flushEntity() {
                    val t = currentType ?: return
                    if (entities.size >= maxEntities) return
                    when (t) {
                        "LINE" -> {
                            entities.add(DxfEntity.Line(x1, y1, x2, y2, colorIdx, layer))
                            layers.add(layer)
                            expandBounds(x1, y1)
                            expandBounds(x2, y2)
                        }
                        "LWPOLYLINE" -> {
                            if (polyPts.size >= 2) {
                                entities.add(DxfEntity.Polyline(polyPts.toList(), polyClosed, colorIdx, layer))
                                layers.add(layer)
                                polyPts.forEach { expandBounds(it.first, it.second) }
                            }
                        }
                        "CIRCLE" -> {
                            if (radius > 0f) {
                                entities.add(DxfEntity.Circle(x1, y1, radius, colorIdx, layer))
                                layers.add(layer)
                                expandBounds(x1 - radius, y1 - radius)
                                expandBounds(x1 + radius, y1 + radius)
                            }
                        }
                        "ARC" -> {
                            if (radius > 0f) {
                                entities.add(DxfEntity.Arc(x1, y1, radius, startAngle, endAngle, colorIdx, layer))
                                layers.add(layer)
                                expandBounds(x1 - radius, y1 - radius)
                                expandBounds(x1 + radius, y1 + radius)
                            }
                        }
                        "TEXT", "MTEXT" -> {
                            val clean = textValue.replace(Regex("\\\\[A-Za-z][^;]*;"), "").replace("{", "").replace("}", "").trim()
                            if (clean.isNotEmpty()) {
                                entities.add(DxfEntity.TextLabel(x1, y1, clean, textHeight, colorIdx, layer))
                                layers.add(layer)
                                expandBounds(x1, y1)
                            }
                        }
                    }
                }

                while (true) {
                    val codeLine = reader.readLine() ?: break
                    val valLine = reader.readLine() ?: break
                    val code = codeLine.trim().toIntOrNull() ?: continue
                    val value = valLine.trim()

                    if (!inEntities) {
                        if (code == 2 && value.equals("ENTITIES", ignoreCase = true)) {
                            inEntities = true
                        }
                        continue
                    }

                    if (code == 0) {
                        flushEntity()
                        if (value.equals("ENDSEC", ignoreCase = true) || value.equals("EOF", ignoreCase = true)) {
                            break
                        }
                        currentType = value.uppercase(Locale.ROOT)
                        layer = "0"
                        colorIdx = 7
                        x1 = 0f; y1 = 0f; x2 = 0f; y2 = 0f
                        radius = 0f; startAngle = 0f; endAngle = 360f
                        textValue = ""; textHeight = 2.5f
                        polyClosed = false
                        polyPts.clear()
                        pendingPolyX = null
                        if (entities.size >= maxEntities) break
                        continue
                    }

                    when (code) {
                        8 -> layer = value
                        62 -> colorIdx = value.toIntOrNull() ?: 7
                        10 -> {
                            val v = value.toFloatOrNull() ?: 0f
                            if (currentType == "LWPOLYLINE") {
                                pendingPolyX = v
                            } else {
                                x1 = v
                            }
                        }
                        20 -> {
                            val v = value.toFloatOrNull() ?: 0f
                            if (currentType == "LWPOLYLINE") {
                                val px = pendingPolyX
                                if (px != null) {
                                    polyPts.add(px to v)
                                    pendingPolyX = null
                                }
                            } else {
                                y1 = v
                            }
                        }
                        11 -> x2 = value.toFloatOrNull() ?: 0f
                        21 -> y2 = value.toFloatOrNull() ?: 0f
                        40 -> {
                            val v = value.toFloatOrNull() ?: 0f
                            if (currentType == "TEXT" || currentType == "MTEXT") textHeight = v else radius = v
                        }
                        50 -> startAngle = value.toFloatOrNull() ?: 0f
                        51 -> endAngle = value.toFloatOrNull() ?: 360f
                        70 -> if (currentType == "LWPOLYLINE") {
                            polyClosed = ((value.toIntOrNull() ?: 0) and 1) != 0
                        }
                        1, 3 -> if (currentType == "TEXT" || currentType == "MTEXT") {
                            textValue += value
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }

        if (entities.isEmpty() || !minX.isFinite()) return null
        return DxfDrawing(
            entities = entities,
            layers = layers,
            minX = minX,
            minY = minY,
            maxX = max(maxX, minX + 1f),
            maxY = max(maxY, minY + 1f)
        )
    }

    // -------------------------------------------------------------------------
    // SHARED IO / BINARY HELPERS
    // -------------------------------------------------------------------------

    private fun readZipEntriesMap(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        predicate: (String) -> Boolean,
        maxEntries: Int,
        maxEntryBytes: Int
    ): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        try {
            if (localPath != null) {
                val file = File(localPath)
                if (!file.exists()) return emptyMap()
                ZipFile(file).use { zf ->
                    val en = zf.entries()
                    while (en.hasMoreElements() && result.size < maxEntries) {
                        val entry: ZipEntry = en.nextElement()
                        if (!entry.isDirectory && predicate(entry.name)) {
                            zf.getInputStream(entry).use { input ->
                                result[entry.name] = readBoundedBytes(input, maxEntryBytes)
                            }
                        }
                    }
                }
            } else if (contentUri != null && context != null) {
                context.contentResolver.openInputStream(contentUri)?.use { raw ->
                    ZipInputStream(raw).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null && result.size < maxEntries) {
                            if (!entry.isDirectory && predicate(entry.name)) {
                                result[entry.name] = readBoundedBytes(zis, maxEntryBytes)
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buf, 0, min(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun openStream(context: Context?, localPath: String?, contentUri: Uri?): InputStream? {
        return try {
            when {
                localPath != null -> File(localPath).takeIf { it.exists() }?.inputStream()
                contentUri != null && context != null -> context.contentResolver.openInputStream(contentUri)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readHeaderBytes(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxBytes: Int
    ): ByteArray? {
        return openStream(context, localPath, contentUri)?.use { input ->
            readBoundedBytes(input, maxBytes)
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxWidth: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxWidth) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractEmbeddedPngOrJpeg(bytes: ByteArray, maxWidth: Int): Bitmap? {
        val pngStart = indexOfBytes(bytes, PNG_SIGNATURE)
        if (pngStart >= 0 && pngStart < bytes.size - 64) {
            val bmp = decodeSampledBitmap(bytes.copyOfRange(pngStart, bytes.size), maxWidth)
            if (bmp != null) return bmp
        }
        val jpgStart = indexOfBytes(bytes, JPEG_SIGNATURE)
        if (jpgStart >= 0 && jpgStart < bytes.size - 64) {
            val bmp = decodeSampledBitmap(bytes.copyOfRange(jpgStart, bytes.size), maxWidth)
            if (bmp != null) return bmp
        }
        return null
    }

    private fun extractLegacyBinaryText(file: File, maxBytes: Int, maxLines: Int): List<String> {
        val bytes = try {
            file.inputStream().use { readBoundedBytes(it, maxBytes) }
        } catch (_: Exception) {
            return emptyList()
        }
        // Scan UTF-16LE runs (standard inside OLE2 .doc / .ppt files for CJK & Latin text)
        val lines = LinkedHashSet<String>()
        val cur = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size && lines.size < maxLines) {
            val ch = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i].toInt() and 0xFF)
            val isPrintable = ch in 0x4E00..0x9FFF || ch in 0x3000..0x303F || ch in 0xFF00..0xFFEF ||
                ch in 0x20..0x7E
            if (isPrintable) {
                cur.append(ch.toChar())
            } else {
                if (cur.length >= 6) {
                    val s = cur.toString().trim()
                    if (s.length >= 6 && s.any { it.code > 127 || it.isLetter() } &&
                        !s.startsWith("Root Entry") && !s.startsWith("PowerPoint") && !s.startsWith("Microsoft")
                    ) {
                        lines.add(s)
                    }
                }
                cur.clear()
            }
            i += 2
        }
        return lines.toList()
    }

    private fun stripRtfToPlainText(rtf: String): String {
        return rtf
            .replace(Regex("\\\\par\\b"), "\n")
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val limit = haystack.size - needle.size
        outer@ for (i in 0..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
