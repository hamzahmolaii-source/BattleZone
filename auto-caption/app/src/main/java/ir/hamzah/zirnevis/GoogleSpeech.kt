package ir.hamzah.zirnevis

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Free recognition by the speech service of the phone (the one behind Google voice typing),
 * fed with the audio of the video instead of the microphone. Needs Android 13 or newer.
 */
@RequiresApi(33)
class GoogleSpeech(private val context: Context) {
    /** Words the speaker often says. */
    var hints: List<String> = emptyList()

    private val main = Handler(Looper.getMainLooper())

    /** One way of asking: which service, which language tag, long session or a single answer. */
    private data class Way(val name: String, val service: ComponentName?, val language: String, val segmented: Boolean)

    private class Answer(val text: String, val error: Int, val finished: Boolean)

    /** Every speech service on the phone, Google's first, then the phone's default. */
    private fun ways(): List<Way> {
        val found = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        val order = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts", "com.google.android.as")
        val services = listOf<Pair<String, ComponentName?>>() +
            found.sortedBy { c -> order.indexOf(c.packageName).let { if (it < 0) order.size else it } }
                .map { it.packageName.substringAfterLast('.') to it } +
            ("default" to null)
        return services.flatMap { (name, c) ->
            listOf(Way(name, c, "fa-IR", true), Way(name, c, "fa-IR", false), Way(name, c, "fa", false))
        }
    }

    /** Must be called from a background thread. */
    fun transcribe(samples: FloatArray): String {
        val loud = louder(samples)
        working?.let { way ->
            var answer = listen(loud, way)
            var tries = 1
            // the service fails now and then: ask again before giving up on this piece
            while (answer.text.isEmpty() && tries < 3 && answer.error != 0 &&
                answer.error != SpeechRecognizer.ERROR_NO_MATCH && answer.error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                Thread.sleep(700)
                answer = listen(loud, way)
                tries++
            }
            // one lost piece must not throw away the rest of the video
            return answer.text
        }
        val codes = LinkedHashMap<String, MutableList<Int>>()
        var silent = false
        for (way in ways()) {
            val answer = listen(loud, way)
            Log.i("CAPTEST", "google ${way.name} ${way.language} ${way.segmented}: ${answer.error} ${answer.text}")
            if (answer.text.isNotEmpty()) {
                working = way
                return answer.text
            }
            if (answer.error == SpeechRecognizer.ERROR_NO_MATCH || answer.error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) silent = true
            codes.getOrPut(way.name) { mutableListOf() }.add(if (answer.finished) answer.error else -2)
            // there is no connection or no permission: another way will not help
            if (answer.error == SpeechRecognizer.ERROR_NETWORK || answer.error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                answer.error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) return result(answer)
        }
        // some way listened and heard no words in this piece
        if (silent) return ""
        val report = codes.entries.joinToString(" | ") { it.key + " " + it.value.joinToString(",") }
        throw IllegalStateException("هیچ سرویس گوگلِ این گوشی صدای ویدیو را به فارسی نپذیرفت.\n$report")
    }

    /** Quiet recordings are turned up, and a short silence is put before the first word. */
    private fun louder(samples: FloatArray): FloatArray {
        var peak = 0f
        for (s in samples) peak = maxOf(peak, kotlin.math.abs(s))
        val gain = if (peak > 0.01f) minOf(0.9f / peak, 8f) else 1f
        val lead = AudioDecoder.RATE * 3 / 10
        return FloatArray(lead + samples.size) { if (it < lead) 0f else samples[it - lead] * gain }
    }

    private fun result(answer: Answer): String {
        val error = answer.error
        if (answer.text.isNotEmpty()) return answer.text
        if (!answer.finished) throw IllegalStateException("سرویس گوگل جواب نداد. اینترنت را بررسی کنید")
        return when (error) {
            0, SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ""
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                throw IllegalStateException("به برنامه «گوگل» اجازه میکروفون بدهید و دوباره امتحان کنید")
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                throw IllegalStateException("به گوگل وصل نشد (کد $error). اینترنت یا فیلترشکن را بررسی کنید")
            else -> throw IllegalStateException("تشخیص گوگل ناموفق بود (کد $error)")
        }
    }

    private fun listen(samples: FloatArray, way: Way): Answer {
        val pipe = ParcelFileDescriptor.createPipe()
        val done = CountDownLatch(1)
        val parts = mutableListOf<String>()
        var partial = ""
        var error = 0
        var recognizer: SpeechRecognizer? = null

        // of the guesses of the service, the one with most of the speaker's words
        fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.maxByOrNull { Vocab.score(it, hints) }?.trim() ?: ""
        fun add(b: Bundle?) {
            val text = best(b)
            if (text.isNotEmpty()) parts.add(text)
            partial = ""
        }

        val listener = object : RecognitionListener {
            override fun onResults(results: Bundle?) { add(results); done.countDown() }
            override fun onSegmentResults(segmentResults: Bundle) = add(segmentResults)
            override fun onEndOfSegmentedSession() = done.countDown()
            override fun onPartialResults(partialResults: Bundle?) { best(partialResults).let { if (it.isNotEmpty()) partial = it } }
            override fun onError(code: Int) { error = code; done.countDown() }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, way.language)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList((hints + Vocab.SPOKEN).distinct().take(500)))
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioDecoder.RATE)
        if (way.segmented) intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)

        main.post {
            try {
                val r = if (way.service != null) SpeechRecognizer.createSpeechRecognizer(context, way.service)
                    else SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = r
                r.setRecognitionListener(listener)
                r.startListening(intent)
            } catch (e: Exception) {
                Log.e("CAPTEST", "google speech", e)
                error = -1
                done.countDown()
            }
        }

        val writer = thread {
            try {
                // the audio, then a second of silence so the last word is finished
                val data = ByteBuffer.allocate((samples.size + AudioDecoder.RATE) * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (s in samples) data.putShort((s.coerceIn(-1f, 1f) * 32767).toInt().toShort())
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                    val bytes = data.array()
                    var at = 0
                    while (at < bytes.size) {
                        val n = minOf(3200, bytes.size - at)
                        out.write(bytes, at, n)
                        at += n
                        Thread.sleep(30)
                    }
                }
            } catch (e: Exception) {
                Log.w("CAPTEST", "audio pipe: $e")
            }
        }

        val finished = done.await(20L + samples.size / AudioDecoder.RATE * 2, TimeUnit.SECONDS)
        main.post { recognizer?.destroy() }
        try { pipe[0].close() } catch (e: Exception) {}
        writer.interrupt()

        if (parts.isEmpty() && partial.isNotEmpty()) parts.add(partial)
        // give the service a moment to let go before it is asked again
        Thread.sleep(300)
        return Answer(parts.joinToString(" "), error, finished)
    }

    private var working: Way? = null

    companion object {
        fun available(context: Context) = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(context)
    }
}
