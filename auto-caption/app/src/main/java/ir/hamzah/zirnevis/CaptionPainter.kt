package ir.hamzah.zirnevis

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan

private val YELLOW = Color.rgb(255, 216, 61)
private val GREEN = Color.rgb(57, 255, 106)
private val PINK = Color.rgb(255, 60, 160)
private val CYAN = Color.rgb(40, 210, 255)
private val PURPLE = Color.rgb(124, 77, 255)
private val RED = Color.rgb(235, 45, 60)

/** How the word being spoken is shown. */
enum class Word2 { NONE, COLOR, BOX, REVEAL, SINGLE }

data class Style(
    val name: String,
    val color: Int = Color.WHITE,
    val stroke: Int? = Color.BLACK,
    val strokeWidth: Float = 0.18f,
    val box: Int? = null,
    val glow: Int? = null,
    val shadow: Int? = null,
    val gradient: IntArray? = null,
    val mode: Word2 = Word2.NONE,
    val active: Int = YELLOW,
    val pop: Boolean = false,
)

val STYLES = listOf(
    Style("کلاسیک"),
    Style("ریلز زرد", mode = Word2.COLOR, pop = true),
    Style("کادر بنفش", mode = Word2.BOX, active = PURPLE, pop = true),
    Style("سبز انرژی", mode = Word2.COLOR, active = GREEN, strokeWidth = 0.24f, pop = true),
    Style("تک‌کلمه", color = YELLOW, mode = Word2.SINGLE, strokeWidth = 0.24f, pop = true),
    Style("دانه‌دانه", mode = Word2.REVEAL, active = CYAN),
    Style("زرد", color = YELLOW),
    Style("کادر مشکی", stroke = null, box = Color.argb(190, 0, 0, 0)),
    Style("کادر سفید", color = Color.BLACK, stroke = null, box = Color.WHITE, pop = true),
    Style("کادر زرد", color = Color.BLACK, stroke = null, box = YELLOW, pop = true),
    Style("کادر قرمز", stroke = null, box = RED, mode = Word2.COLOR),
    Style("نئون آبی", stroke = null, glow = CYAN),
    Style("نئون صورتی", stroke = null, glow = PINK, mode = Word2.COLOR, active = Color.rgb(255, 190, 225)),
    Style("غروب", stroke = Color.rgb(50, 10, 40), gradient = intArrayOf(YELLOW, PINK), pop = true),
    Style("دریا", stroke = Color.rgb(5, 25, 60), gradient = intArrayOf(Color.WHITE, CYAN)),
    Style("سه‌بعدی", stroke = Color.BLACK, strokeWidth = 0.1f, shadow = PINK, pop = true),
    Style("سینمایی", stroke = null, shadow = Color.argb(220, 0, 0, 0)),
)

/** Draws a caption the same way in the preview and in the exported video. */
class CaptionPainter(context: Context) {
    var style = 0
    var size = 1
    var position = 0
    var font = 0

    private fun load(context: Context, name: String): Typeface = try {
        Typeface.createFromAsset(context.assets, name)
    } catch (e: Exception) {
        Typeface.DEFAULT_BOLD
    }

    private val fonts = listOf(load(context, "font.ttf"), load(context, "lalezar.ttf"))

    /** Index of the word being spoken and how far the entrance animation is (0..1). */
    fun state(caption: Caption, time: Float): Pair<Int, Float> {
        val s = STYLES[style]
        var active = -1
        if (s.mode != Word2.NONE) {
            val starts = caption.wordStarts()
            active = maxOf(0, starts.indexOfLast { it <= time })
        }
        val from = if (s.mode == Word2.SINGLE && active >= 0) caption.wordStarts().getOrElse(active) { caption.start } else caption.start
        val pop = if (s.pop) (((time - from) / 0.16f).coerceIn(0f, 1f) * 5).toInt() / 5f else 1f
        return active to pop
    }

    fun draw(canvas: Canvas, caption: Caption, time: Float, width: Float, height: Float) {
        val (active, pop) = state(caption, time)
        val s = STYLES[style]
        var words = caption.words()
        if (words.isEmpty()) return
        var index = active.coerceAtMost(words.size - 1)
        if (s.mode == Word2.SINGLE && index >= 0) {
            words = listOf(words[index])
            index = -1
        }
        val textSize = minOf(width, height) * floatArrayOf(0.05f, 0.066f, 0.086f)[size] *
            (if (s.mode == Word2.SINGLE) 1.6f else 1f) * (if (font == 1) 1.12f else 1f)
        val centerY = when (position) {
            1 -> height / 2
            2 -> height * 0.17f
            else -> height * 0.77f
        }
        render(canvas, s, words, index, textSize, width / 2, centerY, (width * 0.88f).toInt(), 0.75f + 0.25f * pop)
    }

    fun render(canvas: Canvas, s: Style, words: List<String>, active: Int, textSize: Float,
               cx: Float, cy: Float, box: Int, scale: Float) {
        val text = words.joinToString(" ")
        var from = -1
        var to = -1
        if (active >= 0) {
            from = words.take(active).sumOf { it.length + 1 }
            to = from + words[active].length
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = fonts[font]
        paint.textSize = textSize
        paint.strokeJoin = Paint.Join.ROUND

        fun layout(content: CharSequence) = StaticLayout.Builder.obtain(content, 0, content.length, paint, box)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()

        // hidden words stay in the layout so the line does not jump around
        fun colored(normal: Int, spoken: Int): CharSequence {
            val span = SpannableString(text)
            if (from >= 0) {
                if (s.mode == Word2.COLOR || s.mode == Word2.REVEAL) {
                    span.setSpan(ForegroundColorSpan(spoken), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (s.mode == Word2.REVEAL && to < text.length) {
                    span.setSpan(ForegroundColorSpan(Color.TRANSPARENT), to, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            paint.color = normal
            return span
        }

        fun visible(): CharSequence = if (s.mode == Word2.REVEAL && from >= 0) text.substring(0, to) else text

        val base = layout(text)
        val h = base.height.toFloat()
        var widest = 0f
        for (i in 0 until base.lineCount) widest = maxOf(widest, base.getLineWidth(i))

        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        canvas.translate(cx - box / 2f, cy - h / 2)

        val back = Paint(Paint.ANTI_ALIAS_FLAG)
        val pad = textSize * 0.32f
        if (s.box != null) {
            back.color = s.box
            canvas.drawRoundRect(RectF((box - widest) / 2 - pad, -pad / 2, (box + widest) / 2 + pad, h + pad / 2), pad, pad, back)
        }
        if (s.mode == Word2.BOX && from >= 0) {
            val path = Path()
            val bounds = RectF()
            base.getSelectionPath(from, to, path)
            path.computeBounds(bounds, true)
            bounds.inset(-textSize * 0.16f, textSize * 0.02f)
            back.color = s.active
            canvas.drawRoundRect(bounds, pad * 0.8f, pad * 0.8f, back)
        }
        if (s.glow != null) {
            paint.maskFilter = BlurMaskFilter(textSize * 0.28f, BlurMaskFilter.Blur.NORMAL)
            paint.color = s.glow
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeWidth = textSize * 0.1f
            val halo = layout(visible())
            if (s.mode == Word2.REVEAL) base.draw(canvas, null, null, 0) else repeat(2) { halo.draw(canvas) }
            paint.maskFilter = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = textSize * 0.07f
            layout(colored(s.glow, s.glow)).draw(canvas)
        }
        if (s.shadow != null) {
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeWidth = textSize * 0.08f
            val soft = s.stroke == null
            if (soft) paint.maskFilter = BlurMaskFilter(textSize * 0.1f, BlurMaskFilter.Blur.NORMAL)
            val d = textSize * 0.09f
            canvas.save()
            canvas.translate(d, d)
            paint.color = s.shadow
            layout(text).draw(canvas)
            canvas.restore()
            paint.maskFilter = null
        }
        if (s.stroke != null) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = textSize * s.strokeWidth
            layout(colored(s.stroke, s.stroke)).draw(canvas)
        }
        paint.style = Paint.Style.FILL
        if (s.gradient != null) paint.shader = LinearGradient(0f, textSize * 0.25f, 0f, textSize * 1.25f, s.gradient, null, Shader.TileMode.MIRROR)
        layout(colored(s.color, s.active)).draw(canvas)
        paint.shader = null
        canvas.restore()
    }
}
