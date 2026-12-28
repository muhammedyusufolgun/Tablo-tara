package com.olgun.tablotara

import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExcelExport {
    // Preserve identifiers (00123), long numbers and ambiguous separators as text.
    // Infer isolated, uncomplicated numeric values or Turkish decimal notation.
    fun numeric(text: String): String? {
        val s = text.trim()
        if (s != text || s.isEmpty() || s.length > 25) return null
        val normalized = when {
            Regex("-?(0|[1-9][0-9]*)(,[0-9]+)?").matches(s) -> s.replace(',', '.')
            Regex("-?[1-9][0-9]{0,2}(\\.[0-9]{3})+,[0-9]+").matches(s) -> s.replace(".", "").replace(',', '.')
            Regex("-?(0|[1-9][0-9]*)\\.[0-9]{1,2}").matches(s) -> s
            else -> return null
        }
        return try {
            val d = BigDecimal(normalized)
            if (d.precision() > 15) null else d.toPlainString()
        } catch (_: NumberFormatException) { null }
    }

    private fun xml(s: String): String = buildString {
        s.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c == '\t' || c == '\n' || c == '\r' || c >= ' ') append(c)
            }
        }
    }
    fun column(i: Int): String {
        var n = i + 1
        val b = StringBuilder()
        while (n > 0) { n--; b.append(('A'.code + n % 26).toChar()); n /= 26 }
        return b.reverse().toString()
    }

    fun xlsx(output: OutputStream, table: List<List<String>>) {
        ZipOutputStream(output).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" + value).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            entry("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            entry("xl/workbook.xml", """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Tablo" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            entry("xl/styles.xml", """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FF075985"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE0F2FE"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            val sheet = buildString {
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols>""")
                val count = table.maxOfOrNull { it.size } ?: 1
                for (c in 0 until count) {
                    val width = (table.maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0).coerceIn(10, 45) + 2
                    append("""<col min="${c + 1}" max="${c + 1}" width="$width" customWidth="1"/>""")
                }
                append("</cols><sheetData>")
                table.forEachIndexed { r, row ->
                    append("""<row r="${r + 1}">""")
                    row.forEachIndexed { c, value ->
                        val ref = column(c) + (r + 1)
                        val style = if (r == 0) 1 else 0
                        val n = numeric(value)
                        if (n != null) append("""<c r="$ref" s="$style" t="n"><v>$n</v></c>""")
                        else append("""<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${xml(value.take(32767))}</t></is></c>""")
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            entry("xl/worksheets/sheet1.xml", sheet)
        }
    }

    fun csv(output: OutputStream, table: List<List<String>>) {
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            table.forEach { row ->
                writer.write(row.joinToString(";") { value ->
                    // Avoid interpreted spreadsheet formulas from OCR/user text.
                    val dangerous = value.trimStart().firstOrNull() in listOf('=', '+', '-', '@') || value.firstOrNull() in listOf('\t', '\r', '\n')
                    val safe = if (dangerous && numeric(value) == null) "'$value" else value
                    "\"" + safe.replace("\"", "\"\"") + "\""
                })
                writer.write("\r\n")
            }
        }
    }
}
