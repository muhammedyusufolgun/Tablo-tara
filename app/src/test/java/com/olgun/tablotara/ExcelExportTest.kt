package com.olgun.tablotara

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExcelExportTest {
    @Test fun numberTypesAndIdentifiers() {
        assertEquals("1234.56", ExcelExport.numeric("1.234,56"))
        assertEquals("12.50", ExcelExport.numeric("12,50"))
        assertEquals("-12", ExcelExport.numeric("-12"))
        assertNull(ExcelExport.numeric("00123"))
        assertNull(ExcelExport.numeric("1234567890123456"))
        assertNull(ExcelExport.numeric("=1+2"))
        assertEquals("AA",ExcelExport.column(26))
    }

    @Test fun validWorkbookXmlAndEscaping() {
        val out = ByteArrayOutputStream()
        ExcelExport.xlsx(out,listOf(listOf("Ürün & açıklama","Fiyat"),listOf("00123","12,5"),listOf("=1+2","<metin>")))
        val files = mutableMapOf<String,String>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val bytes = zip.readBytes()
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream())
                files[e.name] = bytes.toString(Charsets.UTF_8)
            }
        }
        assertEquals(6,files.size)
        val sheet = files.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Ürün &amp; açıklama"))
        assertTrue(sheet.contains("00123"))
        assertTrue(sheet.contains("t=\"n\"><v>12.5</v>"))
        assertTrue(sheet.contains("&lt;metin&gt;"))
        assertFalse(sheet.contains("<f>"))
    }

    @Test fun csvBomQuotesAndSafeFormula() {
        val out = ByteArrayOutputStream()
        ExcelExport.csv(out,listOf(listOf("Türkçe","a;b","=1+2","-5")))
        val s = out.toString("UTF-8")
        assertTrue(s.startsWith("\uFEFF"))
        assertTrue(s.contains("\"a;b\""))
        assertTrue(s.contains("\"'=1+2\""))
        assertTrue(s.contains("\"-5\""))
    }
}
