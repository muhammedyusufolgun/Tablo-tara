package tr.olgun.excel

import com.olgun.tablotara.ExcelExport
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ScanWorkbookTest {
    @Test fun scannedTableMatchesItsExport() {
        val rows = listOf(listOf("Ürün", "Adet", "Kod"), listOf("Kalem", "1.234,50","0012"),listOf("Defter","","=1+2"))
        val file = File.createTempFile("scan-",".xlsx")
        try {
            file.outputStream().use { ExcelExport.xlsx(it,rows) }
            val scanned = ScanWorkbook.fromRows(rows)
            assertEquals(scanned,WorkbookIO.read(file))
            assertTrue(Compare.run(scanned,WorkbookIO.read(file)).isEmpty())
            assertEquals(Value("text","0012"),scanned["Tablo"]?.get(Pos(2,3)))
        } finally { file.delete() }
    }
}
