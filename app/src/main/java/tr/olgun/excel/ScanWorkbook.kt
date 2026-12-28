package tr.olgun.excel

import com.olgun.tablotara.ExcelExport

/** Same value semantics as the scanner's XLSX export, without a temporary file. */
object ScanWorkbook {
    fun fromRows(rows: List<List<String>>): Book {
        val cells = linkedMapOf<Pos,Value>()
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, value ->
                if (value.isNotEmpty()) {
                    val numeric = ExcelExport.numeric(value)
                    cells[Pos(r+1,c+1)] = if (numeric != null) Value("number",number(numeric)) else Value("text",value)
                }
            }
        }
        return mapOf("Tablo" to cells)
    }
}
