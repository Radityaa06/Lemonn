// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.net.Uri
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil

/**
 * Pure offline text, markup, and OOXML Word (.docx) generator/converter for Android docs.
 */
object DocumentEngine {
    private const val MAX_TEXT_BYTES = 1024 * 1024L // 1 MB safety cap

    fun readTextSafely(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16 * 1024)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                if (out.size() + read > MAX_TEXT_BYTES) {
                    throw IllegalStateException("Document exceeds 1 MB text conversion limit.")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: throw IllegalStateException("Could not read document.")
        // Strip UTF-8 BOM if present, and gracefully handle Windows/Excel ISO-8859-1 files
        val utf8 = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        return if (utf8.contains('\uFFFD')) String(bytes, Charsets.ISO_8859_1) else utf8
    }

    fun toPlainTextString(raw: String, sourceName: String): String {
        val ext = sourceName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm", "xml" -> raw
                .replace(Regex("(?is)<script.*?</script>"), "")
                .replace(Regex("(?is)<style.*?</style>"), "")
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</(p|div|li|h[1-6]|tr)>"), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            "md", "markdown" -> raw
                .replace(Regex("(?m)^#{1,6}\\s+"), "")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("__([^_]+)__"), "$1")
                .replace(Regex("`([^`]+)`"), "$1")
                .trim()
            else -> raw.trim()
        }
    }

    fun toPlainTextFile(
        context: Context,
        uri: Uri,
        sourceName: String,
        outputStream: OutputStream,
    ) {
        val cleaned = toPlainTextString(readTextSafely(context, uri), sourceName)
        outputStream.write(cleaned.toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    internal fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
        .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")

    /**
     * Generates a real standards-compliant OOXML Microsoft Word (.docx) document purely offline.
     * Opens cleanly in Microsoft Word, Google Docs, LibreOffice, and Android office viewers.
     */
    fun writeTextToDocx(
        text: String,
        title: String,
        outputStream: OutputStream,
    ) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val bodyXml = buildString {
            val cleanTitle = title.substringBeforeLast('.').trim()
            if (cleanTitle.isNotEmpty()) {
                append("""<w:p><w:pPr><w:spacing w:after="160"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val="32"/><w:color w:val="33312E"/></w:rPr><w:t xml:space="preserve">${escapeXml(cleanTitle)}</w:t></w:r></w:p>""")
            }
            val lines = text.replace("\r\n", "\n").replace("\r", "\n").split('\n')
            if (lines.isEmpty() || (lines.size == 1 && lines[0].isBlank())) {
                append("""<w:p><w:r><w:t xml:space="preserve"> </w:t></w:r></w:p>""")
            } else {
                for (line in lines) {
                    val trimmed = line.trim()
                    when {
                        trimmed.isEmpty() -> append("""<w:p><w:pPr><w:spacing w:after="80"/></w:pPr></w:p>""")
                        trimmed.startsWith("--- Page ") && trimmed.endsWith(" ---") -> {
                            append("""<w:p><w:pPr><w:spacing w:before="180" w:after="80"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val="24"/><w:color w:val="33312E"/></w:rPr><w:t xml:space="preserve">${escapeXml(trimmed.removeSurrounding("--- ", " ---"))}</w:t></w:r></w:p>""")
                        }
                        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                            append("""<w:p><w:pPr><w:ind w:left="360"/><w:spacing w:after="80" w:line="276" w:lineRule="auto"/></w:pPr><w:r><w:rPr><w:sz w:val="22"/><w:color w:val="1D1D1F"/></w:rPr><w:t xml:space="preserve">• ${escapeXml(trimmed.drop(2))}</w:t></w:r></w:p>""")
                        }
                        else -> {
                            append("""<w:p><w:pPr><w:spacing w:after="100" w:line="276" w:lineRule="auto"/></w:pPr><w:r><w:rPr><w:sz w:val="22"/><w:color w:val="1D1D1F"/></w:rPr><w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r></w:p>""")
                        }
                    }
                }
            }
            append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""")
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$bodyXml</w:body>
</w:document>"""

        ZipOutputStream(outputStream).use { zos ->
            fun put(entryName: String, xml: String) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rels)
            put("word/document.xml", documentXml)
            zos.finish()
        }
        outputStream.flush()
    }

    fun toStyledHtmlString(raw: String, title: String): String {
        val bodyHtml = buildString {
            var inList = false
            raw.lines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                    if (!inList) {
                        appendLine("<ul>")
                        inList = true
                    }
                    val item = formatInline(escapeHtml(trimmed.drop(2)))
                    appendLine("  <li>$item</li>")
                } else {
                    if (inList) {
                        appendLine("</ul>")
                        inList = false
                    }
                    when {
                        trimmed.isEmpty() -> Unit
                        trimmed.startsWith("### ") -> appendLine("<h3>${formatInline(escapeHtml(trimmed.drop(4)))}</h3>")
                        trimmed.startsWith("## ") -> appendLine("<h2>${formatInline(escapeHtml(trimmed.drop(3)))}</h2>")
                        trimmed.startsWith("# ") -> appendLine("<h1>${formatInline(escapeHtml(trimmed.drop(2)))}</h1>")
                        else -> appendLine("<p>${formatInline(escapeHtml(trimmed))}</p>")
                    }
                }
            }
            if (inList) appendLine("</ul>")
        }

        val safeTitle = escapeHtml(title.substringBeforeLast('.').ifEmpty { "Document" })
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>$safeTitle</title>
              <style>
                body { font-family: system-ui, -apple-system, sans-serif; max-width: 720px; margin: 32px auto; padding: 0 20px; line-height: 1.6; color: #222; background: #FFFBE6; }
                h1, h2, h3 { color: #33312E; margin-top: 1.3em; }
                code { background: rgba(51,49,46,0.08); padding: 2px 5px; border-radius: 5px; }
                ul { padding-left: 20px; }
              </style>
            </head>
            <body>
            $bodyHtml
            </body>
            </html>
        """.trimIndent()
    }

    private fun formatInline(escaped: String): String = escaped
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "<strong>$1</strong>")
        .replace(Regex("`([^`]+)`"), "<code>$1</code>")

    fun toHtmlFile(
        context: Context,
        uri: Uri,
        sourceName: String,
        outputStream: OutputStream,
    ) {
        val html = toStyledHtmlString(readTextSafely(context, uri), sourceName)
        outputStream.write(html.toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    fun computeStats(raw: String): String {
        val lines = if (raw.isEmpty()) 0 else raw.lines().size
        val words = raw.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val chars = raw.length
        val readMins = ceil(words / 200.0).toInt().coerceAtLeast(if (words > 0) 1 else 0)
        return buildString {
            appendLine("Words: $words")
            appendLine("Lines: $lines")
            appendLine("Characters: $chars")
            appendLine("Est. reading time: $readMins min")
        }.trim()
    }

    fun toMarkdownString(raw: String, sourceName: String): String {
        val ext = sourceName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> raw
                .replace(Regex("(?is)<script.*?</script>"), "")
                .replace(Regex("(?is)<style.*?</style>"), "")
                .replace(Regex("(?is)<h1[^>]*>(.*?)</h1>"), "\n# $1\n")
                .replace(Regex("(?is)<h2[^>]*>(.*?)</h2>"), "\n## $1\n")
                .replace(Regex("(?is)<h3[^>]*>(.*?)</h3>"), "\n### $1\n")
                .replace(Regex("(?is)<strong[^>]*>(.*?)</strong>"), "**$1**")
                .replace(Regex("(?is)<b[^>]*>(.*?)</b>"), "**$1**")
                .replace(Regex("(?is)<li[^>]*>(.*?)</li>"), "- $1\n")
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</(p|div)>"), "\n\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&nbsp;", " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            else -> raw.trim()
        }
    }

    fun toCsvString(raw: String): String {
        fun esc(cell: String): String {
            val c = cell.trim()
            return if (c.contains(',') || c.contains('"') || c.contains('\n')) {
                "\"${c.replace("\"", "\"\"")}\""
            } else c
        }
        return raw.lines()
            .filter { it.isNotBlank() }
            .joinToString("\n") { line ->
                val parts = when {
                    '\t' in line -> line.split('\t')
                    ": " in line -> line.split(": ", limit = 2)
                    ',' in line -> line.split(',')
                    ':' in line -> line.split(':', limit = 2)
                    else -> listOf(line)
                }
                parts.joinToString(",") { esc(it) }
            }
    }

    fun cleanWhitespace(raw: String): String = raw
        .replace("\r\n", "\n")
        .replace("\r", "\n")
        .lines()
        .joinToString("\n") { it.trimEnd() }
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    fun sortLines(raw: String): String = raw
        .lines()
        .map { it.trimEnd() }
        .filter { it.isNotBlank() }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
        .joinToString("\n")

    fun dedupLines(raw: String): String {
        val seen = LinkedHashSet<String>()
        raw.lines().forEach { line -> seen.add(line.trimEnd()) }
        return seen.joinToString("\n").trim()
    }

    fun toUpperCaseText(raw: String): String = raw.uppercase()

    fun writeTransformedFile(
        context: Context,
        uri: Uri,
        sourceName: String,
        outputStream: OutputStream,
        transform: (String, String) -> String,
    ) {
        val out = transform(readTextSafely(context, uri), sourceName)
        outputStream.write(out.toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }
}
