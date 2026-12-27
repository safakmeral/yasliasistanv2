package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision

/**
 * "En yakın nöbetçi eczaneye yol tarifi", "Keşan'da nöbetçi eczane hangisi": which pharmacy is on duty changes every
 * night and no map knows it, so today's list of the district is looked up. The district is asked once and remembered.
 */
internal object PharmacyIntents {
    private val glue = Regex(
        "^(en|yakin\\w*|bul\\w*|goster\\w*|ara|arar|nerede|nerde|neresi|nereye|hangi\\w*|var|acik|olan|bugun\\w*|bu|gece\\w*|aksam\\w*|yol\\w*|tarif\\w*|giderim|gidebilirim|gitmek|git|gidelim|gotur\\w*|nasil|haritada|haritadan|" +
            "harita\\w*|ac|acar|al|ver|et|soyle\\w*|internet\\w*|google\\w*|suan\\w*|anda|ilce\\w*|merkez|bana|bak|bakar|ogren\\w*|lazim|adres\\w*|numara\\w*|telefon\\w*|listele\\w*|liste\\w*|hemen|civar\\w*|buraya|burada|buralarda|bize|cevre\\w*|konum\\w*)$",
    )

    fun decide(command: Command, facts: PhoneFacts): Decision? {
        val t = command.tokens
        chosen(t, facts.duty())?.let { return it }
        if (t.none { it.startsWith("eczane") } || t.none { it.startsWith("nobet") } || t.size > MAX_WORDS) return null
        val place = SpokenWords.of(command.raw).words.filterNot { w ->
            w.norm.split(' ').all { it.startsWith("eczane") || it.startsWith("nobet") || Daily.isPolite(it) || glue.matches(it) }
        }
        if (place.size > MAX_PLACE_WORDS) return null
        val said = place.joinToString(" ") { it.stem }.trim('.', ',', '?', '!').takeIf { it.isNotBlank() }
        val where = said ?: facts.district() ?: return Decision.Ask(DailyTexts.askDistrict(), ::answer, 0)
        return act(where, remember = false)
    }

    private val order = listOf("ilk", "birinci", "ikinci", "ucuncu", "dorduncu", "besinci")

    /** "Serap olana git", "ikincisine", right after several were named. */
    private fun chosen(t: List<String>, found: List<String>): Decision? {
        if (found.isEmpty() || t.size > 6 || t.any { it.startsWith("nobet") }) return null
        val nth = order.indexOfFirst { o -> t.any { it.startsWith(o) } }.let { if (it > 0) it - 1 else it }
        val named = found.firstOrNull { f -> tr.yasliasistan.core.text.TurkishText.tokens(f.substringBefore(',')).any { n -> n.length >= 3 && !n.startsWith("eczane") && t.any { it.startsWith(n) } } }
        val one = named ?: found.getOrNull(nth)?.takeIf { t.all { w -> order.any(w::startsWith) || Daily.isPolite(w) || glue.matches(w) || w.startsWith("eczane") || w.startsWith("olan") } } ?: return null
        return DailyAction.Search(tr.yasliasistan.core.decision.SearchPlace.ROUTE, one).let { Daily.act(it, DailyTexts.search(it), DailyTexts.confirmSearch(it)) }
    }

    private fun answer(a: Command): Decision? {
        if (Daily.rejected(a)) return Daily.CANCELLED
        val words = SpokenWords.of(a.raw).words.filterNot { w -> w.norm.split(' ').all { Daily.isPolite(it) || it in setOf("ilcesi", "ilcesinde", "ilcesindeyim", "oturuyorum", "oturuyoruz", "yasiyorum", "burasi", "ilce", "de", "da") } }
        if (words.isEmpty() || words.size > MAX_PLACE_WORDS) return null
        val place = words.joinToString(" ") { w -> IM_IN.replace(w.stem, "") }.trim('.', ',', '?', '!')
        return if (place.length < 2) null else act(place, remember = true)
    }

    /** "Keşandayım", "Keşan'dayız". */
    private val IM_IN = Regex("(?<=\\p{L}{3})['’]?[dt][ae]y[ıi][mz]$")

    private fun act(place: String, remember: Boolean) =
        DailyAction.FindPharmacy(place, remember).let { Daily.act(it, DailyTexts.pharmacy(it), DailyTexts.confirmPharmacy(it)) }

    private const val MAX_WORDS = 12
    private const val MAX_PLACE_WORDS = 3
}
