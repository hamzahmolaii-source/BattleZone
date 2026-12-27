package ir.hamzah.zirnevis

/** The words the owner of the app often says: hints for recognition and repair of near misses. */
object Vocab {
    val DEFAULT = """
به خدا یه لحظه نزن بعد، تو رو به جون عزیزت
من علاوه بر اینکه کتونی فروشم، خدمت گذارتون هم هستم
به حمایت های شما نیاز دارم
به خدا یه لایک فالو هیچ هزینه ای برای شما نداره
ولی برای من این کار با کیفیت و با زحمت وارد میکنم و به این قیمت میدم
باعث دلگرمی من و یه دنیا برام ارزش داره
به خاطر خودم هم لایک نمیکنی، به خاطر کتونی هم لایک کن، ببینش، خوشت هم نیومد، لایک هم نکردی
همین که کارمو دیدی برام یه دنیا ارزش داره، دمت گرم هستی
داخل براتون شارژ کردیم جردن وان پاریس
کیفیت چرم کار از خود ویدیو مشخصه این روی کار جیر کار شده با یه بند اضافه
سایز بندی ۳۷ تا ۴۵ برای دریافت قیمت همین پست سوپر دایرکت
این رو در سر دختر رو دیدین، بهش احترام بذارین
ما وقتی میگیم وارد کننده ایم، ادعا نمیکنیم، نشونتون میدیم
این لنجی که باهاش جنسامونو میاریم، اینم ناو آمریکاست اگه پیدا باشه
اونم دبیه که فاصلش به اون کلا نیم ساعته
بریم سراغ خود کار، یه فول تک مستر، دستمال، شناسنامه، بند داخل بلنده، اینا رو کاری نداریم
بریم سراغ اصل کاری
یه کار لوکس و لاکچری، ۱۳ تا رنگ بندی داره
برای دریافت رنگ بندی با قیمت کافیه، عدد ۶۵ و ریپلای کن
این برند تو کتونیا مثل لندکروز تو ماشیناست
یه کار فوق العاده لوکس و لاکچریه که هر که ببینه فکر میکنه لندکروز سواری
اول باکس کارو شما ببینین، انگار باید هزار مرحله رو رد کنی تا به خود مدل برسی
شناسنامه اینام که کاری نداریم، بریم برا خود مدل که هر کدوم تو یه شوزبک جداگونه است
یه کار به شدت با کیفیت و شاهانه پسند
کارو بگید، شما سایز بندیشم ۳۷ تا ۴۵ براتون موجود کردیم
اونم با این کیفیت چرم درجه یک تا سه تا رنگ بندی براتون موجود کردیم
اولین رنگ، اینم از دومین رنگ، یه رنگ پرطرفداره
و اینم از رنگ سومی، تمام سفید، که با همه استایلاتون مچ میشه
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

    /** Every word said in the owner's videos: hints only, too ordinary to replace other words with. */
    val SPOKEN = """
به خدا یه لحظه نزن بعد تو رو جون عزیزت من علاوه بر اینکه کتونی فروشم خدمت گذارتون هم هستم حمایت های شما نیاز دارم لایک فالو هیچ هزینه ای برای نداره ولی این کار با کیفیت و زحمت وارد میکنم قیمت میدم باعث دلگرمی دنیا برام ارزش داره خاطر خودم نمیکنی کن ببینش خوشت نیومد نکردی همین که کارمو دیدی دمت گرم هستی داخل براتون شارژ کردیم جردن وان پاریس چرم از خود ویدیو مشخصه روی جیر شده بند اضافه سایز بندی ۳۷ تا ۴۵ دریافت پست سوپر دایرکت در سر دختر دیدین بهش احترام بذارین ما وقتی میگیم کننده ایم ادعا نمیکنیم نشونتون میدیم لنجی باهاش جنسامونو میاریم اینم ناو آمریکاست اگه پیدا باشه اونم دبیه فاصلش اون کلا نیم ساعته بریم سراغ فول تک مستر دستمال شناسنامه بلنده اینا کاری نداریم اصل لوکس لاکچری ۱۳ رنگ کافیه عدد ۶۵ ریپلای برند کتونیا مثل لندکروز ماشیناست فوق العاده لاکچریه هر ببینه فکر میکنه سواری اول باکس کارو ببینین انگار باید هزار مرحله رد کنی مدل برسی اینام برا کدوم شوزبک جداگونه است شدت شاهانه پسند بگید بندیشم موجود درجه یک سه اولین دومین پرطرفداره سومی تمام سفید همه استایلاتون مچ میشه
""".trim().split(' ')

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
        val known = (entries.flatMap { it.split(' ') } + SPOKEN).map(::norm).toSet()
        return text.split(' ').count { norm(it) in known }
    }

    fun fix(words: List<String>, entries: List<String>): List<String> {
        val phrases = entries.map { it.split(' ') }.filter { it.size > 1 }.sortedByDescending { it.size }
        val singles = entries.filter { !it.contains(' ') }.map { it to norm(it) }.filter { it.second.length >= 4 }
        val known = (entries.flatMap { it.split(' ') } + SPOKEN).map(::norm).toSet()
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
