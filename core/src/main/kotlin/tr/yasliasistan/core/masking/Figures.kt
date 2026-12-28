package tr.yasliasistan.core.masking

/**
 * Texts made of nothing but amounts and days ("43,2 GB / 128 GB", "1 sa 16 dk • %9", "1 – 31 Ara kullanıldı"): they say
 * how much or when, not who. Money, weight and steps are not among them, and long numbers never are. Only asked about in
 * apps where nobody writes.
 */
internal object Figures {
    private val number = Regex("%?\\d{1,3}([.,]\\d{1,3})?%?|(19|20)\\d{2}|\\d{1,2}[:.]\\d{2}|\\d{1,2}[./]\\d{1,2}[./](20)?\\d{2}")
    private val joined = Regex("(%?\\d{1,3}(?:[.,]\\d{1,2})?)([a-z°]+)")
    private val units = setOf("%", "b", "kb", "mb", "gb", "tb", "kbps", "mbps", "gbps", "sn", "saniye", "dk", "dakika", "sa", "saat", "gun", "hafta", "ay", "kez", "°", "°c", "mah", "mhz", "ghz", "hz")
    private val days = setOf(
        "oca", "ocak", "sub", "subat", "mar", "mart", "nis", "nisan", "may", "mayis", "haz", "haziran", "tem", "temmuz", "agu", "agustos", "eyl", "eylul",
        "eki", "ekim", "kas", "kasim", "ara", "aralik", "bugun", "dun", "yarin", "pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar",
    )
    private val around = setOf(
        "yaklasik", "kaldi", "kalan", "bos", "dolu", "toplam", "kullanildi", "kullnlms", "kullaniliyor", "kullanilabilir", "once", "sonra", "son", "ve", "ile",
        "arasi", "tarihinde", "saatinde", "tahmini", "en", "az", "fazla", "ortalama", "gunluk", "haftalik",
    )
    private val split = Regex("[\\s•·|()/]+|[-–—]+|,(?=\\s)|,$")

    fun only(text: String): Boolean {
        if (text.length > MAX_CHARS) return false
        val words = TurkishFold.fold(text).trim().trimEnd('.').split(split).filter(String::isNotEmpty)
        var amounts = 0
        var telling = 0
        for (w in words) when {
            number.matches(w) -> amounts++
            w in units || w in days -> telling++
            w in around -> Unit
            else -> {
                val m = joined.matchEntire(w)
                if (m == null || m.groupValues[2] !in units) return false
                amounts++
                telling++
            }
        }
        return amounts > 0 && (telling > 0 || words.any { '%' in it || ':' in it }) && amounts <= MAX_NUMBERS
    }

    private const val MAX_CHARS = 60
    private const val MAX_NUMBERS = 6
}
