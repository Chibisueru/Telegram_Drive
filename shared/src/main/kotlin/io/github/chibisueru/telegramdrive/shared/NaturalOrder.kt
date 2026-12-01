package io.github.chibisueru.telegramdrive.shared

/**
 * Sorts names the way people read them: upper and lower case together, and runs of digits by
 * their value, so 13, 14, 130 (and not 13, 130, 14).
 */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (isDigit(a[i]) && isDigit(b[j])) {
                // Compared as text of equal length, so numbers of any size work.
                var si = i
                while (si < a.length && a[si] == '0') si++
                var sj = j
                while (sj < b.length && b[sj] == '0') sj++
                var ei = si
                while (ei < a.length && isDigit(a[ei])) ei++
                var ej = sj
                while (ej < b.length && isDigit(b[ej])) ej++
                if (ei - si != ej - sj) return (ei - si).compareTo(ej - sj)
                while (si < ei) {
                    if (a[si] != b[sj]) return a[si].compareTo(b[sj])
                    si++; sj++
                }
                i = ei
                j = ej
            } else {
                val ca = fold(a[i])
                val cb = fold(b[j])
                if (ca != cb) return ca.compareTo(cb)
                i++; j++
            }
        }
        val rest = (a.length - i).compareTo(b.length - j)
        // The same but for case or leading zeros: still always in the same order.
        return if (rest != 0) rest else a.compareTo(b)
    }

    private fun isDigit(c: Char) = c in '0'..'9'
    private fun fold(c: Char) = c.uppercaseChar().lowercaseChar()
}
