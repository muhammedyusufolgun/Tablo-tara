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
}
