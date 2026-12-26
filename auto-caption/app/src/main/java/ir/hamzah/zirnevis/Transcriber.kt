package ir.hamzah.zirnevis

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig

/** Persian speech recognition (Shenava Koochik model, fully offline). */
class Transcriber(assets: AssetManager) {
    private val recognizer = OfflineRecognizer(
        assetManager = assets,
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = "model/model.onnx"),
                tokens = "model/tokens.txt",
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4),
            )
        )
    )

    fun words(audio: FloatArray, progress: (Int) -> Unit): List<Word> {
        val result = mutableListOf<Word>()
        val parts = Speech.split(audio)
        parts.forEachIndexed { index, (from, to) ->
            result.addAll(recognize(audio.copyOfRange(from, to), from.toFloat() / AudioDecoder.RATE))
            progress((index + 1) * 100 / parts.size)
        }
        for (i in 0 until result.size - 1) result[i].end = minOf(result[i].end, result[i + 1].start)
        return result
    }

    /** Timed words of one block, recognised pause by pause. */
    fun timed(audio: FloatArray, block: Pair<Int, Int>): List<Word> {
        val piece = audio.copyOfRange(block.first, block.second)
        val offset = block.first.toFloat() / AudioDecoder.RATE
        return Speech.split(piece).ifEmpty { listOf(0 to piece.size) }.flatMap { (from, to) ->
            recognize(piece.copyOfRange(from, to), offset + from.toFloat() / AudioDecoder.RATE)
        }
    }

    private fun recognize(samples: FloatArray, offset: Float): List<Word> {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, AudioDecoder.RATE)
            recognizer.decode(stream)
            val r = recognizer.getResult(stream)
            val words = mutableListOf<Word>()
            var text = StringBuilder()
            var start = 0f
            var end = 0f
            fun flush() {
                if (text.isNotBlank()) words.add(Word(text.toString().trim(), offset + start, offset + end + 0.25f))
                text = StringBuilder()
            }
            if (r.tokens.isNotEmpty() && r.tokens.size == r.timestamps.size) {
                r.tokens.forEachIndexed { i, token ->
                    if (token.startsWith(" ") || token.startsWith("▁")) flush()
                    val piece = token.replace("▁", "").trim()
                    if (piece.isNotEmpty()) {
                        if (text.isEmpty()) start = r.timestamps[i]
                        text.append(piece)
                        end = r.timestamps[i]
                    }
                }
                flush()
            } else {
                // no timing information: spread the words over the segment
                val list = r.text.split(' ').filter { it.isNotBlank() }
                val total = list.sumOf { it.length + 1 }.toFloat()
                var t = 0f
                val length = samples.size.toFloat() / AudioDecoder.RATE
                for (w in list) {
                    val d = length * (w.length + 1) / total
                    words.add(Word(w, offset + t, offset + t + d))
                    t += d
                }
            }
            return words
        } finally {
            stream.release()
        }
    }

    fun release() = recognizer.release()
}
