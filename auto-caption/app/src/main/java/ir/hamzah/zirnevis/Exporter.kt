package ir.hamzah.zirnevis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File

/** Burns the captions into a copy of the video. Must be started on the main thread. */
class Exporter(private val context: Context, private val painter: CaptionPainter) {
    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())

    private class Overlay(val captions: List<Caption>, val painter: CaptionPainter) : BitmapOverlay() {
        private var width = 2
        private var height = 2
        private var shown: Any? = null
        private var bitmap: Bitmap? = null

        override fun configure(videoSize: Size) {
            super.configure(videoSize)
            width = videoSize.width
            height = videoSize.height
            bitmap = null
        }

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val time = presentationTimeUs / 1_000_000f
            val caption = Captions.at(captions, time)
            val key: Any = if (caption == null) "" else caption.text to (caption.start to painter.state(caption, time))
            var b = bitmap
            if (b != null && key == shown) return b
            if (b == null) b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            b!!.eraseColor(Color.TRANSPARENT)
            if (caption != null) painter.draw(Canvas(b), caption, time, width.toFloat(), height.toFloat())
            shown = key
            bitmap = b
            return b
        }
    }

    fun start(source: Uri, captions: List<Caption>, output: File, progress: (Int) -> Unit, done: (Exception?) -> Unit) {
        val overlay = Overlay(captions.map { it.copy() }.filter { it.text.isNotBlank() }, painter)
        val video: List<Effect> = listOf(OverlayEffect(ImmutableList.of<TextureOverlay>(overlay)))
        val item = EditedMediaItem.Builder(MediaItem.fromUri(source))
            .setEffects(Effects(emptyList(), video)).build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(item).build())
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val t = Transformer.Builder(context).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                transformer = null
                done(null)
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                transformer = null
                done(exportException)
            }
        }).build()
        transformer = t
        t.start(composition, output.absolutePath)
        val holder = ProgressHolder()
        handler.post(object : Runnable {
            override fun run() {
                if (transformer !== t) return
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress)
                handler.postDelayed(this, 300)
            }
        })
    }

    fun cancel() {
        transformer?.cancel()
        transformer = null
    }
}
