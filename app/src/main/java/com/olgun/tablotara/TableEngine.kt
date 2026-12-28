package com.olgun.tablotara

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Word(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val x get() = (left + right) / 2.0
    val y get() = (top + bottom) / 2.0
    val height get() = max(1, bottom - top)
}
data class TableResult(val cells: List<List<String>>, val ruled: Boolean)

object TableEngine {
    const val MAX_ROWS = 300
    const val MAX_COLS = 60

    // Dark-pixel projections: long straight strokes (rather than individual characters).
    // Coordinates stay in the original bitmap coordinate system.
    fun detectLines(w: Int, h: Int, pixels: IntArray, horizontal: Boolean): List<Int> {
        require(w > 0 && h > 0 && pixels.size == w * h)
        val length = if (horizontal) w else h
        val count = if (horizontal) h else w
        val minRun = max(18, (length * .22).roundToInt())
        val maxGap = max(2, length / 340)
        val candidates = ArrayList<Int>()
        for (a in 0 until count) {
            var longest = 0
            var start = -1
            var last = -1
            var dark = 0
            var bestDark = 0
            for (b in 0 until length) {
                val p = if (horizontal) pixels[a * w + b] else pixels[b * w + a]
                val lum = (77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8
                if (lum < 155) {
                    if (start < 0 || b - last > maxGap + 1) {
                        start = b
                        dark = 0
                    }
                    last = b
                    dark++
                    val span = last - start + 1
                    if (span > longest) {
                        longest = span
                        bestDark = dark
                    }
                }
            }
            if (longest >= minRun && bestDark >= longest * .75) candidates.add(a)
        }
        val lines = mutableListOf<Int>()
        var i = 0
        while (i < candidates.size) {
            val start = candidates[i]
            var end = start
            i++
            while (i < candidates.size && candidates[i] - end <= 2) {
                end = candidates[i++]
            }
            if (end - start <= max(14, count / 35)) lines.add((start + end) / 2)
        }
        return lines
    }

    private fun median(n: List<Int>): Double {
        val s = n.sorted()
        return if (s.isEmpty()) 12.0 else s[s.size / 2].toDouble()
    }

    fun build(words: List<Word>, vertical: List<Int>, horizontal: List<Int>, imageWidth: Int? = null, imageHeight: Int? = null): TableResult {
        val clean = words.filter { it.text.isNotBlank() }
        if(clean.isEmpty())return TableResult(emptyList(),false)
        // Tight perspective crops often cut off the external table border. Recover only
        // missing outer boundaries where recognized text actually lies beyond a grid line.
        fun edges(lines:List<Int>,extent:Int?,coordinates:List<Double>):List<Int> {
            val sorted=lines.distinct().sorted().toMutableList()
            if(extent!=null && sorted.isNotEmpty()) {
                if(coordinates.min()<sorted.first() && sorted.first()>0) sorted.add(0,0)
                if(coordinates.max()>=sorted.last() && sorted.last()<extent) sorted.add(extent)
            }
            return sorted
        }
        val xs = edges(vertical,imageWidth,clean.map { it.x })
        val ys = edges(horizontal,imageHeight,clean.map { it.y })
        if (xs.size in 2..MAX_COLS + 1 && ys.size in 2..MAX_ROWS + 1) {
            val inside = clean.count { it.x >= xs.first() && it.x < xs.last() && it.y >= ys.first() && it.y < ys.last() }
            if (inside == clean.size) {
                val rows = MutableList(ys.size - 1) { MutableList(xs.size - 1) { mutableListOf<Word>() } }
                for (word in clean) {
                    val r = interval(ys, word.y)
                    val c = interval(xs, word.x)
                    if (r >= 0 && c >= 0) rows[r][c].add(word)
                }
                val height = median(clean.map { it.height })
                val values = rows.map { row -> row.map { contents ->
                    groupRows(contents, height).joinToString("\n") { line -> line.sortedBy { it.left }.joinToString(" ") { it.text } }
                } }
                return TableResult(values, true)
            }
        }
        if (clean.isEmpty()) return TableResult(emptyList(), false)
        val height = median(clean.map { it.height })
        val rows = groupRows(clean, height).take(MAX_ROWS)
        val segments = rows.map { group ->
            val merged = mutableListOf<Word>()
            for (word in group.sortedBy { it.left }) {
                val last = merged.lastOrNull()
                if (last != null && word.left - last.right < height * .7) {
                    merged[merged.lastIndex] = Word(last.text + " " + word.text, last.left, min(last.top, word.top), max(last.right, word.right), max(last.bottom, word.bottom))
                } else merged.add(word)
            }
            merged
        }
        // Use horizontal anchors repeatedly seen across visual rows. Retain a
        // one-off anchor only when no existing column is close to that segment.
        val anchors = mutableListOf<MutableList<Double>>()
        val tol = max(8.0, height * 1.2)
        for (segment in segments.flatten().sortedBy { it.left }) {
            val x = segment.left.toDouble()
            val cluster = anchors.minByOrNull { abs(it.average() - x) }
            if (cluster != null && abs(cluster.average() - x) <= tol) cluster.add(x)
            else anchors.add(mutableListOf(x))
        }
        val longestRow = segments.maxOf { it.size }
        val repeated = anchors.filter { it.size >= 2 }.toMutableList()
        if (repeated.size < longestRow) {
            for (a in anchors.sortedByDescending { it.size }) {
                if (a !in repeated) repeated.add(a)
                if (repeated.size >= longestRow) break
            }
        }
        val starts = repeated.map { it.average() }.sorted().take(MAX_COLS)
        val values = segments.map { row ->
            val cells = MutableList(max(1, starts.size)) { "" }
            for (segment in row) {
                val c = starts.indices.minByOrNull { abs(starts[it] - segment.left) } ?: 0
                cells[c] = listOf(cells[c], segment.text).filter { it.isNotBlank() }.joinToString(" ")
            }
            cells.toList()
        }
        return TableResult(values, false)
    }

    private fun interval(lines: List<Int>, coordinate: Double): Int {
        for (i in 0 until lines.lastIndex) {
            if (coordinate >= lines[i] && coordinate < lines[i + 1]) return i
        }
        return -1
    }

    private fun groupRows(words: List<Word>, height: Double): List<List<Word>> {
        val rows = mutableListOf<MutableList<Word>>()
        for (word in words.sortedBy { it.y }) {
            val row = rows.lastOrNull()
            if (row == null || abs(row.map { it.y }.average() - word.y) > max(5.0, height * .55)) {
                rows.add(mutableListOf(word))
            } else row.add(word)
        }
        return rows
    }
}
