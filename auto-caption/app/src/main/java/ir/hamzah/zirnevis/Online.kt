package ir.hamzah.zirnevis

import android.content.SharedPreferences
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Speech recognition by an online service with an OpenAI style "audio/transcriptions" API. */
class Online(prefs: SharedPreferences) {
    val url = (prefs.getString("url", null) ?: DEFAULT_URL).trim().trimEnd('/')
    val key = (prefs.getString("key", "") ?: "").trim()
    val model = (prefs.getString("model", null) ?: MODELS[0]).trim()

    companion object {
        val DEFAULT_URL = if (BuildConfig.CI_TEST) "http://127.0.0.1:8808/v1" else "https://api.avalai.ir/v1"
        val MODELS = listOf("gpt-4o-transcribe", "gpt-4o-mini-transcribe", "whisper-1")
    }

    fun transcribe(samples: FloatArray): String {
        var tries = 0
        while (true) {
            try {
                return send(samples)
            } catch (e: java.io.IOException) {
                if (++tries >= 3) throw IllegalStateException("به سرویس وصل نشد. اینترنت را بررسی کنید")
                Thread.sleep(2000)
            }
        }
    }

    private fun send(samples: FloatArray): String {
        val boundary = "zirnevis" + System.nanoTime()
        val body = ByteArrayOutputStream()
        fun field(name: String, value: String) =
            body.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
        field("model", model)
        field("language", "fa")
        field("response_format", "json")
        body.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n".toByteArray())
        body.write(wav(samples))
        body.write("\r\n--$boundary--\r\n".toByteArray())

        val connection = URL("$url/audio/transcriptions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            // never carry the key over to another address
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.setFixedLengthStreamingMode(body.size())
            connection.outputStream.use { body.writeTo(it) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 401 || code == 403) throw IllegalStateException("کلید سرویس پذیرفته نشد ($code). کلید را بررسی کنید")
            if (code == 402 || code == 429) throw IllegalStateException("اعتبار یا سقف مصرف سرویس تمام شده ($code)")
            if (code !in 200..299) throw IllegalStateException("خطای سرویس $code: " + text.take(160))
            return try {
                JSONObject(text).getString("text")
            } catch (e: Exception) {
                throw IllegalStateException("پاسخ سرویس قابل خواندن نبود: " + text.take(160))
            }
        } finally {
            connection.disconnect()
        }
    }

    /** 16 bit mono WAV. */
    private fun wav(samples: FloatArray): ByteArray {
        val data = samples.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(1).putInt(AudioDecoder.RATE).putInt(AudioDecoder.RATE * 2)
        b.putShort(2).putShort(16).put("data".toByteArray()).putInt(data)
        for (s in samples) b.putShort((s.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        return b.array()
    }
}
