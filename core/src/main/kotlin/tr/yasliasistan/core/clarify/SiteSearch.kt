package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.text.TurkishText

/**
 * "Wikipedia'da Atatürk ara", "Trendyol'da terlik bul" on a phone without that app: the site's own search page is
 * opened. Only sites everybody knows; an installed app of that name was looked at before (its own search is used).
 */
internal object SiteSearch {
    class Found(val name: String, val url: String, val query: String)

    /** [search] null: the site's pages by Google. */
    private class Site(val name: String, val words: Regex, val host: String, val search: String?)

    private val sites = listOf(
        Site("Vikipedi", Regex("^(wiki|viki)pedi\\w*$"), "tr.wikipedia.org", "https://tr.wikipedia.org/w/index.php?search="),
        Site("Trendyol", Regex("^trend ?yol\\w*$"), "trendyol.com", "https://www.trendyol.com/sr?q="),
        Site("Hepsiburada", Regex("^hepsi ?burada\\w*$"), "hepsiburada.com", "https://www.hepsiburada.com/ara?q="),
        Site("n11", Regex("^n ?11\\w*$"), "n11.com", "https://www.n11.com/arama?q="),
        Site("Amazon", Regex("^amazon\\w*$"), "amazon.com.tr", "https://www.amazon.com.tr/s?k="),
        Site("Sahibinden", Regex("^sahibinden( com)?( ?d[ae]n?)?$"), "sahibinden.com", null),
        Site("Çiçeksepeti", Regex("^cicek ?sepeti\\w*$"), "ciceksepeti.com", null),
        Site("Akakçe", Regex("^akakce\\w*$"), "akakce.com", "https://www.akakce.com/arama/?q="),
        Site("Migros", Regex("^migros\\w*$"), "migros.com.tr", "https://www.migros.com.tr/arama?q="),
        Site("Sözlük", Regex("^(tdk\\w*|sozlukt\\w+|turk dil kurumu\\w*)$"), "sozluk.gov.tr", "https://sozluk.gov.tr/?ara="),
        Site("Ekşi Sözlük", Regex("^eksi( ?sozluk\\w*|de)$"), "eksisozluk.com", "https://eksisozluk.com/?q="),
        Site("Nefis Yemek Tarifleri", Regex("^nefis yemek( tarifleri\\w*|te)?$"), "nefisyemektarifleri.com", null),
        Site("Spotify", Regex("^spotify\\w*$"), "open.spotify.com", "https://open.spotify.com/search/"),
    )
    private val inIt = Regex("(da|de|ta|te|dan|den|tan|ten)$")

    fun find(command: Command): Found? {
        val words = SpokenWords.of(command.raw).words.dropWhile { Daily.isPolite(it.norm) }.dropLastWhile { Daily.isPolite(it.norm) }
        val verb = words.lastOrNull()?.norm ?: return null
        if (words.size !in 3..12 || !(CommandWords.isVerbOf(verb, "ara", "bul", "arat", "arastir", "bak", "goster") || verb in setOf("arar", "aratir", "bulur"))) return null
        for (n in minOf(3, words.size - 2) downTo 1) {
            val said = words.take(n).joinToString(" ") { it.norm }
            if (!inIt.containsMatchIn(said) && !inIt.matches(words[n - 1].ending)) continue
            val site = sites.firstOrNull { it.words.matches(said) || it.words.matches(said.replace(Regex(" (da|de|ta|te|dan|den|tan|ten)$"), "")) } ?: continue
            val query = words.drop(n).dropLast(1).joinToString(" ") { it.raw }.take(MAX_QUERY)
            if (TurkishText.normalize(query).length < 2) return null
            val q = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            return Found(site.name, site.search?.plus(q) ?: "https://www.google.com/search?q=$q%20site%3A${site.host}", query)
        }
        return null
    }

    private const val MAX_QUERY = 80
}
