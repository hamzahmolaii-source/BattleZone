package ir.hamzah.zirnevis

/** Gives each word of the accurate text a time, using the timed words of the fast model. */
object Align {
    private fun letters(s: String) = s.replace('ي', 'ی').replace('ك', 'ک').filter { it.isLetterOrDigit() }

    fun words(text: List<String>, timed: List<Word>, from: Float, to: Float): List<Word> {
        if (text.isEmpty()) return emptyList()
        // every letter of the timed words with its own start and end time
        val a = StringBuilder()
        val start = ArrayList<Float>()
        val end = ArrayList<Float>()
        for (w in timed) {
            val l = letters(w.text)
            l.forEachIndexed { i, c ->
                a.append(c)
                start.add(w.start + (w.end - w.start) * i / l.length)
                end.add(w.start + (w.end - w.start) * (i + 1) / l.length)
            }
        }
        val b = StringBuilder()
        val owner = ArrayList<Int>()
        text.forEachIndexed { k, w -> for (c in letters(w)) { b.append(c); owner.add(k) } }

        val first = arrayOfNulls<Float>(text.size)
        val last = arrayOfNulls<Float>(text.size)
        // edit distance between the two letter strings, then walk back over the best path
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1, d[i - 1][j] + 1, d[i][j - 1] + 1)
        }
        var i = a.length
        var j = b.length
        while (i > 0 && j > 0) {
            if (d[i][j] == d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1) {
                val k = owner[j - 1]
                first[k] = start[i - 1]
                if (last[k] == null) last[k] = end[i - 1]
                i--
                j--
            } else if (d[i][j] == d[i - 1][j] + 1) i-- else j--
        }

        // words that matched nothing share the gap between their neighbours
        val result = mutableListOf<Word>()
        var k = 0
        var time = from
        while (k < text.size) {
            val s = first[k]
            if (s != null) {
                val begin = maxOf(s, time)
                val stop = maxOf(last[k]!!, begin + 0.05f)
                result.add(Word(text[k], begin, stop))
                time = begin + 0.05f
                k++
            } else {
                var n = k
                while (n < text.size && first[n] == null) n++
                var begin = result.lastOrNull()?.end ?: from
                var stop = if (n < text.size) first[n]!! else to
                if (stop - begin < 0.15f * (n - k)) stop = begin + 0.15f * (n - k)
                val step = (stop - begin) / (n - k)
                while (k < n) {
                    result.add(Word(text[k], begin, begin + step))
                    time = begin + 0.05f
                    begin += step
                    k++
                }
            }
        }
        for (x in 0 until result.size - 1) result[x].end = minOf(result[x].end, result[x + 1].start)
        return result
    }
}
