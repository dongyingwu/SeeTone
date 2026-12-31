package com.seetone.app.data

/**
 * Natural (human) filename comparator so numeric runs are ordered numerically:
 * e.g. "p2.mp3" comes before "p10.mp3", "Track 1" < "Track 2" < "Track 10".
 * Handles arbitrarily long digit sequences without integer overflow.
 */
object NaturalNameComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length

        while (i < lenA && j < lenB) {
            val chA = a[i]
            val chB = b[j]
            val digitA = chA.isAsciiDigit()
            val digitB = chB.isAsciiDigit()

            if (digitA && digitB) {
                val startA = i
                val startB = j
                while (i < lenA && a[i].isAsciiDigit()) i++
                while (j < lenB && b[j].isAsciiDigit()) j++

                val numCmp = compareNumericChunks(a, startA, i, b, startB, j)
                if (numCmp != 0) return numCmp
            } else {
                val cmp = chA.lowercaseChar().compareTo(chB.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }

        val remainingCmp = (lenA - i).compareTo(lenB - j)
        if (remainingCmp != 0) return remainingCmp
        return a.compareTo(b)
    }

    private fun compareNumericChunks(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int
    ): Int {
        var sigA = startA
        while (sigA < endA && a[sigA] == '0') sigA++
        var sigB = startB
        while (sigB < endB && b[sigB] == '0') sigB++

        val sigLenA = endA - sigA
        val sigLenB = endB - sigB
        if (sigLenA != sigLenB) return sigLenA.compareTo(sigLenB)

        for (k in 0 until sigLenA) {
            val cmp = a[sigA + k].compareTo(b[sigB + k])
            if (cmp != 0) return cmp
        }

        // Tie-break equal numeric values (e.g. "01" vs "1") deterministically by raw length
        return (endA - startA).compareTo(endB - startB)
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
