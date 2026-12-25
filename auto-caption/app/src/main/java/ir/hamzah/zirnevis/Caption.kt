package ir.hamzah.zirnevis

data class Word(val text: String, val start: Float, var end: Float)

data class Caption(var start: Float, var end: Float, var text: String, val times: MutableList<Float> = mutableListOf()) {
    fun words(): List<String> = text.split(' ', '\n').filter { it.isNotBlank() }

    /** Start time of every word; estimated from word length once the text was edited. */
    fun wordStarts(): List<Float> {
        val list = words()
        if (list.size == times.size) return times
        val total = list.sumOf { it.length + 1 }.toFloat()
        var t = start
        return list.map { w -> t.also { t += (end - start) * (w.length + 1) / total } }
    }
}

object Captions {
    fun group(words: List<Word>, maxWords: Int): MutableList<Caption> {
        val result = mutableListOf<Caption>()
        var line = mutableListOf<Word>()
        fun flush() {
            if (line.isNotEmpty()) {
                result.add(Caption(line.first().start, line.last().end + 0.15f, line.joinToString(" ") { it.text },
                    line.map { it.start }.toMutableList()))
                line = mutableListOf()
            }
        }
        for (w in words) {
            if (line.isNotEmpty() && (line.size >= maxWords || w.start - line.last().end > 0.6f || w.end - line.first().start > 4f)) flush()
            line.add(w)
        }
        flush()
        // do not leave a single word alone when it belongs to the line before it
        var i = 1
        while (i < result.size) {
            val c = result[i]
            val p = result[i - 1]
            if (!c.text.contains(' ') && c.start - p.end < 0.3f) {
                p.end = c.end
                p.text += " " + c.text
                p.times.addAll(c.times)
                result.removeAt(i)
            } else i++
        }
        for (i in 0 until result.size - 1) result[i].end = minOf(result[i].end, result[i + 1].start)
        return result
    }

    fun at(list: List<Caption>, seconds: Float): Caption? =
        list.firstOrNull { seconds >= it.start && seconds < it.end && it.text.isNotBlank() }

    fun srt(list: List<Caption>): String {
        fun time(s: Float): String {
            val ms = (s * 1000).toLong()
            return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
        }
        return list.filter { it.text.isNotBlank() }.mapIndexed { i, c ->
            "${i + 1}\n${time(c.start)} --> ${time(c.end)}\n${c.text.trim()}\n"
        }.joinToString("\n")
    }
}
