package ir.hamzah.zirnevis

/** The words the owner of the app often says: hints for recognition and repair of near misses. */
object Vocab {
    val DEFAULT = """
من علاوه بر اینکه کتونی فروشم
خدمت گذارتون هم هستم
به حمایت های شما نیاز دارم
یه لایک فالو
هیچ هزینه ای برای شما نداره
با کیفیت و با زحمت وارد میکنم
باعث دلگرمی من
یه دنیا برام ارزش داره
دمت گرم
داخل براتون شارژ کردیم
کیفیت چرم کار از خود ویدیو مشخصه
روی کار جیر کار شده
با یه بند اضافه
سایز بندی ۳۷ تا ۴۵
برای دریافت قیمت همین پست رو سوپر دایرکت
بهش احترام بذارین
ما وقتی میگیم وارد کننده ایم
ادعا نمیکنیم نشونتون میدیم
این لنجی که باهاش جنسامونو میاریم
فاصلش به اون کلا نیم ساعته
بریم سراغ خود کار
بریم سراغ اصل کاری
یه فول تک مستر
دستمال و شناسنامه
بند داخل جلده
یه کار لوکس و لاکچری
تا رنگ بندی داره
برای دریافت رنگ بندی و قیمت
کافیه عدد رو ریپلای کن
این برند تو کتونیا
مثل لندکروز تو ماشیناست
هر که ببینه فکر میکنه لندکروز سواری
اول باکس کارو شما ببینین
باید هزار مرحله رو رد کنی
تا به خود مدل برسی
بریم برا خود مدل
هر کدوم تو یه شوزبک جداگونه است
به شدت با کیفیت و شاهانه پسند
براتون موجود کردیم
با این کیفیت چرم درجه یک
تا سه تا رنگ بندی
اینم از دومین رنگ
یه رنگ پرطرفداره
اینم از رنگ سومی
تمام سفید
با همه استایلاتون مچ میشه
جردن وان پاریس
لندکروز
شوزبک
لاکچری
لوکس
باکس
شناسنامه
شاهانه
پرطرفدار
استایل
درجه یک
برای استعلام قیمت و مشخصات همین پست رو بفرست دایرکت
برای دریافت قیمت عدد کامنت کن
برای دریافت قیمت و رنگبندی مشکی کامنت کن
برای دریافت قیمت و رنگبندی سفید کامنت کنید
برای دریافت قیمت مشکی کامنت کن
برای دریافت قیمت کامنت کن
برای سفارش دایرکت پیام بدید
همین پست رو بفرست دایرکت
ارسال به سراسر کشور
ارسال به تمام نقاط ایران
موجود در همه سایزها
ترکیب رنگ
لویی ویتون
سوپر مستر
مستر کوالیتی
ایر جردن
ایر فورس
نیو بالانس
بازار اطلس
کتونی قشم
یه کار
خوشگل
قشنگ
خاص
جذاب
شیک
تمیز
جردن
تراویس
شیکاگو
نایک
آدیداس
دیور
گوچی
بالنسیاگا
ایزی
دانک
کتونی
کفش
اسپرت
اورجینال
های‌کپی
سایزبندی
سایز
رنگبندی
رنگ
مشکی
سفید
قرمز
آبی
سبز
طوسی
کرمی
قهوه‌ای
صورتی
قیمت
تخفیف
حراج
موجوده
موجودی
سفارش
ارسال
رایگان
دایرکت
کامنت
استوری
فالو
لایک
پیج
استعلام
مشخصات
دریافت
کیفیت
درگهان
قشم
عدد
یک
دو
سه
چهار
پنج
شش
هفت
هشت
نه
ده
""".trim()

    private val COMMON = setOf("امسال", "دارید", "دارین", "داریم", "کنید", "کنین", "کنیم", "بدید", "بدین", "باشه", "باشید",
        "همین", "اینو", "اونو", "برای", "برام", "شده", "میشه", "هستن", "هستش", "کردم", "کردیم", "خوبه", "خیلی", "بازار", "کاری",
        "شما", "تمام", "تموم", "دیگه", "الان", "رنگی", "سلام", "نیست", "مشکل", "مسیر", "دستور", "کتاب")

    fun entries(text: String): List<String> =
        text.split('\n', '،', ',').map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.distinct()

    private fun norm(s: String) = s.replace('ي', 'ی').replace('ك', 'ک').filter { it.isLetterOrDigit() }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) next[j] = minOf(row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1, row[j] + 1, next[j - 1] + 1)
            row = next
        }
        return row[b.length]
    }

    /** The same word with another ending (کن / کنید): the speaker's own form is kept. */
    private fun ending(a: String, b: String) =
        a.isNotEmpty() && b.isNotEmpty() && (a.startsWith(b) || b.startsWith(a)) && kotlin.math.abs(a.length - b.length) <= 2

    private fun similar(a: String, b: String): Boolean {
        if (a == b || ending(a, b)) return true
        val shortest = minOf(a.length, b.length)
        return distance(a, b) <= if (shortest <= 2) 0 else if (shortest <= 6) 1 else 2
    }

    /** How many words of [text] are in the list: chooses between the guesses of the recognizer. */
    fun score(text: String, entries: List<String>): Int {
        val known = entries.flatMap { it.split(' ') }.map(::norm).toSet()
        return text.split(' ').count { norm(it) in known }
    }

    fun fix(words: List<String>, entries: List<String>): List<String> {
        val phrases = entries.map { it.split(' ') }.filter { it.size > 1 }.sortedByDescending { it.size }
        val singles = entries.filter { !it.contains(' ') }.map { it to norm(it) }.filter { it.second.length >= 4 }
        val known = entries.flatMap { it.split(' ') }.map(::norm).toSet()
        val result = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            var best: List<String>? = null
            var used = 0
            var cost = Int.MAX_VALUE
            for (p in phrases) {
                if (i + p.size > words.size || p.size < used) continue
                val heard = words.subList(i, i + p.size).map(::norm)
                val wanted = p.map(::norm)
                if (!heard.indices.all { similar(heard[it], wanted[it]) }) continue
                if (heard.indices.count { heard[it] == wanted[it] } * 2 < p.size) continue
                val c = heard.indices.sumOf { distance(heard[it], wanted[it]) }
                if (p.size > used || c < cost) {
                    best = p.indices.map { if (ending(heard[it], wanted[it])) words[i + it] else p[it] }
                    used = p.size
                    cost = c
                }
            }
            if (best != null) {
                result.addAll(best)
                i += used
                continue
            }
            // a name heard as one word, or split in two
            val joined = phrases.firstNotNullOfOrNull { p ->
                val whole = p.joinToString("") { norm(it) }
                if (p.size > 3 || whole.length < 6) null else listOf(1, 2, 3).firstOrNull { n ->
                    n != p.size && i + n <= words.size && words.subList(i, i + n).joinToString("") { norm(it) } == whole
                }?.let { p to it }
            }
            if (joined != null) {
                result.addAll(joined.first)
                i += joined.second
                continue
            }
            val w = words[i]
            val n = norm(w)
            var replacement = w
            if (n.length >= 4 && n !in known && n !in COMMON) {
                val near = singles.filter { !ending(n, it.second) && !n.startsWith(it.second) }
                    .map { it.first to distance(n, it.second) }
                    .filter { it.second <= if (n.length >= 7) 2 else 1 }
                val least = near.minOfOrNull { it.second }
                near.filter { it.second == least }.singleOrNull()?.let { replacement = it.first }
            }
            result.add(replacement)
            i++
        }
        return result
    }
}
