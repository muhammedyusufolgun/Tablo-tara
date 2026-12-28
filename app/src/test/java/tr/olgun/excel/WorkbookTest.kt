package tr.olgun.excel
import org.junit.Assert.*
import org.junit.Test
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import java.io.File

class WorkbookTest {
    @Test fun xlsxRoundTrip() {
        val file=File.createTempFile("report", ".xlsx")
        try {
            file.outputStream().use { WorkbookIO.write(it,listOf(Diff("S",Pos(1,1),Pos(1,1),Value("text","<eski>"),Value("text","Türkçe & yeni")))) }
            val book=WorkbookIO.read(file)
            assertEquals("Türkçe & yeni", book["Farklar"]?.get(Pos(2,5))?.raw)
            assertEquals("<eski>", book["Farklar"]?.get(Pos(2,4))?.raw)
            assertEquals("Değişen", book["Farklar"]?.get(Pos(2,3))?.raw)
        } finally { file.delete() }
    }
    @Test fun legacyXls() {
        val file=File.createTempFile("legacy", ".xls")
        try {
            HSSFWorkbook().use { book ->
                val row=book.createSheet("S").createRow(0)
                row.createCell(0).setCellValue("Kayıt")
                row.createCell(1).setCellValue(15.0)
                row.createCell(2).cellFormula="B1+2"
                book.creationHelper.createFormulaEvaluator().evaluateAll()
                file.outputStream().use { book.write(it) }
            }
            val book=WorkbookIO.read(file)
            assertEquals(Value("text","Kayıt"),book["S"]?.get(Pos(1,1)))
            assertEquals(Value("number","15"),book["S"]?.get(Pos(1,2)))
            assertEquals(Value("number","17","B1+2"),book["S"]?.get(Pos(1,3)))
        } finally { file.delete() }
    }
}
