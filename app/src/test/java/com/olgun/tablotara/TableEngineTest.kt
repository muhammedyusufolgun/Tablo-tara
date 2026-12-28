package com.olgun.tablotara

import org.junit.Assert.*
import org.junit.Test

class TableEngineTest {
    @Test fun ruledGridPreservesBlankCells() {
        val words = listOf(
            Word("Ürün",15,12,50,24),
            Word("Adet",110,12,145,24),
            Word("Kalem",15,50,52,62),
            Word("Defter",15,90,55,102),
            Word("8",120,90,130,102)
        )
        val result = TableEngine.build(words,listOf(0,100,200),listOf(0,40,80,120))
        assertTrue(result.ruled)
        assertEquals(listOf(listOf("Ürün","Adet"),listOf("Kalem",""),listOf("Defter","8")),result.cells)
    }

    @Test fun borderlessColumns() {
        val words = listOf(
            Word("Ürün",10,10,40,23),Word("Adet",110,10,140,23),
            Word("Kalem",12,45,45,58),Word("5",112,45,120,58),
            Word("Defter",11,80,44,93),Word("10",111,80,123,93)
        )
        val result = TableEngine.build(words,emptyList(),emptyList())
        assertFalse(result.ruled)
        assertEquals(listOf(listOf("Ürün","Adet"),listOf("Kalem","5"),listOf("Defter","10")),result.cells)
    }

    @Test fun straightLinesAndEmptyImage() {
        val w=160; val h=120
        val pixels=IntArray(w*h) { -1 }
        for (y in listOf(10,60,110)) for (x in 10..150) pixels[y*w+x]=0xFF000000.toInt()
        for (x in listOf(10,80,150)) for (y in 10..110) pixels[y*w+x]=0xFF000000.toInt()
        assertEquals(listOf(10,60,110),TableEngine.detectLines(w,h,pixels,true))
        assertEquals(listOf(10,80,150),TableEngine.detectLines(w,h,pixels,false))
        assertTrue(TableEngine.build(emptyList(),emptyList(),emptyList()).cells.isEmpty())
    }
    @Test fun tightlyCroppedBordersRetainEveryWord() {
        val words=listOf(Word("A",8,5,18,15),Word("B",108,5,118,15),Word("C",8,55,18,65),Word("D",108,55,118,65))
        val result=TableEngine.build(words,listOf(100),listOf(40),200,100)
        assertTrue(result.ruled)
        assertEquals(listOf(listOf("A","B"),listOf("C","D")),result.cells)
    }
}
