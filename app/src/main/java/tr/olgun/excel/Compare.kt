package tr.olgun.excel

import java.math.BigDecimal
import java.util.Locale
import java.util.ArrayDeque
import java.util.TreeMap

data class Pos(val row: Int, val col: Int) : Comparable<Pos> {
    override fun compareTo(other: Pos) = compareValuesBy(this, other, Pos::row, Pos::col)
    override fun toString() = colName(col) + row
}
fun colName(column: Int): String {
    var n = column
    val s = StringBuilder()
    while (n > 0) { n--; s.append(('A'.code + n % 26).toChar()); n /= 26 }
    return s.reverse().toString()
}
fun colNumber(name: String): Int {
    val s = name.trim().uppercase(Locale.ROOT)
    require(s.matches(Regex("[A-Z]{1,3}"))) { "Anahtar sütun A–XFD arasında olmalıdır." }
    val n = s.fold(0) { a, c -> a * 26 + c.code - 'A'.code + 1 }
    require(n in 1..16384) { "Anahtar sütun A–XFD arasında olmalıdır." }
    return n
}
fun position(address: String): Pos {
    val letters = address.takeWhile { it.isLetter() }
    return Pos(address.drop(letters.length).toInt(), colNumber(letters))
}
fun number(value: String): String = try {
    BigDecimal(value).stripTrailingZeros().toPlainString()
} catch (_: NumberFormatException) { value }

data class Value(val type: String, val raw: String, val formula: String? = null) {
    fun display(): String = if (formula != null) "=$formula" + if (raw.isNotEmpty()) "  →  $raw" else "" else raw
}
typealias Sheet = Map<Pos, Value>
typealias Book = Map<String, Sheet>
enum class Kind(val title: String) { ADDED("Eklenen"), CHANGED("Değişen"), REMOVED("Silinen") }
data class Diff(val sheet: String, val oldPos: Pos?, val newPos: Pos?, val before: Value?, val after: Value?) {
    val kind = when { before == null -> Kind.ADDED; after == null -> Kind.REMOVED; else -> Kind.CHANGED }
    val address get() = if (oldPos != null && newPos != null && oldPos != newPos) "$oldPos → $newPos" else (newPos ?: oldPos).toString()
}
/** Shared screen/report filter. Null means every difference, in original order. */
internal fun List<Diff>.filteredBy(kind: Kind?): List<Diff> = if (kind == null) this else filter { it.kind == kind }

data class DifferenceCount(val cells: Int, val rows: Int)

data class ComparisonResult(val diffs: List<Diff>, val matched: Int) {
    /** Count the same rows/cells shown by the result list and used by exports. */
    val counts: Map<Kind, DifferenceCount> = diffs.groupBy { it.kind }.mapValues { (_, entries) ->
        DifferenceCount(entries.size, entries.map { d ->
            d.sheet to (d.newPos ?: d.oldPos)!!.row
        }.toSet().size)
    }
}

object Compare {
    private data class DataRow(val number: Int, val cells: Map<Int, Value>)
    private data class CellKey(val column: Int, val value: Value)

    private fun rows(sheet: Sheet): List<DataRow> {
        val result = TreeMap<Int, MutableMap<Int, Value>>()
        for ((p, value) in sheet) {
            if (value.raw.isEmpty() && value.formula == null) continue
            result.getOrPut(p.row) { linkedMapOf() }[p.col] = value
        }
        return result.map { (n, cells) -> DataRow(n, cells) }
    }

    /**
     * Compare every populated cell after aligning records. Exact rows are matched
     * even after insertions, deletions or reordering; duplicates are consumed once.
     * An unambiguous shared value in the same column can match an edited row.
     * Remaining ambiguous edits use the unchanged address or a consistent offset
     * inferred from neighboring matched rows, never a pairing across a shift.
     */
    fun runAll(old: Book, new: Book): ComparisonResult {
        val b = if (old.size == 1 && new.size == 1 && old.keys.first() != new.keys.first())
            mapOf(old.keys.first() to new.values.first()) else new
        val diffs = ArrayList<Diff>()
        var matched = 0
        for (name in (old.keys + b.keys).sorted()) {
            val aRows = rows(old[name].orEmpty())
            val bRows = rows(b[name].orEmpty())
            val availableA = aRows.associateByTo(linkedMapOf()) { it.number }
            val availableB = bRows.associateByTo(linkedMapOf()) { it.number }
            val anchors = TreeMap<Int, Int>()
            fun pair(a: DataRow, next: DataRow) {
                availableA.remove(a.number)
                availableB.remove(next.number)
                anchors[a.number] = next.number
                for (col in (a.cells.keys + next.cells.keys).sorted()) {
                    val before = a.cells[col]
                    val after = next.cells[col]
                    if (before == after) matched++
                    else diffs += Diff(name, before?.let { Pos(a.number, col) },
                        after?.let { Pos(next.number, col) }, before, after)
                }
            }

            // First preserve identical rows at their own address.
            for (a in aRows) {
                val next = availableB[a.number]
                if (next != null && a.cells == next.cells) pair(a, next)
            }

            // Match shifted/reordered identical rows, without losing duplicate records.
            val byValue = HashMap<Map<Int, Value>, ArrayDeque<DataRow>>()
            for (next in availableB.values) byValue.getOrPut(next.cells) { ArrayDeque() }.addLast(next)
            for (a in availableA.values.toList()) {
                val candidates = byValue[a.cells] ?: continue
                val next = candidates.pollFirst() ?: continue
                pair(a, next)
                if (candidates.isEmpty()) byValue.remove(a.cells)
            }
            byValue.clear()

            // Unique shared cells identify edited rows without asking for a key column.
            // Index only candidate cells; invalidate values repeated elsewhere in the sheet.
            if (availableA.isNotEmpty() && availableB.isNotEmpty()) {
                fun uniqueIndex(remaining: Collection<DataRow>, all: List<DataRow>): Map<CellKey, Int> {
                    val index = HashMap<CellKey, Int>()
                    for (row in remaining) for ((col, value) in row.cells) {
                        if (value.raw.isBlank()) continue
                        val key = CellKey(col, value)
                        if (index.putIfAbsent(key, row.number) != null) index[key] = 0
                    }
                    for (row in all) for ((col, value) in row.cells) {
                        val key = CellKey(col, value)
                        val owner = index[key] ?: continue
                        if (owner != row.number) index[key] = 0
                    }
                    return index
                }
                val aKeys = uniqueIndex(availableA.values, aRows)
                val bKeys = uniqueIndex(availableB.values, bRows)
                val candidatesA = HashMap<Int, Int>()
                val candidatesB = HashMap<Int, Int>()
                fun candidate(map: MutableMap<Int, Int>, from: Int, to: Int) {
                    val existing = map.putIfAbsent(from, to)
                    if (existing != null && existing != to) map[from] = 0
                }
                for ((key, a) in aKeys) {
                    val next = bKeys[key] ?: continue
                    if (a > 0 && next > 0) {
                        candidate(candidatesA, a, next)
                        candidate(candidatesB, next, a)
                    }
                }
                for (a in availableA.values.toList()) {
                    val next = candidatesA[a.number] ?: continue
                    if (next > 0 && candidatesB[next] == a.number)
                        pair(a, availableB.getValue(next))
                }
            }

            // A genuinely changed, unidentifiable row can be compared at a stable
            // aligned address. Conflicting surrounding offsets indicate structural
            // change: keep unmatched rows as additions/removals rather than shifts.
            val alignment = TreeMap(anchors)
            val oldContent = if (availableA.isNotEmpty() && availableB.isNotEmpty())
                aRows.mapTo(hashSetOf()) { it.cells } else emptySet()
            val newContent = if (availableA.isNotEmpty() && availableB.isNotEmpty())
                bRows.mapTo(hashSetOf()) { it.cells } else emptySet()
            for (a in availableA.values.toList()) {
                val lower = alignment.lowerEntry(a.number)?.let { it.value - it.key }
                val upper = alignment.higherEntry(a.number)?.let { it.value - it.key }
                if (lower != null && upper != null && lower != upper) continue
                val next = availableB[a.number + (lower ?: upper ?: 0)] ?: continue
                // Excess occurrences of an existing record remain real additions/deletions.
                if (a.cells in newContent || next.cells in oldContent) continue
                if (a.cells.keys.any { it in next.cells }) pair(a, next)
            }
            for (a in availableA.values) for ((col, value) in a.cells)
                diffs += Diff(name, Pos(a.number, col), null, value, null)
            for (next in availableB.values) for ((col, value) in next.cells)
                diffs += Diff(name, null, Pos(next.number, col), null, value)
        }
        diffs.sortWith(compareBy<Diff>({ it.sheet }, { it.newPos ?: it.oldPos }, { it.kind.ordinal }))
        return ComparisonResult(diffs, matched)
    }

    fun run(old: Book, new: Book, keyColumn: Int? = null): List<Diff> {
        val result = ArrayList<Diff>()
        for (name in (old.keys + new.keys).sorted()) {
            val a = old[name].orEmpty()
            val b = new[name].orEmpty()
            if (keyColumn == null || name !in old || name !in new) {
                for (p in (a.keys + b.keys).sorted()) {
                    if (a[p] != b[p]) result += Diff(name, p.takeIf { it in a }, p.takeIf { it in b }, a[p], b[p])
                }
            } else {
                val rowsA = a.entries.groupBy { it.key.row }
                val rowsB = b.entries.groupBy { it.key.row }
                fun keyRows(rows: Map<Int, List<Map.Entry<Pos, Value>>>): Map<String, Int> {
                    val index = linkedMapOf<String, Int>()
                    for ((row, cells) in rows.toSortedMap()) {
                        if (row == 1) { index["#HEADER"] = row; continue }
                        val k = cells.firstOrNull { it.key.col == keyColumn }?.value
                        require(k != null && k.raw.isNotBlank()) { "$name: $row. satırın anahtar hücresi boş." }
                        val id = "K:${k.type}:${k.raw}"
                        require(index.put(id, row) == null) { "$name: yinelenen anahtar: ${k.raw}" }
                    }
                    return index
                }
                val indexA = keyRows(rowsA)
                val indexB = keyRows(rowsB)
                for (id in indexA.keys + indexB.keys) {
                    val ra = indexA[id]; val rb = indexB[id]
                    val ca = ra?.let { rowsA[it] }?.associate { it.key.col to it.value }.orEmpty()
                    val cb = rb?.let { rowsB[it] }?.associate { it.key.col to it.value }.orEmpty()
                    for (c in (ca.keys + cb.keys).sorted()) {
                        if (ca[c] != cb[c]) result += Diff(name, ra?.let { Pos(it,c) }?.takeIf { c in ca }, rb?.let { Pos(it,c) }?.takeIf { c in cb }, ca[c], cb[c])
                    }
                }
            }
        }
        return result
    }
}
