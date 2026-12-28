package tr.olgun.excel
import org.junit.Assert.*
import org.junit.Test

class CompareTest {
    private fun v(s: String) = Value("text", s)
    @Test fun differences() {
        val a = mapOf("S" to mapOf(Pos(1,1) to v("x"), Pos(1,2) to v("a"), Pos(2,1) to v("delete")))
        val b = mapOf("S" to mapOf(Pos(1,1) to v("x"), Pos(1,2) to v("b"), Pos(3,1) to v("add")))
        val ds = Compare.run(a,b)
        assertEquals(listOf(Kind.CHANGED,Kind.REMOVED,Kind.ADDED),ds.map { it.kind })
        assertEquals("B1",ds[0].address)
    }
    @Test fun sortedKeys() {
        val a = mapOf("S" to mapOf(Pos(2,1) to v("1"), Pos(2,2) to v("A"), Pos(3,1) to v("2"), Pos(3,2) to v("B")))
        val b = mapOf("S" to mapOf(Pos(3,1) to v("1"), Pos(3,2) to v("A"), Pos(2,1) to v("2"), Pos(2,2) to v("B")))
        assertTrue(Compare.run(a,b,1).isEmpty())
    }
    @Test fun formula() {
        val p=Pos(1,1)
        assertEquals(Kind.CHANGED, Compare.run(mapOf("S" to mapOf(p to Value("number","1","1+0"))),mapOf("S" to mapOf(p to Value("number","1","2-1")))).single().kind)
    }
    @Test fun column() { assertEquals("XFD",colName(16384)); assertEquals(Pos(37,28),position("AB37")); assertEquals("1",number("1.000")) }
    @Test fun comparesEveryPopulatedCellAndCountsExactly() {
        val a=mapOf("Data" to mapOf(Pos(1,1) to v("A"),Pos(2,1) to v("keep"),Pos(3,1) to v("delete"),Pos(4,3) to v("old")))
        val b=mapOf("Data" to mapOf(Pos(1,1) to v("B"),Pos(2,1) to v("keep"),Pos(5,2) to v("add"),Pos(4,3) to v("new")))
        val result=Compare.runAll(a,b)
        assertEquals(1,result.matched)
        assertEquals(1,result.diffs.count { it.kind==Kind.ADDED })
        assertEquals(1,result.diffs.count { it.kind==Kind.REMOVED })
        assertEquals(2,result.diffs.count { it.kind==Kind.CHANGED })
    }
    @Test fun singleSheetRenameDoesNotCreateFalseAddRemove() {
        val a=mapOf("Sayfa1" to mapOf(Pos(1,1) to v("A"),Pos(2,1) to v("B")))
        val b=mapOf("Veri" to mapOf(Pos(1,1) to v("A"),Pos(2,1) to v("C")))
        val result=Compare.runAll(a,b)
        assertEquals(1,result.matched)
        assertEquals(Kind.CHANGED,result.diffs.single().kind)
    }
    @Test fun multipleSheetsIncludeUnmatchedSheets() {
        val a=mapOf("A" to mapOf(Pos(1,1) to v("same")), "Kaldırılan" to mapOf(Pos(1,1) to v("old")))
        val b=mapOf("A" to mapOf(Pos(1,1) to v("same")), "Eklenen" to mapOf(Pos(2,2) to v("new")))
        val result=Compare.runAll(a,b)
        assertEquals(1,result.matched)
        assertEquals(setOf(Kind.ADDED,Kind.REMOVED),result.diffs.map { it.kind }.toSet())
    }

    private fun table(vararg rows: List<String>): Book = mapOf("S" to buildMap {
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, value ->
                if (value.isNotEmpty()) put(Pos(r+1,c+1),v(value))
            }
        }
    })

    @Test fun insertedAndDeletedRowsWithShiftedAddressesAreNotChanges() {
        val a=table(listOf("ID","Ad","Tutar"),listOf("1","Ali","100"),
            listOf("2","Bora","200"),listOf("3","Cem","300"),listOf("4","Deniz","400"))
        val b=table(listOf("ID","Ad","Tutar"),listOf("9","Ece","900"),
            listOf("1","Ali","100"),listOf("3","Cem","350"),listOf("4","Deniz","400"))
        val result=Compare.runAll(a,b)
        assertEquals(DifferenceCount(3,1),result.counts[Kind.ADDED])
        assertEquals(DifferenceCount(3,1),result.counts[Kind.REMOVED])
        assertEquals(DifferenceCount(1,1),result.counts[Kind.CHANGED])
        assertEquals(11,result.matched)
        assertTrue(result.diffs.filter { it.kind==Kind.ADDED }.all { it.oldPos==null && it.newPos?.row==2 })
        assertTrue(result.diffs.filter { it.kind==Kind.REMOVED }.all { it.newPos==null && it.oldPos?.row==3 })
        assertEquals("C4",result.diffs.single { it.kind==Kind.CHANGED }.address)
    }

    @Test fun insertedRowWithEditedShiftedRow() {
        val a=table(listOf("ID","Value"),listOf("1","A"),listOf("2","B"),listOf("3","C"))
        val b=table(listOf("ID","Value"),listOf("4","D"),listOf("1","A"),listOf("2","B2"),listOf("3","C"))
        val result=Compare.runAll(a,b)
        assertEquals(DifferenceCount(2,1),result.counts[Kind.ADDED])
        assertEquals(null,result.counts[Kind.REMOVED])
        assertEquals(DifferenceCount(1,1),result.counts[Kind.CHANGED])
        assertEquals("B3 → B4",result.diffs.single { it.kind==Kind.CHANGED }.address)
        assertEquals(7,result.matched)
    }

    @Test fun identicalDuplicatesAreConsumedOnce() {
        val a=table(listOf("Başlık"),listOf("A"),listOf("A"),listOf("B"),listOf("B"))
        val b=table(listOf("Başlık"),listOf("A"),listOf("B"),listOf("B"),listOf("B"))
        val result=Compare.runAll(a,b)
        assertEquals(4,result.matched)
        assertEquals(DifferenceCount(1,1),result.counts[Kind.ADDED])
        assertEquals(DifferenceCount(1,1),result.counts[Kind.REMOVED])
        assertEquals(null,result.counts[Kind.CHANGED])
    }

    @Test fun sameRowsReorderedHaveNoFalseDifferences() {
        val a=table(listOf("A","1"),listOf("B","2"),listOf("C","3"))
        val b=table(listOf("C","3"),listOf("A","1"),listOf("B","2"))
        val result=Compare.runAll(a,b)
        assertTrue(result.diffs.isEmpty())
        assertEquals(6,result.matched)
    }

    @Test fun additionsAndRemovalsInsideAnEditedRowAreCountedSeparately() {
        val a=table(listOf("ID","A","B","C"),listOf("10","old","delete",""))
        val b=table(listOf("ID","A","B","C"),listOf("10","new","","add"))
        val result=Compare.runAll(a,b)
        for(kind in Kind.values()) assertEquals(DifferenceCount(1,1),result.counts[kind])
        assertEquals(5,result.matched)
    }

    @Test fun everyNonblankCellIsAccountedFor() {
        val a=table(listOf("H","V"),listOf("1","A"),listOf("2","B"),listOf("3","C"))
        val b=table(listOf("H","V"),listOf("4","D"),listOf("1","A2"),listOf("3","C"),listOf("5","E"))
        val result=Compare.runAll(a,b)
        assertEquals(a.values.sumOf { it.size }, result.matched+result.diffs.count { it.before!=null })
        assertEquals(b.values.sumOf { it.size }, result.matched+result.diffs.count { it.after!=null })
    }
}
