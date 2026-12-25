package ir.hamzah.zirnevis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/** Decodes the first audio track of a video into 16 kHz mono float samples. */
object AudioDecoder {
    const val RATE = 16000

    private class Buffer {
        var data = FloatArray(RATE * 60)
        var size = 0
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(size * 3 / 2)
            data[size++] = v
        }
    }

    fun decode(context: Context, uri: Uri, progress: (Int) -> Unit): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalStateException("این ویدیو صدا ندارد")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()

            val out = Buffer()
            var sum = 0f
            var count = 0
            var phase = 0.0
            var first = true
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            var lastPercent = -1
            while (true) {
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(10000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = c.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    val b = c.getOutputBuffer(o)!!
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    b.order(ByteOrder.nativeOrder())
                    if (first && info.size > 0) {
                        // keep captions in sync when the audio track starts late
                        val pad = (info.presentationTimeUs.coerceAtLeast(0) * RATE / 1_000_000).toInt()
                        repeat(pad) { out.add(0f) }
                        first = false
                    }
                    val sampleBytes = if (isFloat) 4 else 2
                    val frames = info.size / (sampleBytes * channels)
                    val step = rate.toDouble() / RATE
                    repeat(frames) {
                        var v = 0f
                        for (ch in 0 until channels) v += if (isFloat) b.float else b.short / 32768f
                        sum += v / channels
                        count++
                        phase += 1.0
                        if (phase >= step) {
                            val s = sum / count
                            while (phase >= step) { out.add(s); phase -= step }
                            sum = 0f
                            count = 0
                        }
                    }
                    if (duration > 0) {
                        val p = (info.presentationTimeUs * 100 / duration).toInt().coerceIn(0, 100)
                        if (p != lastPercent) { lastPercent = p; progress(p) }
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return out.data.copyOf(out.size)
        } finally {
            codec?.release()
            extractor.release()
        }
    }
}
