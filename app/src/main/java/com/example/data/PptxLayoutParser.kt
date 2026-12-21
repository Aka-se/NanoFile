package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

data class SlideTextRun(
    val text: String,
    val fontSizePt: Float? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val colorArgb: Int? = null
)

data class SlideTextParagraph(
    val runs: List<SlideTextRun>,
    val align: String = "l", // "l", "ctr", "r", "just"
    val level: Int = 0,
    val bulletChar: String? = null,
    val autoNumbered: Boolean = false,
    val spaceBeforePt: Float = 0f,
    val spaceAfterPt: Float = 2f
)

data class SlideTableCell(
    val text: String,
    val fillColorArgb: Int? = null,
    val textColorArgb: Int? = null,
    val bold: Boolean = false,
    val fontSizePt: Float = 11f,
    val align: String = "l"
)

sealed interface SlideElement {
    val x: Float
    val y: Float
    val w: Float
    val h: Float

    data class Picture(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val zipEntryPath: String,
        val rotationDeg: Float = 0f
    ) : SlideElement

    data class Shape(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val presetGeom: String = "rect",
        val fillColorArgb: Int? = null,
        val strokeColorArgb: Int? = null,
        val strokeWidthPt: Float = 0f,
        val rotationDeg: Float = 0f,
        val paragraphs: List<SlideTextParagraph> = emptyList(),
        val verticalAlign: String = "t", // "t", "ctr", "b"
        val defaultFontSizePt: Float = 16f,
        val isPlaceholderTitle: Boolean = false
    ) : SlideElement

    data class Connector(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val flipH: Boolean = false,
        val flipV: Boolean = false,
        val strokeColorArgb: Int = 0xFF6B7280.toInt(),
        val strokeWidthPt: Float = 1.2f
    ) : SlideElement

    data class Table(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val colWeights: List<Float>,
        val rows: List<List<SlideTableCell>>
    ) : SlideElement
}

data class SlideLayoutPage(
    val index: Int,
    val backgroundColorArgb: Int? = null,
    val backgroundImageEntry: String? = null,
    val elements: List<SlideElement> = emptyList(),
    val notes: String? = null,
    val plainTitle: String = "",
    val plainParagraphs: List<String> = emptyList()
)

data class PptxLayoutDocument(
    val slideWidthPt: Float = 960f,
    val slideHeightPt: Float = 540f,
    val slides: List<SlideLayoutPage> = emptyList(),
    val isLegacyBinary: Boolean = false
) {
    val aspectRatio: Float
        get() = (slideWidthPt / slideHeightPt.coerceAtLeast(1f)).coerceIn(0.55f, 2.5f)
}

/**
 * Full OOXML (.pptx/.ppsx) slide layout parser that preserves exact page aspect ratio,
 * slide order, theme colors, slide/layout/master backgrounds, placeholder geometry inheritance,
 * recursive group transforms, multiple pictures, shapes, tables, connectors, and styled typography.
 */
object PptxLayoutParser {

    private const val DEFAULT_SLIDE_CX_EMU = 12_192_000L // 13.333 in (16:9 widescreen, 960pt)
    private const val DEFAULT_SLIDE_CY_EMU = 6_858_000L  // 7.5 in (540pt)
    private const val EMU_PER_PT = 12_700f

    private data class RectNorm(val x: Float, val y: Float, val w: Float, val h: Float)

    private data class PlaceholderSpec(
        val type: String?,
        val idx: String?,
        val rect: RectNorm,
        val defaultFontPt: Float
    )

    private data class LayoutTemplate(
        val bgColorArgb: Int? = null,
        val bgImageEntry: String? = null,
        val placeholders: List<PlaceholderSpec> = emptyList(),
        val staticElements: List<SlideElement> = emptyList(),
        val masterEntryPath: String? = null
    )

    private data class GroupTransform(
        val offX: Long,
        val offY: Long,
        val extW: Long,
        val extH: Long,
        val chOffX: Long,
        val chOffY: Long,
        val chExtW: Long,
        val chExtH: Long
    )

    fun parse(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxSlides: Int = 80
    ): PptxLayoutDocument {
        val lowerName = (localPath ?: contentUri?.toString() ?: "").lowercase(Locale.ROOT)
        if (lowerName.endsWith(".ppt")) {
            return parseLegacyBinaryPpt(context, localPath, contentUri)
        }

        val xmlEntries = readRelevantXmlEntries(context, localPath, contentUri, maxSlides)
        if (xmlEntries.isEmpty()) {
            return PptxLayoutDocument()
        }

        val themeColors = parseThemeColors(
            xmlEntries.entries.firstOrNull { it.key.startsWith("ppt/theme/theme", true) && it.key.endsWith(".xml", true) }?.value
        )

        val presRels = parseRelationships(
            xmlEntries.entries.firstOrNull { it.key.equals("ppt/_rels/presentation.xml.rels", true) }?.value,
            baseDir = "ppt"
        )
        val (slideCx, slideCy, orderedSlidePaths) = parsePresentationMeta(
            xmlEntries.entries.firstOrNull { it.key.equals("ppt/presentation.xml", true) }?.value,
            presRels
        )

        val slideWidthPt = slideCx / EMU_PER_PT
        val slideHeightPt = slideCy / EMU_PER_PT

        // Determine final ordered slide entry paths
        val slidePaths: List<String> = if (orderedSlidePaths.isNotEmpty()) {
            orderedSlidePaths.filter { path -> xmlEntries.keys.any { it.equals(path, true) } }.take(maxSlides)
        } else {
            val regex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
            xmlEntries.keys
                .mapNotNull { k -> regex.matchEntire(k)?.let { m -> m.groupValues[1].toInt() to k } }
                .sortedBy { it.first }
                .take(maxSlides)
                .map { it.second }
        }

        if (slidePaths.isEmpty()) {
            return PptxLayoutDocument(slideWidthPt = slideWidthPt, slideHeightPt = slideHeightPt)
        }

        // Case-insensitive lookup map
        val lookup = HashMap<String, ByteArray>(xmlEntries.size)
        xmlEntries.forEach { (k, v) -> lookup[k.lowercase(Locale.ROOT)] = v }

        // Parse slide masters first
        val masterCache = HashMap<String, LayoutTemplate>()
        xmlEntries.keys
            .filter { it.startsWith("ppt/slideMasters/slideMaster", true) && it.endsWith(".xml", true) }
            .forEach { masterPath ->
                val relsPath = toRelsPath(masterPath)
                val rels = parseRelationships(lookup[relsPath.lowercase(Locale.ROOT)], baseDir = "ppt/slideMasters")
                masterCache[masterPath.lowercase(Locale.ROOT)] = parseTemplateXml(
                    xmlBytes = lookup[masterPath.lowercase(Locale.ROOT)] ?: return@forEach,
                    rels = rels,
                    slideCx = slideCx,
                    slideCy = slideCy,
                    themeColors = themeColors,
                    parentTemplate = null
                )
            }

        // Parse slide layouts (inheriting master backgrounds/placeholders)
        val layoutCache = HashMap<String, LayoutTemplate>()
        xmlEntries.keys
            .filter { it.startsWith("ppt/slideLayouts/slideLayout", true) && it.endsWith(".xml", true) }
            .forEach { layoutPath ->
                val relsPath = toRelsPath(layoutPath)
                val rels = parseRelationships(lookup[relsPath.lowercase(Locale.ROOT)], baseDir = "ppt/slideLayouts")
                val masterPath = rels.values.firstOrNull { it.contains("slideMasters/", true) }
                val parentMaster = masterPath?.let { masterCache[it.lowercase(Locale.ROOT)] }
                layoutCache[layoutPath.lowercase(Locale.ROOT)] = parseTemplateXml(
                    xmlBytes = lookup[layoutPath.lowercase(Locale.ROOT)] ?: return@forEach,
                    rels = rels,
                    slideCx = slideCx,
                    slideCy = slideCy,
                    themeColors = themeColors,
                    parentTemplate = parentMaster
                ).copy(masterEntryPath = masterPath)
            }

        val pages = slidePaths.mapIndexed { idx, slidePath ->
            val slideBytes = lookup[slidePath.lowercase(Locale.ROOT)] ?: return@mapIndexed SlideLayoutPage(idx + 1)
            val relsPath = toRelsPath(slidePath)
            val slideRels = parseRelationships(lookup[relsPath.lowercase(Locale.ROOT)], baseDir = "ppt/slides")
            val layoutTarget = slideRels.values.firstOrNull { it.contains("slideLayouts/", true) }
            val layout = layoutTarget?.let { layoutCache[it.lowercase(Locale.ROOT)] }
            val master = layout?.masterEntryPath?.let { masterCache[it.lowercase(Locale.ROOT)] }
                ?: masterCache.values.firstOrNull()

            val notesTarget = slideRels.values.firstOrNull { it.contains("notesSlides/", true) }
            val notesText = notesTarget?.let { lookup[it.lowercase(Locale.ROOT)] }
                ?.let { extractPlainParagraphs(it) }
                ?.filter { it.isNotBlank() && !it.all(Char::isDigit) }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }

            parseSlideXml(
                slideIndex = idx + 1,
                xmlBytes = slideBytes,
                rels = slideRels,
                slideCx = slideCx,
                slideCy = slideCy,
                themeColors = themeColors,
                layoutTemplate = layout,
                masterTemplate = master,
                notes = notesText
            )
        }

        return PptxLayoutDocument(
            slideWidthPt = slideWidthPt,
            slideHeightPt = slideHeightPt,
            slides = pages,
            isLegacyBinary = false
        )
    }

    private fun parseLegacyBinaryPpt(
        context: Context?,
        localPath: String?,
        contentUri: Uri?
    ): PptxLayoutDocument {
        val file = localPath?.let { File(it) }
        val lines = if (file != null && file.exists()) {
            extractLegacyStrings(file, maxBytes = 512 * 1024, maxLines = 120)
        } else emptyList()
        if (lines.isEmpty()) {
            return PptxLayoutDocument(isLegacyBinary = true)
        }
        val slides = lines.chunked(6).mapIndexed { idx, chunk ->
            val title = chunk.firstOrNull().orEmpty()
            val body = chunk.drop(1)
            val elements = mutableListOf<SlideElement>()
            if (title.isNotBlank()) {
                elements.add(
                    SlideElement.Shape(
                        x = 0.07f, y = 0.10f, w = 0.86f, h = 0.18f,
                        paragraphs = listOf(
                            SlideTextParagraph(
                                runs = listOf(SlideTextRun(title, fontSizePt = 28f, bold = true, colorArgb = 0xFF14171F.toInt()))
                            )
                        ),
                        verticalAlign = "ctr",
                        defaultFontSizePt = 28f,
                        isPlaceholderTitle = true
                    )
                )
            }
            if (body.isNotEmpty()) {
                elements.add(
                    SlideElement.Shape(
                        x = 0.07f, y = 0.32f, w = 0.86f, h = 0.58f,
                        paragraphs = body.map { line ->
                            SlideTextParagraph(
                                runs = listOf(SlideTextRun(line, fontSizePt = 17f, colorArgb = 0xFF2B313D.toInt())),
                                bulletChar = "•"
                            )
                        },
                        defaultFontSizePt = 17f
                    )
                )
            }
            SlideLayoutPage(
                index = idx + 1,
                backgroundColorArgb = 0xFFFFFFFF.toInt(),
                elements = elements,
                plainTitle = title,
                plainParagraphs = body
            )
        }
        return PptxLayoutDocument(slides = slides, isLegacyBinary = true)
    }

    private fun readRelevantXmlEntries(
        context: Context?,
        localPath: String?,
        contentUri: Uri?,
        maxSlides: Int
    ): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        val maxEntries = maxSlides * 3 + 40
        val maxEntryBytes = 768 * 1024

        fun wantsEntry(name: String): Boolean {
            val lower = name.lowercase(Locale.ROOT)
            return lower == "ppt/presentation.xml" ||
                lower == "ppt/_rels/presentation.xml.rels" ||
                (lower.startsWith("ppt/theme/") && lower.endsWith(".xml")) ||
                (lower.startsWith("ppt/slides/") && (lower.endsWith(".xml") || lower.endsWith(".rels"))) ||
                (lower.startsWith("ppt/slidelayouts/") && (lower.endsWith(".xml") || lower.endsWith(".rels"))) ||
                (lower.startsWith("ppt/slidemasters/") && (lower.endsWith(".xml") || lower.endsWith(".rels"))) ||
                (lower.startsWith("ppt/notesslides/") && lower.endsWith(".xml"))
        }

        try {
            if (localPath != null) {
                val file = File(localPath)
                if (!file.exists()) return emptyMap()
                ZipFile(file).use { zf ->
                    val en = zf.entries()
                    while (en.hasMoreElements() && result.size < maxEntries) {
                        val e = en.nextElement()
                        if (e.isDirectory || !wantsEntry(e.name)) continue
                        if (e.size > maxEntryBytes) continue
                        val bytes = zf.getInputStream(e).use { it.readBytes() }
                        if (bytes.size <= maxEntryBytes) result[e.name] = bytes
                    }
                }
            } else if (contentUri != null && context != null) {
                context.contentResolver.openInputStream(contentUri)?.use { raw ->
                    ZipInputStream(raw).use { zis ->
                        var e = zis.nextEntry
                        while (e != null && result.size < maxEntries) {
                            if (!e.isDirectory && wantsEntry(e.name)) {
                                val bytes = zis.readBytes()
                                if (bytes.size <= maxEntryBytes) result[e.name] = bytes
                            }
                            zis.closeEntry()
                            e = zis.nextEntry
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun toRelsPath(xmlPath: String): String {
        val slash = xmlPath.lastIndexOf('/')
        if (slash < 0) return "_rels/$xmlPath.rels"
        val dir = xmlPath.substring(0, slash)
        val file = xmlPath.substring(slash + 1)
        return "$dir/_rels/$file.rels"
    }

    private fun resolveRelativeZipPath(baseDir: String, target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        val parts = ArrayList(baseDir.split('/').filter { it.isNotEmpty() })
        for (seg in target.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    private fun parseRelationships(relsBytes: ByteArray?, baseDir: String): Map<String, String> {
        if (relsBytes == null) return emptyMap()
        val map = HashMap<String, String>()
        try {
            val p = newXmlParser(relsBytes)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name.substringAfter(':') == "Relationship") {
                    val id = p.getAttributeValue(null, "Id")
                    val target = p.getAttributeValue(null, "Target")
                    val mode = p.getAttributeValue(null, "TargetMode")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank() && !mode.equals("External", true)) {
                        map[id] = resolveRelativeZipPath(baseDir, target)
                    }
                }
                ev = p.next()
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun parsePresentationMeta(
        presBytes: ByteArray?,
        presRels: Map<String, String>
    ): Triple<Long, Long, List<String>> {
        var cx = DEFAULT_SLIDE_CX_EMU
        var cy = DEFAULT_SLIDE_CY_EMU
        val slideOrder = mutableListOf<String>()
        if (presBytes == null) return Triple(cx, cy, slideOrder)
        try {
            val p = newXmlParser(presBytes)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (p.name.substringAfter(':')) {
                        "sldSz" -> {
                            p.getAttributeValue(null, "cx")?.toLongOrNull()?.takeIf { it > 0L }?.let { cx = it }
                            p.getAttributeValue(null, "cy")?.toLongOrNull()?.takeIf { it > 0L }?.let { cy = it }
                        }
                        "sldId" -> {
                            val rId = attrValue(p, "id") // r:id
                            if (!rId.isNullOrBlank()) {
                                presRels[rId]?.let { slideOrder.add(it) }
                            }
                        }
                    }
                }
                ev = p.next()
            }
        } catch (_: Exception) {
        }
        return Triple(cx, cy, slideOrder)
    }

    private fun parseThemeColors(themeBytes: ByteArray?): Map<String, Int> {
        val colors = mutableMapOf(
            "dk1" to 0xFF14171F.toInt(),
            "lt1" to 0xFFFFFFFF.toInt(),
            "dk2" to 0xFF334155.toInt(),
            "lt2" to 0xFFF1F5F9.toInt(),
            "accent1" to 0xFF2563EB.toInt(),
            "accent2" to 0xFFD04A2B.toInt(),
            "accent3" to 0xFF16A34A.toInt(),
            "accent4" to 0xFF7C3AED.toInt(),
            "accent5" to 0xFF0891B2.toInt(),
            "accent6" to 0xFFD97706.toInt(),
            "hlink" to 0xFF2563EB.toInt(),
            "folHlink" to 0xFF7C3AED.toInt()
        )
        if (themeBytes != null) {
            try {
                val p = newXmlParser(themeBytes)
                var ev = p.eventType
                var inClrScheme = false
                var currentKey: String? = null
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            val tag = p.name.substringAfter(':')
                            if (tag == "clrScheme") {
                                inClrScheme = true
                            } else if (inClrScheme && currentKey == null && tag in colors.keys) {
                                currentKey = tag
                            } else if (inClrScheme && currentKey != null) {
                                if (tag == "srgbClr") {
                                    parseHexRgb(p.getAttributeValue(null, "val"))?.let { colors[currentKey!!] = it }
                                } else if (tag == "sysClr") {
                                    parseHexRgb(p.getAttributeValue(null, "lastClr"))?.let { colors[currentKey!!] = it }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val tag = p.name.substringAfter(':')
                            if (tag == "clrScheme") inClrScheme = false
                            else if (tag == currentKey) currentKey = null
                        }
                    }
                    ev = p.next()
                }
            } catch (_: Exception) {
            }
        }
        // Standard OOXML scheme aliases
        colors["tx1"] = colors["dk1"]!!
        colors["bg1"] = colors["lt1"]!!
        colors["tx2"] = colors["dk2"]!!
        colors["bg2"] = colors["lt2"]!!
        return colors
    }

    private fun parseTemplateXml(
        xmlBytes: ByteArray,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        parentTemplate: LayoutTemplate?
    ): LayoutTemplate {
        val parsed = parseSlideOrTemplateCore(
            xmlBytes = xmlBytes,
            rels = rels,
            slideCx = slideCx,
            slideCy = slideCy,
            themeColors = themeColors,
            layoutTemplate = parentTemplate,
            masterTemplate = null,
            isTemplate = true
        )
        val mergedPlaceholders = ArrayList(parsed.placeholders)
        parentTemplate?.placeholders?.forEach { parentPh ->
            val exists = mergedPlaceholders.any {
                (parentPh.type != null && it.type == parentPh.type) ||
                    (parentPh.idx != null && it.idx == parentPh.idx)
            }
            if (!exists) mergedPlaceholders.add(parentPh)
        }
        return LayoutTemplate(
            bgColorArgb = parsed.bgColorArgb ?: parentTemplate?.bgColorArgb,
            bgImageEntry = parsed.bgImageEntry ?: parentTemplate?.bgImageEntry,
            placeholders = mergedPlaceholders,
            staticElements = (parentTemplate?.staticElements.orEmpty() + parsed.staticElements).take(12)
        )
    }

    private fun parseSlideXml(
        slideIndex: Int,
        xmlBytes: ByteArray,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        layoutTemplate: LayoutTemplate?,
        masterTemplate: LayoutTemplate?,
        notes: String?
    ): SlideLayoutPage {
        val parsed = parseSlideOrTemplateCore(
            xmlBytes = xmlBytes,
            rels = rels,
            slideCx = slideCx,
            slideCy = slideCy,
            themeColors = themeColors,
            layoutTemplate = layoutTemplate,
            masterTemplate = masterTemplate,
            isTemplate = false
        )

        val bgColor = parsed.bgColorArgb
            ?: layoutTemplate?.bgColorArgb
            ?: masterTemplate?.bgColorArgb
            ?: 0xFFFFFFFF.toInt()
        val bgImage = parsed.bgImageEntry
            ?: layoutTemplate?.bgImageEntry
            ?: masterTemplate?.bgImageEntry

        // Combine subtle static decorative background elements from layout/master behind slide elements
        val combinedElements = ArrayList<SlideElement>(parsed.elements.size + 6)
        layoutTemplate?.staticElements?.forEach { combinedElements.add(it) }
        combinedElements.addAll(parsed.elements)

        // Extract plain title & paragraphs for snippets/fallback
        val titleShape = parsed.elements.filterIsInstance<SlideElement.Shape>()
            .firstOrNull { it.isPlaceholderTitle && it.paragraphs.isNotEmpty() }
        val allTextLines = parsed.elements.filterIsInstance<SlideElement.Shape>()
            .flatMap { shape -> shape.paragraphs.map { p -> p.runs.joinToString("") { it.text }.trim() } }
            .filter { it.isNotEmpty() }
        val plainTitle = titleShape?.paragraphs?.firstOrNull()?.runs?.joinToString("") { it.text }?.trim()
            ?: allTextLines.firstOrNull().orEmpty()
        val plainBody = allTextLines.filterNot { it == plainTitle }

        return SlideLayoutPage(
            index = slideIndex,
            backgroundColorArgb = bgColor,
            backgroundImageEntry = bgImage,
            elements = combinedElements,
            notes = notes,
            plainTitle = plainTitle,
            plainParagraphs = plainBody
        )
    }

    private data class CoreParseResult(
        val bgColorArgb: Int?,
        val bgImageEntry: String?,
        val elements: List<SlideElement>,
        val placeholders: List<PlaceholderSpec>,
        val staticElements: List<SlideElement>
    )

    private fun parseSlideOrTemplateCore(
        xmlBytes: ByteArray,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        layoutTemplate: LayoutTemplate?,
        masterTemplate: LayoutTemplate?,
        isTemplate: Boolean
    ): CoreParseResult {
        var bgColor: Int? = null
        var bgImage: String? = null
        val elements = mutableListOf<SlideElement>()
        val placeholders = mutableListOf<PlaceholderSpec>()
        val staticElements = mutableListOf<SlideElement>()

        try {
            val p = newXmlParser(xmlBytes)
            val groupStack = ArrayDeque<GroupTransform>()
            var ev = p.eventType

            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (p.name.substringAfter(':')) {
                        "bg" -> {
                            val (c, img) = parseBackgroundElement(p, rels, themeColors)
                            if (c != null) bgColor = c
                            if (img != null) bgImage = img
                        }
                        "grpSp" -> {
                            val groupXfrm = parseGroupTransformAndChildren(
                                p = p,
                                rels = rels,
                                slideCx = slideCx,
                                slideCy = slideCy,
                                themeColors = themeColors,
                                layoutTemplate = layoutTemplate,
                                masterTemplate = masterTemplate,
                                groupStack = groupStack,
                                isTemplate = isTemplate,
                                elementsOut = elements,
                                placeholdersOut = placeholders,
                                staticOut = staticElements
                            )
                            // Already consumed up to </grpSp>
                            if (groupXfrm != null) { /* handled recursively */ }
                        }
                        "pic" -> {
                            val pic = parsePictureElement(p, rels, slideCx, slideCy, groupStack)
                            if (pic != null) {
                                if (isTemplate) staticElements.add(pic) else elements.add(pic)
                            }
                        }
                        "sp" -> {
                            val (shape, phSpec, isPh) = parseShapeElement(
                                p = p,
                                slideCx = slideCx,
                                slideCy = slideCy,
                                themeColors = themeColors,
                                layoutTemplate = layoutTemplate,
                                masterTemplate = masterTemplate,
                                groupStack = groupStack
                            )
                            if (isTemplate) {
                                if (phSpec != null) {
                                    placeholders.add(phSpec)
                                } else if (shape != null && shape.paragraphs.isEmpty() && (shape.fillColorArgb != null || shape.strokeColorArgb != null)) {
                                    staticElements.add(shape)
                                }
                            } else if (shape != null) {
                                elements.add(shape)
                            }
                        }
                        "cxnSp" -> {
                            val conn = parseConnectorElement(p, slideCx, slideCy, themeColors, groupStack)
                            if (conn != null) {
                                if (isTemplate) staticElements.add(conn) else elements.add(conn)
                            }
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(p, slideCx, slideCy, themeColors, groupStack)
                            if (tbl != null && !isTemplate) {
                                elements.add(tbl)
                            }
                        }
                    }
                }
                ev = p.next()
            }
        } catch (_: Exception) {
        }

        return CoreParseResult(
            bgColorArgb = bgColor,
            bgImageEntry = bgImage,
            elements = elements,
            placeholders = placeholders,
            staticElements = staticElements
        )
    }

    private fun parseGroupTransformAndChildren(
        p: XmlPullParser,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        layoutTemplate: LayoutTemplate?,
        masterTemplate: LayoutTemplate?,
        groupStack: ArrayDeque<GroupTransform>,
        isTemplate: Boolean,
        elementsOut: MutableList<SlideElement>,
        placeholdersOut: MutableList<PlaceholderSpec>,
        staticOut: MutableList<SlideElement>
    ): GroupTransform? {
        val startDepth = p.depth
        var pushed = false
        var offX = 0L; var offY = 0L; var extW = 0L; var extH = 0L
        var chOffX = 0L; var chOffY = 0L; var chExtW = 0L; var chExtH = 0L
        var inGrpSpPr = false

        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "grpSpPr" -> inGrpSpPr = true
                        "off" -> if (inGrpSpPr) {
                            offX = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            offY = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> if (inGrpSpPr) {
                            extW = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            extH = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                        "chOff" -> if (inGrpSpPr) {
                            chOffX = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            chOffY = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "chExt" -> if (inGrpSpPr) {
                            chExtW = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            chExtH = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                        "grpSp" -> {
                            parseGroupTransformAndChildren(
                                p, rels, slideCx, slideCy, themeColors, layoutTemplate, masterTemplate,
                                groupStack, isTemplate, elementsOut, placeholdersOut, staticOut
                            )
                        }
                        "pic" -> {
                            val pic = parsePictureElement(p, rels, slideCx, slideCy, groupStack)
                            if (pic != null) {
                                if (isTemplate) staticOut.add(pic) else elementsOut.add(pic)
                            }
                        }
                        "sp" -> {
                            val (shape, phSpec, _) = parseShapeElement(
                                p, slideCx, slideCy, themeColors, layoutTemplate, masterTemplate, groupStack
                            )
                            if (isTemplate) {
                                if (phSpec != null) placeholdersOut.add(phSpec)
                                else if (shape != null && shape.paragraphs.isEmpty() && (shape.fillColorArgb != null || shape.strokeColorArgb != null)) {
                                    staticOut.add(shape)
                                }
                            } else if (shape != null) {
                                elementsOut.add(shape)
                            }
                        }
                        "cxnSp" -> {
                            val conn = parseConnectorElement(p, slideCx, slideCy, themeColors, groupStack)
                            if (conn != null) {
                                if (isTemplate) staticOut.add(conn) else elementsOut.add(conn)
                            }
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(p, slideCx, slideCy, themeColors, groupStack)
                            if (tbl != null && !isTemplate) elementsOut.add(tbl)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "grpSpPr" && inGrpSpPr) {
                        inGrpSpPr = false
                        if (extW > 0L && extH > 0L && chExtW > 0L && chExtH > 0L) {
                            groupStack.addLast(GroupTransform(offX, offY, extW, extH, chOffX, chOffY, chExtW, chExtH))
                            pushed = true
                        }
                    } else if (tag == "grpSp" && p.depth == startDepth) {
                        if (pushed && groupStack.isNotEmpty()) groupStack.removeLast()
                        return null
                    }
                }
            }
            ev = p.next()
        }
        if (pushed && groupStack.isNotEmpty()) groupStack.removeLast()
        return null
    }

    private fun parseBackgroundElement(
        p: XmlPullParser,
        rels: Map<String, String>,
        themeColors: Map<String, Int>
    ): Pair<Int?, String?> {
        val startDepth = p.depth
        var solidColor: Int? = null
        var bgImg: String? = null
        var inSolid = false
        var inGrad = false
        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "solidFill" -> inSolid = true
                        "gradFill" -> inGrad = true
                        "srgbClr", "schemeClr", "sysClr" -> {
                            if (inSolid || (inGrad && solidColor == null) || p.depth == startDepth + 2) {
                                val c = parseColorTag(p, themeColors)
                                if (c != null) solidColor = c
                            }
                        }
                        "blip" -> {
                            val rId = attrValue(p, "embed")
                            if (!rId.isNullOrBlank()) {
                                val target = rels[rId]
                                if (target != null && isRasterMedia(target)) bgImg = target
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "solidFill") inSolid = false
                    else if (tag == "gradFill") inGrad = false
                    else if (tag == "bg" && p.depth == startDepth) break
                }
            }
            ev = p.next()
        }
        return solidColor to bgImg
    }

    private fun parsePictureElement(
        p: XmlPullParser,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long,
        groupStack: ArrayDeque<GroupTransform>
    ): SlideElement.Picture? {
        val startDepth = p.depth
        var embedId: String? = null
        var x = 0L; var y = 0L; var w = 0L; var h = 0L
        var rotDeg = 0f
        var inXfrm = false
        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (p.name.substringAfter(':')) {
                        "blip" -> {
                            val id = attrValue(p, "embed")
                            if (!id.isNullOrBlank()) embedId = id
                        }
                        "xfrm" -> {
                            inXfrm = true
                            p.getAttributeValue(null, "rot")?.toLongOrNull()?.let { rotDeg = it / 60_000f }
                        }
                        "off" -> if (inXfrm) {
                            x = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            y = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> if (inXfrm) {
                            w = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            h = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "xfrm") inXfrm = false
                    else if (tag == "pic" && p.depth == startDepth) break
                }
            }
            ev = p.next()
        }
        val target = embedId?.let { rels[it] } ?: return null
        if (!isRasterMedia(target) || w <= 0L || h <= 0L) return null
        val rect = mapEmuRect(x, y, w, h, slideCx, slideCy, groupStack)
        return SlideElement.Picture(
            x = rect.x, y = rect.y, w = rect.w, h = rect.h,
            zipEntryPath = target,
            rotationDeg = rotDeg
        )
    }

    private fun parseShapeElement(
        p: XmlPullParser,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        layoutTemplate: LayoutTemplate?,
        masterTemplate: LayoutTemplate?,
        groupStack: ArrayDeque<GroupTransform>
    ): Triple<SlideElement.Shape?, PlaceholderSpec?, Boolean> {
        val startDepth = p.depth
        var phType: String? = null
        var phIdx: String? = null
        var isPh = false
        var hasOwnXfrm = false
        var x = 0L; var y = 0L; var w = 0L; var h = 0L
        var rotDeg = 0f
        var presetGeom = "rect"
        var fillColor: Int? = null
        var noFill = false
        var strokeColor: Int? = null
        var strokeWidthPt = 0f
        var verticalAlign = "t"
        val paragraphs = mutableListOf<SlideTextParagraph>()

        var inSpPr = false
        var inXfrm = false
        var inLn = false
        var inSolidFill = false
        var inStyle = false
        var inTxBody = false

        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "ph" -> {
                            isPh = true
                            phType = p.getAttributeValue(null, "type")
                            phIdx = p.getAttributeValue(null, "idx")
                        }
                        "spPr" -> inSpPr = true
                        "style" -> inStyle = true
                        "xfrm" -> if (inSpPr) {
                            inXfrm = true
                            p.getAttributeValue(null, "rot")?.toLongOrNull()?.let { rotDeg = it / 60_000f }
                        }
                        "off" -> if (inXfrm) {
                            x = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            y = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> if (inXfrm) {
                            w = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            h = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                            if (w > 0L && h > 0L) hasOwnXfrm = true
                        }
                        "prstGeom" -> if (inSpPr) {
                            p.getAttributeValue(null, "prst")?.let { presetGeom = it }
                        }
                        "noFill" -> if (inSpPr && !inLn) noFill = true
                        "solidFill" -> if (inSpPr) inSolidFill = true
                        "ln" -> if (inSpPr) {
                            inLn = true
                            val lnW = p.getAttributeValue(null, "w")?.toLongOrNull() ?: 12700L
                            strokeWidthPt = (lnW / EMU_PER_PT).coerceIn(0.6f, 6f)
                        }
                        "srgbClr", "schemeClr", "sysClr" -> {
                            if (inSpPr && inSolidFill) {
                                val c = parseColorTag(p, themeColors)
                                if (c != null) {
                                    if (inLn) strokeColor = c else fillColor = c
                                }
                            } else if (inStyle && fillColor == null && !noFill) {
                                // Only pick style fillRef if explicitly inside fillRef (checked below)
                            }
                        }
                        "fillRef" -> if (inStyle && fillColor == null && !noFill) {
                            val idxVal = p.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                            val styleColor = parseFirstColorInsideElement(p, "fillRef", themeColors)
                            if (idxVal > 0 && styleColor != null) fillColor = styleColor
                        }
                        "txBody" -> inTxBody = true
                        "bodyPr" -> if (inTxBody) {
                            p.getAttributeValue(null, "anchor")?.let { verticalAlign = it }
                        }
                        "p" -> if (inTxBody) {
                            val para = parseTextParagraph(p, themeColors)
                            if (para != null) paragraphs.add(para)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "xfrm" -> inXfrm = false
                        "solidFill" -> inSolidFill = false
                        "ln" -> inLn = false
                        "spPr" -> inSpPr = false
                        "style" -> inStyle = false
                        "txBody" -> inTxBody = false
                        "sp" -> if (p.depth == startDepth) break
                    }
                }
            }
            ev = p.next()
        }

        val inheritedPh = if (isPh) findMatchingPlaceholder(phType, phIdx, layoutTemplate, masterTemplate) else null
        val rect: RectNorm? = when {
            hasOwnXfrm -> mapEmuRect(x, y, w, h, slideCx, slideCy, groupStack)
            inheritedPh != null -> inheritedPh.rect
            isPh -> fallbackPlaceholderRect(phType)
            else -> null
        }

        val defaultFontPt = when (phType) {
            "ctrTitle" -> 38f
            "title" -> 30f
            "subTitle" -> 20f
            "sldNum", "dt", "ftr" -> 11f
            else -> inheritedPh?.defaultFontPt ?: 16f
        }

        val phSpec = if (isPh && rect != null) {
            PlaceholderSpec(type = phType, idx = phIdx, rect = rect, defaultFontPt = defaultFontPt)
        } else null

        if (rect == null) return Triple(null, phSpec, isPh)

        // Skip invisible empty placeholders on real slides
        if (paragraphs.isEmpty() && fillColor == null && strokeColor == null) {
            return Triple(null, phSpec, isPh)
        }

        val shape = SlideElement.Shape(
            x = rect.x,
            y = rect.y,
            w = rect.w,
            h = rect.h,
            presetGeom = presetGeom,
            fillColorArgb = if (noFill) null else fillColor,
            strokeColorArgb = strokeColor,
            strokeWidthPt = if (strokeColor != null) strokeWidthPt.coerceAtLeast(0.8f) else 0f,
            rotationDeg = rotDeg,
            paragraphs = paragraphs,
            verticalAlign = verticalAlign,
            defaultFontSizePt = defaultFontPt,
            isPlaceholderTitle = phType == "title" || phType == "ctrTitle"
        )
        return Triple(shape, phSpec, isPh)
    }

    private fun parseConnectorElement(
        p: XmlPullParser,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        groupStack: ArrayDeque<GroupTransform>
    ): SlideElement.Connector? {
        val startDepth = p.depth
        var x = 0L; var y = 0L; var w = 0L; var h = 0L
        var flipH = false; var flipV = false
        var strokeColor = 0xFF6B7280.toInt()
        var strokeWidthPt = 1.2f
        var inXfrm = false
        var inLn = false
        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (p.name.substringAfter(':')) {
                        "xfrm" -> {
                            inXfrm = true
                            flipH = p.getAttributeValue(null, "flipH") == "1"
                            flipV = p.getAttributeValue(null, "flipV") == "1"
                        }
                        "off" -> if (inXfrm) {
                            x = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            y = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> if (inXfrm) {
                            w = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            h = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                        "ln" -> {
                            inLn = true
                            val lnW = p.getAttributeValue(null, "w")?.toLongOrNull() ?: 15240L
                            strokeWidthPt = (lnW / EMU_PER_PT).coerceIn(0.8f, 6f)
                        }
                        "srgbClr", "schemeClr", "sysClr" -> if (inLn) {
                            parseColorTag(p, themeColors)?.let { strokeColor = it }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "xfrm") inXfrm = false
                    else if (tag == "ln") inLn = false
                    else if (tag == "cxnSp" && p.depth == startDepth) break
                }
            }
            ev = p.next()
        }
        if (w <= 0L && h <= 0L) return null
        val rect = mapEmuRect(x, y, w.coerceAtLeast(1L), h.coerceAtLeast(1L), slideCx, slideCy, groupStack)
        return SlideElement.Connector(
            x = rect.x, y = rect.y, w = rect.w, h = rect.h,
            flipH = flipH, flipV = flipV,
            strokeColorArgb = strokeColor,
            strokeWidthPt = strokeWidthPt
        )
    }

    private fun parseGraphicFrameTable(
        p: XmlPullParser,
        slideCx: Long,
        slideCy: Long,
        themeColors: Map<String, Int>,
        groupStack: ArrayDeque<GroupTransform>
    ): SlideElement.Table? {
        val startDepth = p.depth
        var x = 0L; var y = 0L; var w = 0L; var h = 0L
        var inXfrm = false
        val gridCols = mutableListOf<Long>()
        val rows = mutableListOf<List<SlideTableCell>>()
        var currentRow = mutableListOf<SlideTableCell>()
        var inRow = false
        var inCell = false
        var inCellPr = false
        var inCellFill = false
        var inCellRunPr = false
        var inCellText = false
        val cellTextBuf = StringBuilder()
        var cellFill: Int? = null
        var cellTextColor: Int? = null
        var cellBold = false
        var cellFontPt = 11f
        var cellAlign = "l"

        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "xfrm" -> inXfrm = true
                        "off" -> if (inXfrm) {
                            x = p.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            y = p.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> if (inXfrm) {
                            w = p.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            h = p.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                        "gridCol" -> {
                            p.getAttributeValue(null, "w")?.toLongOrNull()?.takeIf { it > 0L }?.let { gridCols.add(it) }
                        }
                        "tr" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "tc" -> if (inRow) {
                            inCell = true
                            cellTextBuf.clear()
                            cellFill = null
                            cellTextColor = null
                            cellBold = false
                            cellFontPt = 11f
                            cellAlign = "l"
                        }
                        "tcPr" -> if (inCell) inCellPr = true
                        "solidFill" -> if (inCellPr) inCellFill = true
                        "pPr" -> if (inCell) {
                            p.getAttributeValue(null, "algn")?.let { cellAlign = it }
                        }
                        "rPr" -> if (inCell) {
                            inCellRunPr = true
                            if (p.getAttributeValue(null, "b") == "1") cellBold = true
                            p.getAttributeValue(null, "sz")?.toIntOrNull()?.let { cellFontPt = (it / 100f).coerceIn(7f, 26f) }
                        }
                        "srgbClr", "schemeClr", "sysClr" -> {
                            val c = parseColorTag(p, themeColors)
                            if (c != null) {
                                if (inCellPr && inCellFill) cellFill = c
                                else if (inCellRunPr && cellTextColor == null) cellTextColor = c
                            }
                        }
                        "t" -> if (inCell) inCellText = true
                        "br" -> if (inCell) cellTextBuf.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && inCellText) cellTextBuf.append(p.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "xfrm" -> inXfrm = false
                        "t" -> inCellText = false
                        "rPr" -> inCellRunPr = false
                        "solidFill" -> inCellFill = false
                        "tcPr" -> inCellPr = false
                        "p" -> if (inCell && cellTextBuf.isNotEmpty() && !cellTextBuf.endsWith("\n")) {
                            cellTextBuf.append('\n')
                        }
                        "tc" -> if (inCell) {
                            currentRow.add(
                                SlideTableCell(
                                    text = cellTextBuf.toString().trim(),
                                    fillColorArgb = cellFill,
                                    textColorArgb = cellTextColor,
                                    bold = cellBold,
                                    fontSizePt = cellFontPt,
                                    align = cellAlign
                                )
                            )
                            inCell = false
                        }
                        "tr" -> if (inRow) {
                            if (currentRow.isNotEmpty()) rows.add(currentRow)
                            inRow = false
                        }
                        "graphicFrame" -> if (p.depth == startDepth) break
                    }
                }
            }
            ev = p.next()
        }

        if (rows.isEmpty() || w <= 0L || h <= 0L) return null
        val rect = mapEmuRect(x, y, w, h, slideCx, slideCy, groupStack)
        val colCount = maxOf(gridCols.size, rows.maxOf { it.size }).coerceAtLeast(1)
        val totalGrid = gridCols.sum().coerceAtLeast(1L).toFloat()
        val weights = if (gridCols.size == colCount) {
            gridCols.map { (it / totalGrid).coerceAtLeast(0.05f) }
        } else {
            List(colCount) { 1f / colCount }
        }
        return SlideElement.Table(
            x = rect.x, y = rect.y, w = rect.w, h = rect.h,
            colWeights = weights,
            rows = rows.take(25)
        )
    }

    private fun parseTextParagraph(
        p: XmlPullParser,
        themeColors: Map<String, Int>
    ): SlideTextParagraph? {
        val startDepth = p.depth
        var align = "l"
        var level = 0
        var bulletChar: String? = null
        var autoNum = false
        var buNone = false
        val runs = mutableListOf<SlideTextRun>()

        var inPPr = false
        var inRun = false
        var inRPr = false
        var inText = false
        var runFontPt: Float? = null
        var runBold = false
        var runItalic = false
        var runUnderline = false
        var runColor: Int? = null
        val runBuf = StringBuilder()

        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "pPr" -> {
                            inPPr = true
                            p.getAttributeValue(null, "algn")?.let { align = it }
                            level = p.getAttributeValue(null, "lvl")?.toIntOrNull()?.coerceIn(0, 5) ?: 0
                        }
                        "buChar" -> if (inPPr) bulletChar = p.getAttributeValue(null, "char") ?: "•"
                        "buAutoNum" -> if (inPPr) autoNum = true
                        "buNone" -> if (inPPr) buNone = true
                        "r", "fld" -> {
                            inRun = true
                            runFontPt = null
                            runBold = false
                            runItalic = false
                            runUnderline = false
                            runColor = null
                            runBuf.clear()
                        }
                        "rPr" -> if (inRun) {
                            inRPr = true
                            p.getAttributeValue(null, "sz")?.toIntOrNull()?.let { runFontPt = it / 100f }
                            runBold = p.getAttributeValue(null, "b") == "1"
                            runItalic = p.getAttributeValue(null, "i") == "1"
                            val u = p.getAttributeValue(null, "u")
                            runUnderline = !u.isNullOrBlank() && u != "none"
                        }
                        "srgbClr", "schemeClr", "sysClr" -> if (inRPr) {
                            parseColorTag(p, themeColors)?.let { runColor = it }
                        }
                        "t" -> if (inRun) inText = true
                        "br" -> runs.add(SlideTextRun("\n"))
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inRun && inText) runBuf.append(p.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "pPr" -> inPPr = false
                        "t" -> inText = false
                        "rPr" -> inRPr = false
                        "r", "fld" -> if (inRun) {
                            if (runBuf.isNotEmpty()) {
                                runs.add(
                                    SlideTextRun(
                                        text = runBuf.toString(),
                                        fontSizePt = runFontPt,
                                        bold = runBold,
                                        italic = runItalic,
                                        underline = runUnderline,
                                        colorArgb = runColor
                                    )
                                )
                            }
                            inRun = false
                        }
                        "p" -> if (p.depth == startDepth) break
                    }
                }
            }
            ev = p.next()
        }

        val combined = runs.joinToString("") { it.text }
        if (combined.isBlank()) return null

        return SlideTextParagraph(
            runs = runs,
            align = align,
            level = level,
            bulletChar = if (buNone) null else bulletChar,
            autoNumbered = if (buNone) false else autoNum
        )
    }

    private fun parseFirstColorInsideElement(
        p: XmlPullParser,
        endTag: String,
        themeColors: Map<String, Int>
    ): Int? {
        val startDepth = p.depth
        var found: Int? = null
        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = p.name.substringAfter(':')
                if (found == null && (tag == "srgbClr" || tag == "schemeClr" || tag == "sysClr")) {
                    found = parseColorTag(p, themeColors)
                }
            } else if (ev == XmlPullParser.END_TAG && p.name.substringAfter(':') == endTag && p.depth == startDepth) {
                break
            }
            ev = p.next()
        }
        return found
    }

    private fun parseColorTag(p: XmlPullParser, themeColors: Map<String, Int>): Int? {
        val startDepth = p.depth
        val tag = p.name.substringAfter(':')
        val baseColor: Int? = when (tag) {
            "srgbClr" -> parseHexRgb(p.getAttributeValue(null, "val"))
            "sysClr" -> parseHexRgb(p.getAttributeValue(null, "lastClr"))
            "schemeClr" -> themeColors[p.getAttributeValue(null, "val")]
            else -> null
        }

        // Parse optional child transforms (alpha, lumMod, lumOff, tint, shade) up to end of color tag
        var alpha = 255
        var lumMod = 1f
        var lumOff = 0f
        var tint: Float? = null
        var shade: Float? = null

        var ev = p.next()
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val v = p.getAttributeValue(null, "val")?.toIntOrNull()
                when (p.name.substringAfter(':')) {
                    "alpha" -> if (v != null) alpha = ((v / 100_000f) * 255f).roundToInt().coerceIn(0, 255)
                    "lumMod" -> if (v != null) lumMod = v / 100_000f
                    "lumOff" -> if (v != null) lumOff = v / 100_000f
                    "tint" -> if (v != null) tint = v / 100_000f
                    "shade" -> if (v != null) shade = v / 100_000f
                }
            } else if (ev == XmlPullParser.END_TAG && p.depth == startDepth) {
                break
            }
            ev = p.next()
        }

        val c = baseColor ?: return null
        var r = ((c shr 16) and 0xFF) / 255f
        var g = ((c shr 8) and 0xFF) / 255f
        var b = (c and 0xFF) / 255f

        if (tint != null) {
            r = r * tint + (1f - tint)
            g = g * tint + (1f - tint)
            b = b * tint + (1f - tint)
        }
        if (shade != null) {
            r *= shade
            g *= shade
            b *= shade
        }
        if (lumMod != 1f || lumOff != 0f) {
            r = (r * lumMod + lumOff).coerceIn(0f, 1f)
            g = (g * lumMod + lumOff).coerceIn(0f, 1f)
            b = (b * lumMod + lumOff).coerceIn(0f, 1f)
        }

        val ri = (r * 255f).roundToInt().coerceIn(0, 255)
        val gi = (g * 255f).roundToInt().coerceIn(0, 255)
        val bi = (b * 255f).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    private fun parseHexRgb(hex: String?): Int? {
        if (hex == null || hex.length < 6) return null
        return try {
            val rgb = hex.takeLast(6).toInt(16)
            (0xFF shl 24) or rgb
        } catch (_: Exception) {
            null
        }
    }

    private fun mapEmuRect(
        rawX: Long,
        rawY: Long,
        rawW: Long,
        rawH: Long,
        slideCx: Long,
        slideCy: Long,
        groupStack: ArrayDeque<GroupTransform>
    ): RectNorm {
        var curX = rawX.toDouble()
        var curY = rawY.toDouble()
        var curW = rawW.toDouble()
        var curH = rawH.toDouble()

        // Apply group transforms from innermost out to slide coordinate space
        for (i in groupStack.lastIndex downTo 0) {
            val g = groupStack[i]
            val sx = g.extW.toDouble() / g.chExtW.coerceAtLeast(1L).toDouble()
            val sy = g.extH.toDouble() / g.chExtH.coerceAtLeast(1L).toDouble()
            curX = g.offX + (curX - g.chOffX) * sx
            curY = g.offY + (curY - g.chOffY) * sy
            curW *= sx
            curH *= sy
        }

        val sCx = slideCx.coerceAtLeast(1L).toDouble()
        val sCy = slideCy.coerceAtLeast(1L).toDouble()
        return RectNorm(
            x = (curX / sCx).toFloat().coerceIn(-0.15f, 1.05f),
            y = (curY / sCy).toFloat().coerceIn(-0.15f, 1.05f),
            w = (curW / sCx).toFloat().coerceIn(0.004f, 1.25f),
            h = (curH / sCy).toFloat().coerceIn(0.004f, 1.25f)
        )
    }

    private fun findMatchingPlaceholder(
        type: String?,
        idx: String?,
        layout: LayoutTemplate?,
        master: LayoutTemplate?
    ): PlaceholderSpec? {
        fun search(list: List<PlaceholderSpec>?): PlaceholderSpec? {
            if (list.isNullOrEmpty()) return null
            if (!idx.isNullOrBlank()) {
                list.firstOrNull { it.idx == idx }?.let { return it }
            }
            if (!type.isNullOrBlank()) {
                list.firstOrNull { it.type == type }?.let { return it }
            }
            if (type == null && idx == null) {
                list.firstOrNull { it.type == "body" }?.let { return it }
            }
            return null
        }
        return search(layout?.placeholders) ?: search(master?.placeholders)
    }

    private fun fallbackPlaceholderRect(phType: String?): RectNorm {
        return when (phType) {
            "ctrTitle" -> RectNorm(0.08f, 0.28f, 0.84f, 0.24f)
            "subTitle" -> RectNorm(0.12f, 0.54f, 0.76f, 0.18f)
            "title" -> RectNorm(0.06f, 0.05f, 0.88f, 0.16f)
            "sldNum" -> RectNorm(0.86f, 0.90f, 0.10f, 0.06f)
            "dt" -> RectNorm(0.06f, 0.90f, 0.25f, 0.06f)
            "ftr" -> RectNorm(0.34f, 0.90f, 0.36f, 0.06f)
            else -> RectNorm(0.06f, 0.24f, 0.88f, 0.64f)
        }
    }

    private fun extractPlainParagraphs(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        try {
            val p = newXmlParser(xmlBytes)
            var ev = p.eventType
            val buf = StringBuilder()
            var inP = false
            var inT = false
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (p.name.substringAfter(':')) {
                            "p" -> { inP = true; buf.clear() }
                            "t" -> if (inP) inT = true
                            "br" -> if (inP) buf.append('\n')
                        }
                    }
                    XmlPullParser.TEXT -> if (inP && inT) buf.append(p.text)
                    XmlPullParser.END_TAG -> {
                        when (p.name.substringAfter(':')) {
                            "t" -> inT = false
                            "p" -> {
                                val t = buf.toString().trim()
                                if (t.isNotEmpty()) result.add(t)
                                inP = false
                            }
                        }
                    }
                }
                ev = p.next()
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun extractLegacyStrings(file: File, maxBytes: Int, maxLines: Int): List<String> {
        val lines = LinkedHashSet<String>()
        try {
            val len = file.length().coerceAtMost(maxBytes.toLong()).toInt()
            if (len <= 0) return emptyList()
            val bytes = ByteArray(len)
            file.inputStream().use { it.read(bytes) }
            val cur = StringBuilder()
            var i = 0
            while (i + 1 < bytes.size && lines.size < maxLines) {
                val lo = bytes[i].toInt() and 0xFF
                val hi = bytes[i + 1].toInt() and 0xFF
                val ch = ((hi shl 8) or lo).toChar()
                if (ch in '\u4E00'..'\u9FFF' || ch in ' '..'~') {
                    cur.append(ch)
                } else {
                    val s = cur.toString().trim()
                    if (s.length >= 4 && s.any { it.isLetterOrDigit() || it in '\u4E00'..'\u9FFF' }) {
                        lines.add(s)
                    }
                    cur.clear()
                }
                i += 2
            }
        } catch (_: Exception) {
        }
        return lines.toList()
    }

    private fun isRasterMedia(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") || lower.endsWith(".bmp") || lower.endsWith(".gif")
    }

    private fun attrValue(p: XmlPullParser, localName: String): String? {
        for (i in 0 until p.attributeCount) {
            if (p.getAttributeName(i).substringAfter(':') == localName) {
                return p.getAttributeValue(i)
            }
        }
        return null
    }

    private fun newXmlParser(bytes: ByteArray): XmlPullParser {
        return Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }
}
