package com.example.data

import android.content.Context
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

object DocumentTextExtractor {
    private const val MAX_EXTRACTED_CHARS = 180_000
    private const val MAX_DOCX_XML_BYTES = 5 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 500

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBox(context: Context) {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    suspend fun extractText(
        context: Context,
        storedPath: String,
        extension: String,
    ): String = withContext(Dispatchers.IO) {
        val file = File(storedPath)
        if (!file.exists()) {
            throw IllegalStateException("Stored document file is missing.")
        }

        val raw = when (extension.lowercase(Locale.US)) {
            "pdf" -> extractPdf(context, file)
            "docx" -> extractDocx(file)
            "json" -> extractJson(file)
            "csv" -> extractCsv(file)
            "txt" -> extractTxt(file)
            else -> throw UnsupportedOperationException("Unsupported file type: .$extension")
        }

        normalizeText(raw).take(MAX_EXTRACTED_CHARS)
    }

    private fun extractPdf(context: Context, file: File): String {
        ensurePdfBox(context)
        PDDocument.load(file).use { document ->
            val stripper = PDFTextStripper()
            stripper.sortByPosition = true
            return stripper.getText(document).orEmpty()
        }
    }

    private fun extractDocx(file: File): String {
        var xmlBytes: ByteArray? = null
        ZipInputStream(BufferedInputStream(FileInputStream(file))).use { zis ->
            var entryCount = 0
            while (entryCount < MAX_ZIP_ENTRIES) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entry.name == "word/document.xml" && !entry.isDirectory) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_DOCX_XML_BYTES) {
                            throw IllegalArgumentException("DOCX document XML exceeds safe size limit.")
                        }
                        out.write(buffer, 0, read)
                    }
                    xmlBytes = out.toByteArray()
                    break
                }
                zis.closeEntry()
            }
        }

        val contentBytes = xmlBytes ?: throw IllegalStateException("DOCX missing word/document.xml content.")
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(contentBytes), "UTF-8")

        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.TEXT -> {
                    val t = parser.text
                    if (!t.isNullOrEmpty()) sb.append(t)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "p", "tr" -> sb.append('\n')
                        "tab", "tc" -> sb.append(" | ")
                    }
                }
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private fun extractTxt(file: File): String {
        return file.readText(Charsets.UTF_8)
    }

    private fun extractJson(file: File): String {
        val raw = file.readText(Charsets.UTF_8).trim()
        val sb = StringBuilder()
        try {
            when {
                raw.startsWith("[") -> flattenJsonArray(JSONArray(raw), "", sb)
                raw.startsWith("{") -> flattenJsonObject(JSONObject(raw), "", sb)
                else -> sb.append(raw)
            }
        } catch (_: Exception) {
            return raw
        }
        return sb.toString()
    }

    private fun flattenJsonObject(obj: JSONObject, prefix: String, out: StringBuilder) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            if (out.length > MAX_EXTRACTED_CHARS) return
            val key = keys.next()
            val fullKey = if (prefix.isEmpty()) key else "$prefix.$key"
            val value = obj.opt(key)
            when (value) {
                is JSONObject -> flattenJsonObject(value, fullKey, out)
                is JSONArray -> flattenJsonArray(value, fullKey, out)
                null, JSONObject.NULL -> Unit
                else -> out.append(fullKey).append(": ").append(value.toString()).append('\n')
            }
        }
    }

    private fun flattenJsonArray(arr: JSONArray, prefix: String, out: StringBuilder) {
        for (i in 0 until arr.length()) {
            if (out.length > MAX_EXTRACTED_CHARS) return
            val item = arr.opt(i)
            val label = if (prefix.isEmpty()) "Item ${i + 1}" else "$prefix[${i + 1}]"
            when (item) {
                is JSONObject -> {
                    out.append('\n').append("--- ").append(label).append(" ---").append('\n')
                    flattenJsonObject(item, "", out)
                }
                is JSONArray -> flattenJsonArray(item, label, out)
                null, JSONObject.NULL -> Unit
                else -> out.append(label).append(": ").append(item.toString()).append('\n')
            }
        }
    }

    private fun extractCsv(file: File): String {
        val raw = file.readText(Charsets.UTF_8)
        val rows = parseCsvRows(raw)
        if (rows.isEmpty()) return ""
        val headers = rows.first()
        val sb = StringBuilder()
        if (rows.size == 1) {
            return headers.joinToString(" | ")
        }
        for (rowIdx in 1 until rows.size) {
            if (sb.length > MAX_EXTRACTED_CHARS) break
            val row = rows[rowIdx]
            val pairs = headers.mapIndexedNotNull { colIdx, header ->
                val value = row.getOrNull(colIdx)?.trim().orEmpty()
                if (value.isEmpty()) null
                else "${header.trim().ifEmpty { "Column ${colIdx + 1}" }}: $value"
            }
            if (pairs.isNotEmpty()) {
                sb.append("Row ").append(rowIdx).append(": ")
                    .append(pairs.joinToString(" | "))
                    .append('\n')
            }
        }
        return sb.toString()
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        }
        return rows
    }

    private fun normalizeText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("[ \\t\\x0B\\f]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
