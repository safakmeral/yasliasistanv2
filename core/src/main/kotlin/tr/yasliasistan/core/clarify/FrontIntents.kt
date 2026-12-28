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
    private val nth = listOf("ilk|birinci|bastaki|1", "ikinci|2", "ucuncu|3", "dorduncu|4", "besinci|5", "altinci|6")
        .map { Regex("^(ekrandaki |cikan |su |soldaki |ustteki )*($it) (resm|resim|foto|gorsel)\\w* (ac|goster|buyut|sec|dokun|tikla|bak)\\w*$") }

    fun decide(tokens: List<String>, facts: PhoneFacts): Decision? {
        if (tokens.size !in 3..7) return null
        val text = tokens.filterNot { it in soft }.joinToString(" ")
        val n = nth.indexOfFirst { it.matches(text) }
        if (n < 0 && !newest.matches(text)) return null
        val front = facts.front() ?: return null
        return when {
            n >= 0 && SHOWS_PICTURES.containsMatchIn(front) -> act(DailyAction.OpenNth(n, NthKind.PICTURE))
            n < 0 && "youtube" in front -> act(DailyAction.OpenNth(0, NthKind.NEWEST_VIDEO))
            else -> null
        }
    }

    private fun act(a: DailyAction.OpenNth) = Daily.act(a, "Açıyorum.", "Açayım mı?")

    private val soft = setOf("lutfen", "bana", "simdi", "hemen", "misin", "misiniz", "tamam")
    private val SHOWS_PICTURES = Regex("chrome|browser|firefox|opera|emmx|duckduckgo|googlequicksearchbox|gallery|photos")
}
