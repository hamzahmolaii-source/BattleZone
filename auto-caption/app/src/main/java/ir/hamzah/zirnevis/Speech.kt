package ir.hamzah.zirnevis

/** Finding the spoken parts of the audio. */
object Speech {
    /** Splits the audio at pauses into pieces of at most 15 seconds. */
    fun split(audio: FloatArray): List<Pair<Int, Int>> {
        val frame = AudioDecoder.RATE * 30 / 1000
        val n = audio.size / frame
        if (n == 0) return emptyList()
        val level = FloatArray(n) { i ->
            var s = 0f
            for (j in i * frame until (i + 1) * frame) s += audio[j] * audio[j]
            kotlin.math.sqrt(s / frame)
        }
        val sorted = level.sortedArray()
        val threshold = minOf(maxOf(sorted[n / 10] * 3f, 0.004f), sorted[n * 95 / 100] * 0.4f)
        val spans = mutableListOf<IntArray>()
        for (i in 0 until n) {
            if (level[i] <= threshold) continue
            val last = spans.lastOrNull()
            if (last != null && i - last[1] <= 12) last[1] = i + 1 else spans.add(intArrayOf(i, i + 1))
        }
        val result = mutableListOf<Pair<Int, Int>>()
        for (span in spans) {
            if (span[1] - span[0] < 6) continue
            var from = maxOf(0, span[0] - 6)
            val to = minOf(n, span[1] + 8)
            while (to - from > 500) {
                var cut = from + 270
                for (i in from + 270 until from + 500) if (level[i] < level[cut]) cut = i
                result.add(from * frame to cut * frame)
                from = cut
            }
            result.add(from * frame to to * frame)
        }
        return result
    }

    /** One sentence or phrase per piece: cut at every pause, never longer than about 7 seconds. */
    fun phrases(audio: FloatArray): List<Pair<Int, Int>> {
        val frame = AudioDecoder.RATE * 30 / 1000
        val result = mutableListOf<Pair<Int, Int>>()
        for ((from, to) in split(audio)) {
            var a = from
            while (to - a > 233 * frame) {
                // the quietest moment between the third and the seventh second
                var cut = a + 100 * frame
                var quietest = Float.MAX_VALUE
                var i = cut
                while (i < a + 233 * frame) {
                    var e = 0f
                    for (j in i until i + frame * 4) e += audio[j] * audio[j]
                    if (e < quietest) { quietest = e; cut = i + frame * 2 }
                    i += frame
                }
                result.add(a to cut)
                a = cut
            }
            result.add(a to to)
        }
        return result
    }

    /** Spoken parts joined into blocks of up to [seconds]. */
    fun blocks(audio: FloatArray, seconds: Int): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        for ((from, to) in split(audio)) {
            val last = result.lastOrNull()
            if (last != null && to - last.first <= seconds * AudioDecoder.RATE && from - last.second < 2 * AudioDecoder.RATE) {
                result[result.size - 1] = last.first to to
            } else result.add(from to to)
        }
        return result
    }

    /** Word times for a text without timing: every word gets a share according to its length. */
    fun spread(text: List<String>, from: Float, to: Float): List<Word> {
        val total = text.sumOf { it.length + 1 }.toFloat()
        var t = from
        return text.map { w ->
            val d = (to - from) * (w.length + 1) / total
            Word(w, t, t + d).also { t += d }
        }
    }
}
