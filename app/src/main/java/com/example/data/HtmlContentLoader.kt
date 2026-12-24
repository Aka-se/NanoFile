package com.example.data

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * Decodes local HTML / XHTML / MHTML files with smart charset detection (UTF-8 / GB18030 / GBK / UTF-16)
 * and extracts clean human-readable titles & excerpts for visual file cards and folder peeks.
 */
object HtmlContentLoader {

    private val META_CHARSET_REGEX = Regex(
        """charset\s*=\s*["']?\s*([a-zA-Z0-9_\-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val TITLE_REGEX = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val SCRIPT_STYLE_REGEX = Regex(
        """<(script|style|noscript|svg|head)\b[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun decodeHtmlBytes(bytes: ByteArray, fileName: String = ""): String {
        if (bytes.isEmpty()) return ""
        val rawDecoded = decodeWithBestCharset(bytes)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext == "mhtml" || ext == "mht" || rawDecoded.startsWith("From:", ignoreCase = true) && rawDecoded.contains("MIME-Version:", ignoreCase = true)) {
            extractHtmlFromMhtml(rawDecoded) ?: rawDecoded
        } else {
            rawDecoded
        }
    }

    fun extractReadableSnippet(html: String, maxChars: Int = 180): String {
        if (html.isBlank()) return ""
        val title = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let { unescapeBasicEntities(it).replace(WHITESPACE_REGEX, " ").trim() }
            ?.takeIf { it.isNotBlank() }

        val withoutNoise = SCRIPT_STYLE_REGEX.replace(html, " ")
        val plainBody = unescapeBasicEntities(TAG_REGEX.replace(withoutNoise, " "))
            .replace(WHITESPACE_REGEX, " ")
            .trim()

        return buildString {
            if (!title.isNullOrBlank()) {
                append(title)
                if (plainBody.isNotBlank() && !plainBody.startsWith(title)) {
                    append('\n')
                    append(plainBody)
                }
            } else {
                append(plainBody)
            }
        }.take(maxChars).trim()
    }

    private fun decodeWithBestCharset(bytes: ByteArray): String {
        // 1. Check BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // 2. Peek first 2 KB in ISO-8859-1 to find declared <meta charset="...">
        val headPreview = String(bytes, 0, bytes.size.coerceAtMost(2048), Charsets.ISO_8859_1)
        val declared = META_CHARSET_REGEX.find(headPreview)?.groupValues?.getOrNull(1)?.trim()
        if (!declared.isNullOrBlank()) {
            val normalized = when (declared.lowercase(Locale.ROOT)) {
                "gb2312", "gbk", "gb_2312-80" -> "GB18030"
                else -> declared
            }
            runCatching {
                val cs = Charset.forName(normalized)
                return String(bytes, cs)
            }
        }

        // 3. Strict UTF-8 check, falling back to GB18030 for legacy Chinese HTML exports
        if (isValidUtf8(bytes)) {
            return String(bytes, Charsets.UTF_8)
        }
        return runCatching {
            String(bytes, Charset.forName("GB18030"))
        }.getOrElse {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean {
        val sampleLen = bytes.size.coerceAtMost(65536)
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, 0, sampleLen))
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Lightweight MHTML (.mhtml / .mht) HTML part extractor for Chrome / Samsung Internet saved pages.
     */
    private fun extractHtmlFromMhtml(raw: String): String? {
        val boundaryMatch = Regex("""boundary\s*=\s*"?([^"\r\n;]+)"?""", RegexOption.IGNORE_CASE).find(raw)
            ?: return null
        val boundary = "--" + boundaryMatch.groupValues[1].trim()
        val parts = raw.split(boundary)
        for (part in parts) {
            val sepIdx = part.indexOf("\r\n\r\n").takeIf { it >= 0 }
                ?: part.indexOf("\n\n").takeIf { it >= 0 }
                ?: continue
            val header = part.substring(0, sepIdx)
            if (!header.contains("text/html", ignoreCase = true)) continue
            val sepLen = if (part.startsWith("\r\n\r\n", sepIdx)) 4 else 2
            val body = part.substring(sepIdx + sepLen).trim()
            val encoding = Regex("""Content-Transfer-Encoding:\s*([^\r\n]+)""", RegexOption.IGNORE_CASE)
                .find(header)?.groupValues?.getOrNull(1)?.trim()?.lowercase(Locale.ROOT)
            val charsetName = META_CHARSET_REGEX.find(header)?.groupValues?.getOrNull(1)?.trim()
            val charset = runCatching {
                if (!charsetName.isNullOrBlank()) Charset.forName(charsetName) else Charsets.UTF_8
            }.getOrDefault(Charsets.UTF_8)

            return when (encoding) {
                "base64" -> runCatching {
                    val cleaned = body.replace(WHITESPACE_REGEX, "")
                    String(Base64.decode(cleaned, Base64.DEFAULT), charset)
                }.getOrNull()
                "quoted-printable" -> decodeQuotedPrintable(body, charset)
                else -> body
            }
        }
        return null
    }

    private fun decodeQuotedPrintable(input: String, charset: Charset): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            if (ch == '=' && i + 1 < len) {
                if (input[i + 1] == '\n') {
                    i += 2
                    continue
                }
                if (input[i + 1] == '\r' && i + 2 < len && input[i + 2] == '\n') {
                    i += 3
                    continue
                }
                if (i + 2 < len) {
                    val hex = input.substring(i + 1, i + 3)
                    val byteVal = hex.toIntOrNull(16)
                    if (byteVal != null) {
                        out.write(byteVal)
                        i += 3
                        continue
                    }
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return String(out.toByteArray(), charset)
    }

    private fun unescapeBasicEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
    }
}
