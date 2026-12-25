package ir.hamzah.zirnevis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** Draws a caption the same way in the preview and in the exported video. */
class CaptionPainter(context: Context) {
    var style = 0
    var size = 1
    var position = 0

    private val font: Typeface = try {
        Typeface.createFromAsset(context.assets, "font.ttf")
    } catch (e: Exception) {
        Typeface.DEFAULT_BOLD
    }

    fun draw(canvas: Canvas, text: String, width: Float, height: Float) {
        val base = minOf(width, height)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = font
        paint.textSize = base * floatArrayOf(0.048f, 0.062f, 0.08f)[size]
        val box = (width * 0.88f).toInt()
        fun layout() = StaticLayout.Builder.obtain(text, 0, text.length, paint, box)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()

        paint.color = if (style == 1) Color.rgb(255, 216, 61) else Color.WHITE
        var l = layout()
        val h = l.height.toFloat()
        val top = when (position) {
            1 -> (height - h) / 2
            2 -> height * 0.1f
            else -> height * 0.84f - h
        }
        canvas.save()
        canvas.translate((width - box) / 2, top)
        if (style == 2) {
            var widest = 0f
            for (i in 0 until l.lineCount) widest = maxOf(widest, l.getLineWidth(i))
            val pad = paint.textSize * 0.35f
            val back = Paint(Paint.ANTI_ALIAS_FLAG)
            back.color = Color.argb(185, 0, 0, 0)
            canvas.drawRoundRect(RectF((box - widest) / 2 - pad, -pad / 2, (box + widest) / 2 + pad, h + pad / 2), pad, pad, back)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = paint.textSize * 0.18f
            val color = paint.color
            paint.color = Color.BLACK
            layout().draw(canvas)
            paint.style = Paint.Style.FILL
            paint.color = color
            l = layout()
        }
        l.draw(canvas)
        canvas.restore()
    }
}
