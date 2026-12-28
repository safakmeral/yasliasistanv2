package tr.yasliasistan.core.guide

/**
 * "En çok pili ne yiyor", "ne kadar internet kullandım": the answer stands on the phone's own page. It is read there on
 * the phone, nothing leaves it. Makers lay the page out differently, but each shows a name and then its share.
 */
object UsageReading {
    data class Share(val name: String, val percent: Double, val shown: String)

    /** The apps with their share of the battery, the largest first. */
    fun battery(texts: List<String>): List<Share> {
        val found = LinkedHashMap<String, Share>()
        texts.forEachIndexed { i, raw ->
            val m = PERCENT.matchEntire(raw.trim()) ?: return@forEachIndexed
            val shown = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val percent = shown.replace(',', '.').toDoubleOrNull() ?: return@forEachIndexed
            val name = (i - 1 downTo maxOf(0, i - NAME_WITHIN)).map { texts[it].trim() }.takeWhile { !PERCENT.matches(it) }.lastOrNull(::isName) ?: return@forEachIndexed
            found.getOrPut(name) { Share(name, percent, shown) }
        }
        return found.values.sortedByDescending { it.percent }
    }

    fun batterySaid(shares: List<Share>): String? {
        val top = shares.firstOrNull()?.takeIf { it.percent > 0 } ?: return null
        val second = shares.getOrNull(1)?.takeIf { it.percent > 0 }
        return "En çok pili ${top.name} kullanmış: yüzde ${top.shown}." + (second?.let { " Sonra ${it.name} geliyor: yüzde ${it.shown}." } ?: "")
    }

    /** "16,69 GB", as the page itself writes it. */
    fun dataUsed(texts: List<String>): String? = texts.firstNotNullOfOrNull { USED.find(it.trim()) }?.let { "${it.groupValues[1]} ${it.groupValues[2].uppercase()}" }

    fun dataSaid(amount: String) = "Bu dönem $amount mobil internet kullanmışsınız."

    private fun isName(s: String) = s.length in 2..40 && s.any(Char::isLetter) && !NOT_A_NAME.containsMatchIn(s)

    private const val NAME_WITHIN = 3
    private val PERCENT = Regex("^(?:%\\s?(\\d{1,3}(?:[.,]\\d+)?)|(\\d{1,3}(?:[.,]\\d+)?)\\s?%)$")
    private val NOT_A_NAME = Regex("\\d+ ?(dk|sa|sn|d|dakika\\w*|saat|min|h|hr)\\b|süre|kullanım|screen time|background|arka plan", RegexOption.IGNORE_CASE)
    private val USED = Regex("^(\\d+(?:[.,]\\d+)?)\\s?(GB|MB|KB|TB)\\b.*(kul|used)", RegexOption.IGNORE_CASE)
}
