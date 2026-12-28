package tr.olgun.excel

import java.math.BigDecimal
import java.util.Locale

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
data class ComparisonResult(val diffs: List<Diff>, val matched: Int)
object Compare {
    /** Compare all nonblank cells by address, including sheets present on only one side. */
    fun runAll(old: Book, new: Book): ComparisonResult {
        fun clean(book: Book): Book = book.mapValues { (_,cells) ->
            cells.filterValues { it.raw.isNotEmpty() || it.formula != null }
        }
        val a=clean(old)
        val b0=clean(new)
        // A lone sheet on each side is naturally the counterpart even if renamed.
        val b=if(a.size==1 && b0.size==1 && a.keys.first()!=b0.keys.first()) mapOf(a.keys.first() to b0.values.first()) else b0
        val diffs=run(a,b,null)
        val same=a.values.sumOf { it.size }-diffs.count { it.before!=null }
        return ComparisonResult(diffs,same)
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
