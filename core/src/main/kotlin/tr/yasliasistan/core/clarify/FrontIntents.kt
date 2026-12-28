package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.NthKind

/**
 * Sentences that mean what is open in front: "son videosunu aç" on a channel's page is not about the gallery, and
 * "ikinci resmi aç" among search results is not a new search.
 */
internal object FrontIntents {
    private val newest = Regex("^(bu kanalin |onun |kanalin )?(en )?(son|yeni|sonuncu) (yukledigi |attigi |cikan |paylastigi )?(video)\\w* (ac|izle|oynat|goster|izlet|baslat)\\w*$")
    private val NTH = listOf("ilk|birinci|bastaki|1", "ikinci|2", "ucuncu|3", "dorduncu|4", "besinci|5", "altinci|6")
    private val nth = NTH.map { Regex("^(ekrandaki |cikan |su |soldaki |ustteki )*($it) (resm|resim|foto|gorsel)\\w* (ac|goster|buyut|sec|dokun|tikla|bak)\\w*$") }

    private val results = NTH.map { Regex("^(ekrandaki |cikan |su |ustteki |bastaki )*($it) (cikan )?(sonuc|site|link|baglanti|haber|sayfa|baslig|baslik|yazi|tarif)\\w* (ac|gir|git|tikla|bas|dokun|goster|sec)\\w*$") }
    private val one = NTH.map { Regex("^($it)(s?[iu]n[iu]|y?[iu])? (ac|gir|tikla|bas|dokun|sec|goster)\\w*$") }
    private val readOn = Regex("^(evet |olur |tamam |hadi )*(devam\\w*|devam et\\w*|oku\\w*|(okumaya |sonrasini |gerisini |kalanini |devamini |devami )(devam et\\w*|oku\\w*|anlat\\w*)|kaldigin yerden( devam et| oku)?)$|^(evet|olur|oku|et|tabii?|hihi|elbette)( (evet|olur|oku|tabii?))?$")
    private val enough = Regex("^(hayir |yok )*(yeter\\w*|okuma\\w*|gerek yok|istemiyorum|istemez|bu kadar yeter|kalsin)$|^(hayir|yok)$")

    fun decide(tokens: List<String>, facts: PhoneFacts): Decision? {
        if (tokens.size in 1..5) reading(tokens, facts)?.let { return it }
        if (tokens.size !in 2..7) return null
        val text = tokens.filterNot { it in soft }.joinToString(" ")
        val n = nth.indexOfFirst { it.matches(text) }
        val r = results.indexOfFirst { it.matches(text) }
        val o = one.indexOfFirst { it.matches(text) }
        if (n < 0 && r < 0 && o < 0 && !newest.matches(text)) return null
        val front = facts.front() ?: return null
        return when {
            r >= 0 || o >= 0 -> when {
                BROWSERS.containsMatchIn(front) -> act(DailyAction.OpenNth(maxOf(r, o), NthKind.RESULT))
                o >= 0 && "youtube" in front -> act(DailyAction.OpenNth(o))
                o >= 0 && GALLERIES.containsMatchIn(front) -> act(DailyAction.OpenNth(o, NthKind.PICTURE))
                else -> null
            }
            n >= 0 && SHOWS_PICTURES.containsMatchIn(front) -> act(DailyAction.OpenNth(n, NthKind.PICTURE))
            n < 0 && "youtube" in front -> act(DailyAction.OpenNth(0, NthKind.NEWEST_VIDEO))
            else -> null
        }
    }

    /** "Devamını okuyayım mı?" was asked, or the reading was broken off. */
    private fun reading(tokens: List<String>, facts: PhoneFacts): Decision? {
        val text = tokens.filterNot { it in soft && it != "tamam" }.joinToString(" ")
        val on = readOn.matches(text)
        if ((!on && !enough.matches(text)) || !facts.reading()) return null
        return if (on) Daily.act(DailyAction.ReadScreen(more = true), "Devam ediyorum.", "Devamını okuyayım mı?") else Decision.Say("Tamam.")
    }

    private fun act(a: DailyAction.OpenNth) = Daily.act(a, "Açıyorum.", "Açayım mı?")

    private val soft = setOf("lutfen", "bana", "simdi", "hemen", "misin", "misiniz", "tamam")
    private val BROWSERS = Regex("chrome|browser|firefox|opera|emmx|duckduckgo|googlequicksearchbox")
    private val GALLERIES = Regex("gallery|photos")
    private val SHOWS_PICTURES = Regex("${BROWSERS.pattern}|${GALLERIES.pattern}")
}
