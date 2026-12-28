package tr.olgun.excel

import org.xmlpull.v1.XmlPullParserFactory
import org.xmlpull.v1.XmlPullParser
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import java.io.File
import java.io.OutputStream
import java.net.URI
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object WorkbookIO {
    private const val MAX_ENTRY = 64L * 1024 * 1024
    private const val MAX_CELLS = 350_000
    fun read(file: File): Book {
        val magic = file.inputStream().use { it.read() }
        return if (magic == 0x50) xlsx(file) else xls(file)
    }
    private fun xls(file: File): Book {
        val result = linkedMapOf<String, Sheet>()
        var count = 0
        file.inputStream().use { input ->
            HSSFWorkbook(input).use { book ->
                for (sheet in book) {
                    val cells = linkedMapOf<Pos, Value>()
                    for (row in sheet) for (cell in row) {
                        val item = readCell(cell) ?: continue
                        require(++count <= MAX_CELLS) { "Dosyada çok fazla dolu hücre var (sınır 350.000)." }
                        cells[Pos(row.rowNum + 1, cell.columnIndex + 1)] = item
                    }
                    result[sheet.sheetName] = cells
                }
            }
        }
        return result
    }
    private fun readCell(c: Cell): Value? {
        val formula = if (c.cellType == CellType.FORMULA) c.cellFormula else null
        val type = if (formula != null) c.cachedFormulaResultType else c.cellType
        return when (type) {
            CellType.STRING -> c.stringCellValue.takeIf { it.isNotEmpty() || formula != null }?.let { Value("text", it, formula) }
            CellType.NUMERIC -> Value("number", number(c.numericCellValue.toString()), formula)
            CellType.BOOLEAN -> Value("bool", if (c.booleanCellValue) "TRUE" else "FALSE", formula)
            CellType.ERROR -> Value("error", org.apache.poi.ss.usermodel.FormulaError.forInt(c.errorCellValue).string, formula)
            else -> formula?.let { Value("text", "", it) }
        }
    }
    private fun XmlPullParser.attr(name: String): String? =
        (0 until attributeCount).firstOrNull { getAttributeName(it) == name }?.let { getAttributeValue(it) }
    private fun parse(zip: ZipFile, name: String, handle: (XmlPullParser) -> Unit): Boolean {
        val entry = zip.getEntry(name) ?: return false
        require(entry.size in 0..MAX_ENTRY) { "Excel çalışma sayfası çok büyük." }
        zip.getInputStream(entry).use { input ->
            val p = XmlPullParserFactory.newInstance().newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            p.setInput(input, null)
            while (p.eventType != XmlPullParser.END_DOCUMENT) {
                require(p.eventType != XmlPullParser.DOCDECL) { "DTD desteklenmiyor." }
                handle(p)
                p.next()
            }
        }
        return true
    }
    private fun xlsx(file: File): Book {
        ZipFile(file).use { zip ->
            val strings = arrayListOf<String>()
            var string = StringBuilder()
            var inString = false
            var phonetic = false
            parse(zip, "xl/sharedStrings.xml") { p ->
                if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                    "si" -> { string = StringBuilder(); inString = true }
                    "rPh" -> phonetic = true
                    "t" -> if (inString && !phonetic) string.append(p.nextText())
                }
                if (p.eventType == XmlPullParser.END_TAG) when (p.name) {
                    "si" -> { strings.add(string.toString()); inString = false }
                    "rPh" -> phonetic = false
                }
            }
            val rel = mutableMapOf<String, String>()
            parse(zip, "xl/_rels/workbook.xml.rels") { p ->
                if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship" && p.attr("TargetMode") != "External") {
                    val id = p.attr("Id")
                    val target = p.attr("Target")
                    if (id != null && target != null && p.attr("Type")?.endsWith("/worksheet") == true) {
                        val path = URI("xl/").resolve(target).normalize().path.trimStart('/')
                        if (!path.startsWith("../")) rel[id] = path
                    }
                }
            }
            val sheets = linkedMapOf<String, String>()
            require(parse(zip, "xl/workbook.xml") { p ->
                if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") {
                    val name = p.attr("name") ?: return@parse
                    val id = p.attr("id") ?: return@parse
                    rel[id]?.let { sheets[name] = it }
                }
            }) { "Geçerli bir XLSX dosyası değil." }
            require(sheets.isNotEmpty()) { "Okunabilir Excel çalışma sayfası bulunamadı." }
            var count = 0
            val book = linkedMapOf<String, Sheet>()
            for ((name, path) in sheets) {
                val cells = linkedMapOf<Pos, Value>()
                var row = 0
                var col = 0
                var address: Pos? = null
                var type = ""
                var raw = ""
                var formula: String? = null
                var inline = StringBuilder()
                val sharedFormulas = mutableMapOf<String, String>()
                var phoneticRun = false
                require(parse(zip, path) { p ->
                    if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                        "row" -> { row = p.attr("r")?.toIntOrNull() ?: (row+1); col = 0 }
                        "c" -> { address = p.attr("r")?.let(::position) ?: Pos(row, col+1); col = address!!.col; type = p.attr("t").orEmpty(); raw = ""; formula = null; inline = StringBuilder() }
                        "v" -> if (address != null) raw = p.nextText()
                        "f" -> if (address != null) {
                            val shared = p.attr("si")
                            val f = p.nextText()
                            formula = if (shared != null) {
                                if (f.isNotEmpty()) sharedFormulas[shared] = f
                                if (f.isNotEmpty()) f else "shared:" + (sharedFormulas[shared] ?: shared)
                            } else f
                        }
                        "rPh" -> phoneticRun = true
                        "t" -> if (address != null && !phoneticRun) inline.append(p.nextText())
                    }
                    if (p.eventType == XmlPullParser.END_TAG && p.name == "rPh") phoneticRun = false
                    if (p.eventType == XmlPullParser.END_TAG && p.name == "c" && address != null) {
                        val v = when(type) {
                            "s" -> Value("text",strings.getOrNull(raw.toIntOrNull() ?: -1) ?: error("Geçersiz paylaşımlı metin."), formula)
                            "inlineStr" -> Value("text", inline.toString(), formula)
                            "str" -> Value("text", raw, formula)
                            "b" -> Value("bool", if (raw == "1") "TRUE" else "FALSE", formula)
                            "e" -> Value("error", raw, formula)
                            "d" -> Value("date", raw, formula)
                            else -> Value("number", number(raw), formula)
                        }
                        if (v.raw.isNotEmpty() || v.formula != null) {
                            require(++count <= MAX_CELLS) { "Dosyada çok fazla dolu hücre var (sınır 350.000)." }
                            cells[address!!] = v
                        }
                        address = null
                    }
                }) { "Çalışma sayfası okunamadı: $name" }
                book[name] = cells
            }
            return book
        }
    }

    private fun xml(s: String): String = buildString {
        s.take(32767).forEach { c -> when(c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> if (c >= ' ' || c == '\n' || c == '\r' || c == '\t') append(c)
        } }
    }
    fun write(output: OutputStream, diffs: List<Diff>) {
        ZipOutputStream(output.buffered()).use { zip ->
            fun entry(name: String, contents: String) {
                zip.putNextEntry(ZipEntry(name)); zip.write(contents.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            entry("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            entry("xl/workbook.xml", """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Farklar" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            val fills = listOf("FFDCfCE7","FFFEF3C7","FFFEE2E2","FFDCEBF5").joinToString("") { """<fill><patternFill patternType="solid"><fgColor rgb="${it.uppercase()}"/><bgColor indexed="64"/></patternFill></fill>""" }
            val xfs = (2..5).joinToString("") { """<xf numFmtId="0" fontId="0" fillId="$it" borderId="0" xfId="0" applyFill="1"/>""" }
            entry("xl/styles.xml", """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts><fills count="6"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>$fills</fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="5"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>$xfs</cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            fun out(s: String) { zip.write(s.toByteArray(Charsets.UTF_8)) }
            out("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols><col min="1" max="3" width="22" customWidth="1"/><col min="4" max="5" width="45" customWidth="1"/></cols><sheetData>""")
            fun row(n: Int, values: List<String>, style: Int) {
                out("<row r=\"$n\">")
                values.forEachIndexed { i, s -> out("""<c r="${colName(i+1)}$n" s="$style" t="inlineStr"><is><t xml:space="preserve">${xml(s)}</t></is></c>""") }
                out("</row>")
            }
            row(1,listOf("Çalışma sayfası","Hücre","Durum","Eski değer","Yeni değer"),4)
            diffs.forEachIndexed { i, d -> row(i+2,listOf(d.sheet,d.address,d.kind.title,d.before?.display().orEmpty(),d.after?.display().orEmpty()),d.kind.ordinal+1) }
            out("</sheetData><autoFilter ref=\"A1:E${diffs.size+1}\"/></worksheet>")
            zip.closeEntry()
        }
    }
}
