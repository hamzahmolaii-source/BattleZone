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
    private val main = Handler(Looper.getMainLooper())

    /** Google's own service if it is installed, whatever the phone uses by default. */
    private fun google(): ComponentName? {
        val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        val wanted = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts")
        for (name in wanted) {
            val s = services.firstOrNull { it.serviceInfo.packageName == name } ?: continue
            return ComponentName(s.serviceInfo.packageName, s.serviceInfo.name)
        }
        return null
    }

    /** Must be called from a background thread. */
    fun transcribe(samples: FloatArray): String {
        val pipe = ParcelFileDescriptor.createPipe()
        val done = CountDownLatch(1)
        val parts = mutableListOf<String>()
        var partial = ""
        var error = 0
        var recognizer: SpeechRecognizer? = null

        fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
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
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioDecoder.RATE)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)

        main.post {
            try {
                val component = google()
                val r = if (component != null) SpeechRecognizer.createSpeechRecognizer(context, component)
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
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(data.array()) }
            } catch (e: Exception) {
                Log.w("CAPTEST", "audio pipe: $e")
            }
        }

        val finished = done.await(20L + samples.size / AudioDecoder.RATE * 2, TimeUnit.SECONDS)
        main.post { recognizer?.destroy() }
        try { pipe[0].close() } catch (e: Exception) {}
        writer.interrupt()

        if (parts.isEmpty() && partial.isNotEmpty()) parts.add(partial)
        if (parts.isEmpty()) {
            when {
                !finished -> throw IllegalStateException("سرویس گوگل جواب نداد. اینترنت را بررسی کنید")
                error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> return ""
                error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    throw IllegalStateException("به برنامه «گوگل» اجازه میکروفون بدهید و دوباره امتحان کنید")
                error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    throw IllegalStateException("سرویس تشخیص این گوشی فارسی را برای ویدیو قبول نمی‌کند (کد $error)")
                error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || error == SpeechRecognizer.ERROR_SERVER ->
                    throw IllegalStateException("به گوگل وصل نشد (کد $error). اینترنت یا فیلترشکن را بررسی کنید")
                error != 0 -> throw IllegalStateException("تشخیص گوگل ناموفق بود (کد $error)")
            }
        }
        return parts.joinToString(" ")
    }

    companion object {
        fun available(context: Context) = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(context)
    }
}
