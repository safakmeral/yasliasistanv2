package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

data class Pharmacy(val name: String, val address: String?, val phone: String?)

/**
 * Reads tonight's pharmacies from the page the user's own browser shows. Which site it is does not matter: a pharmacy
 * is a name that ends in "Eczanesi" with an address or a phone number right after it.
 */
object DutyPharmacies {
    private val PHONE = Regex("(?<!\\d)0?[ ]?\\(?[2-5]\\d{2}\\)?[ -]?\\d{3}[ -]?\\d{2}[ -]?\\d{2}(?!\\d)")
    private val NAME = Regex("([\\p{L}\\d.&' -]{2,40}?\\s+ECZANE(?:Sİ|SI))(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val ADDRESS = Regex("\\b(mah|mahalle\\w*|cad|cadde\\w*|cd|sok|sokak\\w*|sk|bulvar\\w*|blv|no)\\b")
    private val HEADING = Regex("^.*eczaneler\\w*[.:]?\\s+", RegexOption.IGNORE_CASE)
    private val LINKS = Regex("^\\s*(yol tarifi|haritada g[oö]ster|harita|y[oö]n tarifi)\\s*", RegexOption.IGNORE_CASE)

    private val HOST = Regex("^(?:https?://)?((?:[a-z0-9-]+\\.)+[a-z]{2,})(?:[/?#:].*)?$", RegexOption.IGNORE_CASE)

    /** The site in an address bar's text; null = the text is no address. */
    fun hostOf(bar: String): String? = HOST.find(bar.trim())?.groupValues?.get(1)?.lowercase()

    /**
     * A result page also lists pharmacies that are merely nearby: sending somebody there at night would be wrong
     * (found on the phone, 28.12.2026). Only the page of a site that tells who is on duty is read.
     */
    fun isSearchPage(host: String): Boolean = searchSites.any { host == it || host.startsWith("$it.") || ".$it." in host }

    private val searchSites = listOf("google", "bing", "yandex", "duckduckgo", "yahoo")

    /** [texts]: everything the page says, in its order, also what lies below the visible part. */
    fun read(texts: List<String>): List<Pharmacy> {
        val out = LinkedHashMap<String, Pharmacy>()
        val lines = texts.map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        lines.forEachIndexed { i, line ->
            val m = NAME.find(line)?.takeIf { it.range.first <= 3 && line.length <= MAX_ROW } ?: return@forEachIndexed
            val rest = line.substring(m.range.last + 1)
            val after = if (rest.length > 12) listOf(rest) else lines.drop(i + 1).take(NEXT).takeWhile { it.startsWith(m.value, ignoreCase = true) || NAME.find(it)?.range?.first != 0 }
            val phone = after.firstNotNullOfOrNull { PHONE.find(it)?.value?.trim() }
            val address = after.firstNotNullOfOrNull { a -> a.replace(PHONE, "").replace(LINKS, "").trim(' ', '-', '.', ',').takeIf { ADDRESS.containsMatchIn(TurkishText.normalize(it)) && it.length in 8..MAX_ADDRESS } }
            if (phone == null && address == null) return@forEachIndexed
            out.putIfAbsent(TurkishText.normalize(m.value), Pharmacy(named(m.value.trim().replace(HEADING, "")), address, phone))
        }
        return out.values.toList()
    }

    /** "SERAP ECZANESİ" is said and shown as "Serap Eczanesi". */
    private fun named(s: String): String {
        val tr = java.util.Locale.forLanguageTag("tr")
        return s.split(' ').joinToString(" ") { w -> w.lowercase(tr).replaceFirstChar { it.titlecase(tr) } }
    }

    /**
     * The link of a result page that leads to a list of pharmacies on duty. The title itself is the link; the box around
     * it takes the press and does nothing. [touch]: with a finger's touch, when the press led nowhere.
     */
    class ResultLink(private val touch: Boolean = false) : StepPlanner {
        override fun plan(screen: ScreenSnapshot): ScreenAction? {
            val links = screen.elements.filter { e ->
                e.clickable && !e.editable && e.label?.let { l -> val t = TurkishText.normalize(l); "nobetci" in t && "eczane" in t && ("http" in t || "gen tr" in t || e.heading) } == true
            }
            val best = links.firstOrNull { it.heading } ?: links.firstOrNull()
            return best?.let { ScreenAction.Tap(ElementRef.of(it), touch = touch) }
        }
    }

    private const val NEXT = 7
    private const val MAX_ROW = 300
    private const val MAX_ADDRESS = 200
}
