package ir.hamzah.zirnevis

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Canvas
import android.widget.HorizontalScrollView
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var painter: CaptionPainter
    private lateinit var player: ExoPlayer
    private lateinit var preview: View
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var pick: Button
    private lateinit var export: Button
    private lateinit var srt: Button
    private var source: Uri? = null
    private var words: List<Word> = emptyList()
    private var captions = mutableListOf<Caption>()
    private var maxWords = 4
    private var accurate = true
    private lateinit var styles: LinearLayout
    private var busy = false

    private val ticker = object : Runnable {
        override fun run() {
            preview.invalidate()
            main.postDelayed(this, 40)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun button(label: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(12).toFloat() }
        setOnClickListener { action() }
    }

    /** A button that steps through its choices on every tap. */
    private fun choice(title: String, items: List<String>, initial: Int, changed: (Int) -> Unit): Button {
        var index = initial.coerceIn(0, items.size - 1)
        fun label() = title + "\n" + items[index]
        val b = button(label(), Color.rgb(44, 44, 60)) {}
        b.textSize = 13f
        b.setPadding(0, 0, 0, 0)
        b.setOnClickListener {
            if (!busy) {
                index = (index + 1) % items.size
                b.text = label()
                changed(index)
            }
        }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        painter = CaptionPainter(this)
        val prefs = getSharedPreferences("style", MODE_PRIVATE)
        painter.style = prefs.getInt("style2", 1).coerceIn(0, STYLES.size - 1)
        painter.font = prefs.getInt("font", 0).coerceIn(0, 1)
        painter.size = prefs.getInt("size", 1)
        painter.position = prefs.getInt("position", 0)
        maxWords = prefs.getInt("words", 4)
        accurate = prefs.getBoolean("accurate", true) && android.os.Process.is64Bit()
        player = ExoPlayer.Builder(this).build()
        player.repeatMode = Player.REPEAT_MODE_ONE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.rgb(18, 18, 24))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            fitsSystemWindows = true
        }
        val video = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val playerView = PlayerView(this)
        playerView.player = player
        playerView.controllerAutoShow = false
        playerView.setShowPreviousButton(false)
        playerView.setShowNextButton(false)
        video.addView(playerView)
        preview = object : View(this) {
            override fun onDraw(canvas: Canvas) {
                val size = player.videoSize
                if (size.width == 0 || size.height == 0) return
                val vw = size.width * size.pixelWidthHeightRatio
                val scale = minOf(width / vw, height.toFloat() / size.height)
                val w = vw * scale
                val h = size.height * scale
                val time = player.currentPosition / 1000f
                val caption = Captions.at(captions, time) ?: return
                canvas.translate((width - w) / 2, (height - h) / 2)
                painter.draw(canvas, caption, time, w, h)
            }
        }
        video.addView(preview)
        root.addView(video, LinearLayout.LayoutParams(-1, 0, 1.2f))

        pick = button("انتخاب ویدیو", Color.rgb(108, 77, 246)) { choose() }
        val top = LinearLayout(this).apply { isBaselineAligned = false }
        top.addView(pick, LinearLayout.LayoutParams(0, dp(56), 2f))
        val engines = if (android.os.Process.is64Bit()) listOf("دقیق (کند)", "سریع") else listOf("سریع")
        val mode = choice("تشخیص گفتار", engines, if (accurate) 0 else engines.size - 1) {
            if (engines.size == 1) {
                Toast.makeText(this, "حالت دقیق روی گوشی ۳۲ بیتی کار نمی‌کند", Toast.LENGTH_LONG).show()
                return@choice
            }
            accurate = it == 0
            prefs.edit().putBoolean("accurate", accurate).apply()
        }
        top.addView(mode, LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginStart = dp(8) })
        root.addView(top, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        fun save(key: String, value: Int) = prefs.edit().putInt(key, value).apply()
        styles = LinearLayout(this)
        STYLES.forEachIndexed { i, s ->
            val chip = object : View(this) {
                override fun onDraw(canvas: Canvas) {
                    val back = Paint(Paint.ANTI_ALIAS_FLAG)
                    back.color = if (i == painter.style) Color.rgb(108, 77, 246) else Color.rgb(44, 44, 60)
                    canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), dp(12).toFloat(), dp(12).toFloat(), back)
                    back.color = Color.rgb(90, 100, 120)
                    canvas.drawRoundRect(RectF(dp(3).toFloat(), dp(3).toFloat(), width - dp(3f), height - dp(3f)), dp(10).toFloat(), dp(10).toFloat(), back)
                    val words = s.name.split(' ')
                    val active = if (s.mode == Word2.COLOR || s.mode == Word2.BOX) words.size - 1 else -1
                    painter.render(canvas, s, words, active, dp(17).toFloat(), width / 2f, height / 2f, width - dp(8), 1f)
                }
            }
            chip.contentDescription = s.name
            chip.setOnClickListener {
                if (busy) return@setOnClickListener
                painter.style = i
                save("style2", i)
                refreshStyles()
                // show the chosen style on the video right away
                if (!player.isPlaying) {
                    val c = Captions.at(captions, player.currentPosition / 1000f) ?: captions.firstOrNull()
                    if (c != null) { player.seekTo((c.start * 1000).toLong()); player.play() }
                }
            }
            styles.addView(chip, LinearLayout.LayoutParams(dp(112), dp(56)).apply { marginEnd = dp(6) })
        }
        val strip = HorizontalScrollView(this)
        strip.addView(styles)
        root.addView(strip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val options = LinearLayout(this).apply { isBaselineAligned = false }
        fun cell() = LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginStart = dp(3); marginEnd = dp(3) }
        options.addView(choice("فونت", listOf("وزیر", "لاله‌زار"), painter.font) { painter.font = it; save("font", it); refreshStyles() }, cell())
        options.addView(choice("اندازه", listOf("ریز", "متوسط", "درشت"), painter.size) { painter.size = it; save("size", it) }, cell())
        options.addView(choice("جای متن", listOf("پایین", "وسط", "بالا"), painter.position) { painter.position = it; save("position", it) }, cell())
        val counts = listOf(2, 4, 6, 9)
        options.addView(choice("هر سطر", counts.map { "$it کلمه" }, counts.indexOf(maxWords)) {
            maxWords = counts[it]
            save("words", maxWords)
            if (words.isNotEmpty()) { captions = Captions.group(words, maxWords); showCaptions() }
        }, cell())
        root.addView(options, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        status = TextView(this).apply {
            text = "یک ویدیو با صدای فارسی انتخاب کنید"
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        root.addView(status)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        root.addView(bar)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this)
        export = button("ذخیره ویدیو با زیرنویس", Color.rgb(22, 163, 74)) { exportVideo() }
        srt = button("فایل SRT", Color.rgb(70, 70, 90)) { shareSrt() }
        bottom.addView(export, LinearLayout.LayoutParams(0, dp(52), 2f))
        bottom.addView(srt, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(8) })
        root.addView(bottom)
        setContentView(root)
        ready()
        main.post(ticker)

        if (BuildConfig.CI_TEST) {
            painter.style = 2
            styleSheet()
            val file = File(cacheDir, "test.mp4")
            assets.open("test.mp4").use { input -> file.outputStream().use { input.copyTo(it) } }
            load(Uri.fromFile(file))
        } else if (intent?.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { load(it) }
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun refreshStyles() {
        for (i in 0 until styles.childCount) styles.getChildAt(i).invalidate()
    }

    /** CI only: one picture showing every style, to check the rendering by eye. */
    private fun styleSheet() {
        val sheet = Bitmap.createBitmap(1080, (STYLES.size + 1) / 2 * 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(90, 100, 120))
        val chosen = painter.font
        STYLES.forEachIndexed { i, s ->
            val x = if (i % 2 == 0) 270f else 810f
            val y = i / 2 * 200f
            val words = listOf("سلام", "دوستان", "خوبی")
            painter.font = if (i % 4 == 3) 1 else 0
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 30f; textAlign = Paint.Align.CENTER }
            canvas.drawText(s.name, x, y + 40f, label)
            painter.render(canvas, s, if (s.mode == Word2.SINGLE) listOf(words[1]) else words,
                if (s.mode == Word2.NONE || s.mode == Word2.SINGLE) -1 else 1, 62f, x, y + 120f, 520, 1f)
        }
        painter.font = chosen
        File(filesDir, "styles.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun ready() {
        pick.isEnabled = !busy
        export.isEnabled = !busy && captions.isNotEmpty()
        srt.isEnabled = !busy && captions.isNotEmpty()
        for (b in listOf(pick, export, srt)) b.alpha = if (b.isEnabled) 1f else 0.4f
    }

    private fun working(value: Boolean) {
        busy = value
        bar.visibility = if (value) View.VISIBLE else View.GONE
        bar.progress = 0
        if (value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ready()
    }

    private fun choose() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE)
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1 && resultCode == RESULT_OK) data?.data?.let { load(it) }
    }

    private fun load(uri: Uri) {
        if (busy) return
        if (accurate && !ModelStore.ready(this) && !BuildConfig.CI_TEST) {
            AlertDialog.Builder(this)
                .setTitle("مدل دقیق")
                .setMessage("برای تشخیص دقیق، یک بار باید حدود ${ModelStore.megabytes} مگابایت دانلود شود. اگر قطع شد از همان‌جا ادامه می‌دهد. اکنون دانلود شود؟")
                .setPositiveButton("دانلود") { _, _ -> process(uri, true) }
                .setNegativeButton("فعلاً حالت سریع") { _, _ -> process(uri, false) }
                .show()
        } else process(uri, accurate)
    }

    private fun process(uri: Uri, best: Boolean) {
        source = uri
        words = emptyList()
        captions = mutableListOf()
        list.removeAllViews()
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.pause()
        working(true)
        thread {
            try {
                fun show(label: String, p: Int) = main.post { status.text = "$label $p٪"; bar.progress = p }
                if (best && !ModelStore.ready(this)) {
                    ModelStore.download(this) { p, text -> main.post { status.text = text; bar.progress = p } }
                    Log.i("CAPTEST", "model downloaded " + ModelStore.file(this).length())
                }
                val audio = AudioDecoder.decode(this, uri) { show("خواندن صدا", it) }
                val result = if (best) accurateWords(audio) else {
                    main.post { status.text = "آماده‌سازی تشخیص گفتار…" }
                    val t = Transcriber(assets)
                    try { t.words(audio) { show("تشخیص گفتار", it) } } finally { t.release() }
                }
                main.post {
                    words = result
                    captions = Captions.group(result, maxWords)
                    working(false)
                    showCaptions()
                    status.text = if (captions.isEmpty()) "گفتاری پیدا نشد" else "متن‌ها را بررسی و در صورت نیاز اصلاح کنید"
                    player.play()
                    if (BuildConfig.CI_TEST) {
                        Log.i("CAPTEST", "words=" + result.size)
                        for (c in captions) Log.i("CAPTEST", "${c.start} ${c.end} ${c.text}")
                        main.postDelayed({ Log.i("CAPTEST", "READY"); exportVideo() }, 8000)
                    }
                }
            } catch (e: Throwable) {
                Log.e("CAPTEST", "ERROR", e)
                main.post { working(false); status.text = "خطا: " + e.message }
            }
        }
    }

    /** Text from the Persian Whisper model, word times from the fast model. */
    private fun accurateWords(audio: FloatArray): List<Word> {
        main.post { status.text = "زمان‌بندی کلمه‌ها…" }
        val fast = Transcriber(assets)
        val blocks: List<Pair<Int, Int>>
        val timed: List<List<Word>>
        try {
            blocks = fast.blocks(audio)
            timed = blocks.mapIndexed { i, b ->
                main.post { bar.progress = (i + 1) * 100 / blocks.size }
                fast.timed(audio, b)
            }
        } finally {
            fast.release()
        }
        main.post { status.text = "آماده‌سازی مدل دقیق…"; bar.progress = 0 }
        val handle = Whisper.load(ModelStore.file(this).path, applicationInfo.nativeLibraryDir)
        if (handle == 0L) throw IllegalStateException("مدل باز نشد؛ شاید حافظه گوشی کم است. حالت سریع را امتحان کنید")
        try {
            val result = mutableListOf<Word>()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            blocks.forEachIndexed { i, b ->
                // blocks where the fast model heard nothing are music or noise
                if (timed[i].isEmpty()) return@forEachIndexed
                main.post { status.text = "تشخیص دقیق: بخش ${i + 1} از ${blocks.size}. برنامه را باز نگه دارید"; bar.progress = i * 100 / blocks.size }
                val began = System.currentTimeMillis()
                val bytes = Whisper.transcribe(handle, audio.copyOfRange(b.first, b.second), threads)
                    ?: throw IllegalStateException("تشخیص گفتار ناموفق بود")
                val text = String(bytes, Charsets.UTF_8)
                Log.i("CAPTEST", "block ${i + 1} took ${(System.currentTimeMillis() - began) / 1000}s: $text")
                result.addAll(Align.words(text.split(' ', '\n').filter { it.isNotBlank() }, timed[i],
                    b.first.toFloat() / AudioDecoder.RATE, b.second.toFloat() / AudioDecoder.RATE))
            }
            return result
        } finally {
            Whisper.free(handle)
        }
    }

    private fun showCaptions() {
        list.removeAllViews()
        for (c in captions) {
            val row = LinearLayout(this)
            row.gravity = Gravity.CENTER_VERTICAL
            val time = TextView(this).apply {
                val s = c.start.toInt()
                text = String.format("%d:%02d ▶", s / 60, s % 60)
                setTextColor(Color.rgb(160, 140, 255))
                setPadding(dp(4), dp(10), dp(8), dp(10))
                setOnClickListener { player.seekTo((c.start * 1000).toLong() + 20); player.play() }
            }
            val edit = EditText(this).apply {
                setText(c.text)
                setTextColor(Color.WHITE)
                textSize = 16f
                setOnFocusChangeListener { _, focus -> if (focus) { player.pause(); player.seekTo((c.start * 1000).toLong() + 20) } }
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { c.text = s.toString() }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                })
            }
            row.addView(time)
            row.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            list.addView(row)
        }
        ready()
    }

    private fun exportVideo() {
        val uri = source ?: return
        player.pause()
        working(true)
        status.text = "ساخت ویدیو… برنامه را نبندید"
        val name = "zirnevis_" + System.currentTimeMillis() + ".mp4"
        val temp = File(cacheDir, name)
        try {
            Exporter(this, painter).start(uri, captions, temp, { bar.progress = it; status.text = "ساخت ویدیو $it٪" }) { error ->
                if (error != null) {
                    Log.e("CAPTEST", "ERROR", error)
                    working(false)
                    status.text = "ساخت ویدیو ناموفق بود: " + error.message
                } else thread {
                    try {
                        if (BuildConfig.CI_TEST) temp.copyTo(File(filesDir, "out.mp4"), true)
                        val saved = save(temp, name)
                        main.post {
                            working(false)
                            status.text = "ذخیره شد (پوشه Movies/Zirnevis)"
                            if (BuildConfig.CI_TEST) Log.i("CAPTEST", "DONE " + File(filesDir, "out.mp4").length())
                            else share(saved, "video/mp4")
                        }
                    } catch (e: Exception) {
                        Log.e("CAPTEST", "ERROR", e)
                        main.post { working(false); status.text = "ذخیره نشد: " + e.message }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("CAPTEST", "ERROR", e)
            working(false)
            status.text = "خطا: " + e.message
        }
    }

    private fun save(file: File, name: String): Uri {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Zirnevis")
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
            contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            file.delete()
            return uri
        }
        val target = File(getExternalFilesDir(null), name)
        file.copyTo(target, true)
        file.delete()
        return FileProvider.getUriForFile(this, "$packageName.files", target)
    }

    private fun share(uri: Uri, type: String) {
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "ارسال"))
    }

    private fun shareSrt() {
        try {
            val file = File(cacheDir, "zirnevis.srt")
            file.writeText(Captions.srt(captions))
            share(FileProvider.getUriForFile(this, "$packageName.files", file), "application/x-subrip")
        } catch (e: Exception) {
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onPause() {
        super.onPause()
        player.pause()
    }

    override fun onDestroy() {
        main.removeCallbacks(ticker)
        player.release()
        super.onDestroy()
    }
}
