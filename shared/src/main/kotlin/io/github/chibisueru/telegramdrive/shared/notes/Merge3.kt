package io.github.chibisueru.telegramdrive.shared.notes

/**
 * Line by line three-way merge: what changed from [base] to [mine] and from [base] to [theirs]
 * is put together when the changes are on different lines (or are the same change). Null when
 * both changed the same lines differently: a conflict for the user to settle.
 */
object Merge3 {
    fun merge(base: String, mine: String, theirs: String): String? {
        if (mine == theirs) return mine
        if (mine == base) return theirs
        if (theirs == base) return mine
        val b = base.split('\n'); val m = mine.split('\n'); val t = theirs.split('\n')
        val hm = hunks(b, m); val ht = hunks(b, t)
        val out = ArrayList<String>()
        var at = 0 // next base line to copy
        var i = 0; var j = 0
        while (i < hm.size || j < ht.size) {
            // The next change on either side, and every change on both sides that overlaps it.
            val first = listOfNotNull(hm.getOrNull(i), ht.getOrNull(j)).minWith(compareBy<Hunk> { it.from }.thenBy { it.to })
            var from = first.from; var to = first.to
            val mineHere = ArrayList<Hunk>(); val theirsHere = ArrayList<Hunk>()
            var grew = true
            while (grew) {
                grew = false
                while (i < hm.size && overlaps(hm[i], from, to)) { mineHere += hm[i]; from = minOf(from, hm[i].from); to = maxOf(to, hm[i].to); i++; grew = true }
                while (j < ht.size && overlaps(ht[j], from, to)) { theirsHere += ht[j]; from = minOf(from, ht[j].from); to = maxOf(to, ht[j].to); j++; grew = true }
            }
            while (at < from) out += b[at++]
            val a = apply(b, from, to, mineHere); val c = apply(b, from, to, theirsHere)
            when {
                mineHere.isEmpty() -> out += c
                theirsHere.isEmpty() -> out += a
                a == c -> out += a
                // Both only added lines, at the same place: both stay, this device's first.
                from == to -> { out += a; out += c }
                else -> return null
            }
            at = to
        }
        while (at < b.size) out += b[at++]
        return out.joinToString("\n")
    }

    /** Base lines [from] until [to] become [lines]. */
    private data class Hunk(val from: Int, val to: Int, val lines: List<String>)

    // Touching counts: two insertions at the same place, or a change right next to another, can't be told apart safely.
    private fun overlaps(h: Hunk, from: Int, to: Int) = h.from < to || h.from == from || (h.from == to && (h.from == h.to || from == to))

    private fun apply(b: List<String>, from: Int, to: Int, hs: List<Hunk>): List<String> {
        val out = ArrayList<String>(); var at = from
        for (h in hs) { while (at < h.from) out += b[at++]; out += h.lines; at = h.to }
        while (at < to) out += b[at++]
        return out
    }

    /** The changes from [a] to [b], as runs of replaced base lines. */
    private fun hunks(a: List<String>, b: List<String>): List<Hunk> {
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size; var endB = b.size
        while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) { endA--; endB-- }
        val n = endA - start; val m = endB - start
        if (n == 0 && m == 0) return emptyList()
        // Too long a middle to compare line by line: one change over all of it.
        if (n.toLong() * m > 4_000_000L) return listOf(Hunk(start, endA, b.subList(start, endB)))
        // Longest common subsequence of the middles.
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (x in n - 1 downTo 0) for (y in m - 1 downTo 0)
            lcs[x][y] = if (a[start + x] == b[start + y]) lcs[x + 1][y + 1] + 1 else maxOf(lcs[x + 1][y], lcs[x][y + 1])
        val out = ArrayList<Hunk>()
        var x = 0; var y = 0
        var hx = -1; var hy = -1
        fun close() { if (hx >= 0) { out += Hunk(start + hx, start + x, b.subList(start + hy, start + y)); hx = -1 } }
        while (x < n || y < m) {
            if (x < n && y < m && a[start + x] == b[start + y]) { close(); x++; y++ }
            else {
                if (hx < 0) { hx = x; hy = y }
                if (y < m && (x == n || lcs[x][y + 1] >= lcs[x + 1][y])) y++ else x++
            }
        }
        close()
        return out
    }
}
