package ir.hamzah.zirnevis

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The large model is downloaded once; an interrupted download continues where it stopped. */
object ModelStore {
    val megabytes get() = BuildConfig.MODEL_SIZE / 1_000_000

    fun file(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, "whisper-fa.bin")

    fun ready(context: Context) = file(context).length() == BuildConfig.MODEL_SIZE

    fun download(context: Context, progress: (Int, String) -> Unit) {
        val target = file(context)
        val part = File(target.path + ".part")
        val total = BuildConfig.MODEL_SIZE
        if (part.length() > total) part.delete()
        var failures = 0
        while (part.length() < total) {
            val before = part.length()
            try {
                if ((part.parentFile!!.usableSpace) < total - before + 100_000_000) throw NoSpace()
                val connection = URL(BuildConfig.MODEL_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 30000
                connection.readTimeout = 30000
                if (before > 0) connection.setRequestProperty("Range", "bytes=$before-")
                try {
                    val code = connection.responseCode
                    if (code != 200 && code != 206) throw java.io.IOException("HTTP $code")
                    FileOutputStream(part, code == 206).use { out ->
                        var done = if (code == 206) before else 0L
                        var shown = -1L
                        val buffer = ByteArray(1 shl 16)
                        connection.inputStream.use { input ->
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                done += n
                                if (done / 1_000_000 != shown) {
                                    shown = done / 1_000_000
                                    progress((done * 100 / total).toInt(), "دانلود مدل: $shown از $megabytes مگابایت")
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                failures = 0
            } catch (e: NoSpace) {
                throw IllegalStateException("فضای خالی گوشی کافی نیست")
            } catch (e: Exception) {
                Log.w("CAPTEST", "download: $e")
                failures = if (part.length() > before) 0 else failures + 1
                if (failures >= 20) throw IllegalStateException("دانلود قطع شد. دوباره تلاش کنید؛ از همان‌جا ادامه می‌دهد")
                progress((part.length() * 100 / total).toInt(), "اتصال قطع شد، تلاش دوباره…")
                Thread.sleep(3000)
            }
        }
        progress(100, "بررسی فایل…")
        if (!sha256(part).equals(BuildConfig.MODEL_SHA256, true)) {
            part.delete()
            throw IllegalStateException("فایل مدل خراب دانلود شد. دوباره تلاش کنید")
        }
        if (!part.renameTo(target)) throw IllegalStateException("ذخیره مدل ناموفق بود")
    }

    private class NoSpace : Exception()

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { f ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = f.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
