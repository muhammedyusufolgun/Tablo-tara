package tr.olgun.excel
import org.junit.Assert.*
import org.junit.Test
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import java.io.File
import java.util.zip.ZipFile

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

    @Test fun shiftedXlsRowsAndColoredXlsxReport() {
        val old=File.createTempFile("old-list", ".xls")
        val next=File.createTempFile("new-list", ".xls")
        val report=File.createTempFile("diff-list", ".xlsx")
        try {
            fun write(file:File, values:List<List<String>>) {
                HSSFWorkbook().use { book ->
                    val sheet=book.createSheet("S")
                    values.forEachIndexed { r, cells ->
                        val row=sheet.createRow(r)
                        cells.forEachIndexed { c, value -> row.createCell(c).setCellValue(value) }
                    }
                    file.outputStream().use { book.write(it) }
                }
            }
            write(old,listOf(listOf("ID","Ad"),listOf("1","Ali"),listOf("2","Bora"),listOf("3","Cem")))
            write(next,listOf(listOf("ID","Ad"),listOf("4","Deniz"),listOf("1","Ali"),listOf("3","Cem yeni")))
            val result=Compare.runAll(WorkbookIO.read(old),WorkbookIO.read(next))
            assertEquals(DifferenceCount(2,1),result.counts[Kind.ADDED])
            assertEquals(DifferenceCount(2,1),result.counts[Kind.REMOVED])
            assertEquals(DifferenceCount(1,1),result.counts[Kind.CHANGED])
            report.outputStream().use { WorkbookIO.write(it,result.diffs) }
            val values=WorkbookIO.read(report).getValue("Farklar")
            for(kind in Kind.values()) {
                assertEquals(result.counts.getValue(kind).cells,
                    values.count { it.key.col==3 && it.value.raw==kind.title })
            }
            ZipFile(report).use { zip ->
                val styles=zip.getInputStream(zip.getEntry("xl/styles.xml")).bufferedReader().use { it.readText() }
                val sheet=zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().use { it.readText() }
                for(color in listOf("FFBBF7D0","FFFDE68A","FFFECACA")) assertTrue(styles.contains(color))
                result.diffs.forEachIndexed { i,d ->
                    for(col in 'A'..'E') assertTrue(sheet.contains("r=\"$col${i+2}\" s=\"${d.kind.ordinal+1}\""))
                }
            }
        } finally { old.delete(); next.delete(); report.delete() }
    }

    @Test fun filteredReportContainsOnlyVisibleDifferences() {
        val v=Value("text","değer")
        val a=Diff("S",null,Pos(2,1),null,v)
        val c=Diff("S",Pos(3,1),Pos(3,1),v,Value("text","yeni"))
        val d=Diff("S",Pos(4,1),null,v,null)
        val all=listOf(a,c,d,a.copy(newPos=Pos(5,1)))
        val file=File.createTempFile("filtered-report", ".xlsx")
        try {
            for (kind in listOf<Kind?>(Kind.ADDED,Kind.CHANGED,Kind.REMOVED,null)) {
                val visible=all.filteredBy(kind)
                val snapshot=visible.toList()
                assertEquals(if(kind==null) all else all.filter { it.kind==kind },snapshot)
                file.outputStream().use { WorkbookIO.write(it,snapshot) }
                val statuses=WorkbookIO.read(file).getValue("Farklar")
                    .filterKeys { it.col==3 && it.row>1 }.toSortedMap().values.map { it.raw }
                assertEquals(snapshot.map { it.kind.title },statuses)
            }
            val empty=all.filter { it.kind!=Kind.REMOVED }.filteredBy(Kind.REMOVED)
            file.outputStream().use { WorkbookIO.write(it,empty) }
            assertTrue(WorkbookIO.read(file).getValue("Farklar").keys.none { it.row>1 })
        } finally { file.delete() }
    }
}
