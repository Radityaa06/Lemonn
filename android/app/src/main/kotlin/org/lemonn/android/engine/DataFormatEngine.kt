// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

/**
 * Pure-Kotlin offline structured data converter (RFC 8259 JSON parser/formatter, JSON <-> CSV, JSON -> YAML).
 * Zero Android framework dependency — preserves exact key order and runs reliably everywhere.
 */
object DataFormatEngine {
    sealed class JsonValue {
        data class Obj(val entries: LinkedHashMap<String, JsonValue>) : JsonValue()
        data class Arr(val items: List<JsonValue>) : JsonValue()
        data class Str(val value: String) : JsonValue()
        data class Num(val raw: String) : JsonValue()
        data class Bool(val value: Boolean) : JsonValue()
        data object Null : JsonValue()
    }

    fun prettyPrintJson(raw: String): String = formatJson(parseJson(raw), pretty = true, indent = 0)

    fun minifyJson(raw: String): String = formatJson(parseJson(raw), pretty = false, indent = 0)

    fun jsonToCsv(raw: String): String {
        val parsed = parseJson(raw)
        val rows: List<JsonValue.Obj> = when (parsed) {
            is JsonValue.Arr -> parsed.items.filterIsInstance<JsonValue.Obj>()
            is JsonValue.Obj -> listOf(parsed)
            else -> throw IllegalArgumentException("JSON must be an array of objects or a single object.")
        }
        if (rows.isEmpty()) return ""
        val headers = LinkedHashSet<String>()
        rows.forEach { headers.addAll(it.entries.keys) }
        val cols = headers.toList()
        fun esc(cell: String): String = if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
            "\"${cell.replace("\"", "\"\"")}\""
        } else cell
        fun cellText(v: JsonValue?): String = when (v) {
            null, JsonValue.Null -> ""
            is JsonValue.Str -> v.value
            is JsonValue.Num -> v.raw
            is JsonValue.Bool -> v.value.toString()
            else -> formatJson(v, pretty = false, indent = 0)
        }
        return buildString {
            appendLine(cols.joinToString(",") { esc(it) })
            rows.forEach { obj ->
                appendLine(cols.joinToString(",") { k -> esc(cellText(obj.entries[k])) })
            }
        }.trim()
    }

    fun csvToJson(raw: String): String {
        val rows = parseCsvRows(raw)
        if (rows.size < 2) throw IllegalArgumentException("CSV needs at least a header row and 1 data row.")
        val headers = rows.first()
        val arr = rows.drop(1).map { row ->
            val map = LinkedHashMap<String, JsonValue>()
            headers.forEachIndexed { idx, key ->
                val cleanKey = key.trim().ifEmpty { "col_${idx + 1}" }
                val cellVal = row.getOrNull(idx)?.trim() ?: ""
                map[cleanKey] = when {
                    cellVal == "true" -> JsonValue.Bool(true)
                    cellVal == "false" -> JsonValue.Bool(false)
                    cellVal == "null" -> JsonValue.Null
                    cellVal.matches(Regex("-?\\d+(?:\\.\\d+)?")) -> JsonValue.Num(cellVal)
                    else -> JsonValue.Str(cellVal)
                }
            }
            JsonValue.Obj(map)
        }
        return formatJson(JsonValue.Arr(arr), pretty = true, indent = 0)
    }

    fun jsonToYaml(raw: String): String {
        val sb = StringBuilder()
        writeYaml(parseJson(raw), 0, sb)
        return sb.toString().trim()
    }

    private fun writeYaml(value: JsonValue, indent: Int, sb: StringBuilder) {
        val pad = "  ".repeat(indent)
        when (value) {
            is JsonValue.Obj -> {
                value.entries.forEach { (k, v) ->
                    if (v is JsonValue.Obj || v is JsonValue.Arr) {
                        sb.appendLine("$pad$k:")
                        writeYaml(v, indent + 1, sb)
                    } else {
                        sb.appendLine("$pad$k: ${yamlScalar(v)}")
                    }
                }
            }
            is JsonValue.Arr -> {
                value.items.forEach { v ->
                    if (v is JsonValue.Obj || v is JsonValue.Arr) {
                        sb.appendLine("$pad-")
                        writeYaml(v, indent + 1, sb)
                    } else {
                        sb.appendLine("$pad- ${yamlScalar(v)}")
                    }
                }
            }
            else -> sb.appendLine("$pad${yamlScalar(value)}")
        }
    }

    private fun yamlScalar(v: JsonValue): String = when (v) {
        JsonValue.Null -> "null"
        is JsonValue.Bool -> v.value.toString()
        is JsonValue.Num -> v.raw
        is JsonValue.Str -> {
            val s = v.value
            if (s.contains(':') || s.contains('#') || s.contains('\n') || s.startsWith(" ")) {
                "\"${escapeJsonString(s)}\""
            } else s
        }
        else -> ""
    }

    private fun escapeJsonString(s: String): String = buildString {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun formatJson(v: JsonValue, pretty: Boolean, indent: Int): String = when (v) {
        JsonValue.Null -> "null"
        is JsonValue.Bool -> v.value.toString()
        is JsonValue.Num -> v.raw
        is JsonValue.Str -> "\"${escapeJsonString(v.value)}\""
        is JsonValue.Arr -> {
            if (v.items.isEmpty()) "[]"
            else if (!pretty) "[${v.items.joinToString(",") { formatJson(it, false, 0) }}]"
            else {
                val pad = "  ".repeat(indent + 1)
                val closePad = "  ".repeat(indent)
                "[\n${v.items.joinToString(",\n") { "$pad${formatJson(it, true, indent + 1)}" }}\n$closePad]"
            }
        }
        is JsonValue.Obj -> {
            if (v.entries.isEmpty()) "{}"
            else if (!pretty) "{${v.entries.entries.joinToString(",") { (k, valItem) -> "\"${escapeJsonString(k)}\":${formatJson(valItem, false, 0)}" }}}"
            else {
                val pad = "  ".repeat(indent + 1)
                val closePad = "  ".repeat(indent)
                "{\n${v.entries.entries.joinToString(",\n") { (k, valItem) -> "$pad\"${escapeJsonString(k)}\": ${formatJson(valItem, true, indent + 1)}" }}\n$closePad}"
            }
        }
    }

    internal fun parseJson(input: String): JsonValue {
        val p = JsonParser(input)
        val value = p.parseValue()
        p.skipWs()
        if (!p.isAtEnd()) throw IllegalArgumentException("Unexpected trailing character at position ${p.pos}.")
        return value
    }

    private class JsonParser(private val src: String) {
        var pos = 0
        fun isAtEnd() = pos >= src.length
        fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
        private fun expect(ch: Char) {
            if (pos >= src.length || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at position $pos.")
            }
            pos++
        }
        fun parseValue(): JsonValue {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON input.")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't' -> { match("true"); JsonValue.Bool(true) }
                'f' -> { match("false"); JsonValue.Bool(false) }
                'n' -> { match("null"); JsonValue.Null }
                '-', in '0'..'9' -> JsonValue.Num(parseNumber())
                else -> throw IllegalArgumentException("Invalid JSON character '${src[pos]}' at position $pos.")
            }
        }
        private fun match(lit: String) {
            if (!src.startsWith(lit, pos)) throw IllegalArgumentException("Expected '$lit' at position $pos.")
            pos += lit.length
        }
        private fun parseObject(): JsonValue.Obj {
            expect('{')
            val map = LinkedHashMap<String, JsonValue>()
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return JsonValue.Obj(map) }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                expect('}')
                break
            }
            return JsonValue.Obj(map)
        }
        private fun parseArray(): JsonValue.Arr {
            expect('[')
            val items = mutableListOf<JsonValue>()
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return JsonValue.Arr(items) }
            while (true) {
                items += parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                expect(']')
                break
            }
            return JsonValue.Arr(items)
        }
        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape sequence.")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = src.substring(pos, (pos + 4).coerceAtMost(src.length))
                            if (hex.length != 4) throw IllegalArgumentException("Invalid unicode escape at $pos.")
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string.")
        }
        private fun parseNumber(): String {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos < src.length && src[pos] == '.') {
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            return src.substring(start, pos)
        }
    }

    internal fun parseCsvRows(raw: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        val src = raw.replace("\r\n", "\n").replace("\r", "\n")
        var i = 0
        while (i < src.length) {
            val ch = src[i]
            when {
                inQuotes && ch == '"' && i + 1 < src.length && src[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> {
                    currentRow += cell.toString()
                    cell.setLength(0)
                }
                !inQuotes && ch == '\n' -> {
                    currentRow += cell.toString()
                    cell.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows += currentRow.toList()
                    currentRow.clear()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += cell.toString()
            if (currentRow.any { it.isNotBlank() }) rows += currentRow.toList()
        }
        return rows
    }
}
