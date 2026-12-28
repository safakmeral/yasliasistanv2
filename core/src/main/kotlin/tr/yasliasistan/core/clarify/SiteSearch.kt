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

    /** "Chrome'da vikipedi sitesinde ...", "vikipedi'yi aç ve ... ara": the same wish as "vikipedi'de ... ara". */
    private val through = Regex("^(?:chrome|google|internet|tarayıcı|safari)['’]?(?:d[ae]n?|t[ae]n?) (?=\\S+ \\S+ )", RegexOption.IGNORE_CASE)
    private val inSite = Regex("^((?:\\S+ ){0,2}?\\S+?)(?:['’]\\S+)? (?:sitesinden?|sayfasından?|(?:sitesini |sitesine )?(?:aç|gir|açıp|girip)(?: ve| sonra| ardından)?) ", RegexOption.IGNORE_CASE)

    fun plain(raw: String): String {
        val said = raw.trim().trimEnd('.', '!', '?').replace(through, "")
        val m = inSite.find(said) ?: return said
        val name = TurkishText.normalize(m.groupValues[1])
        return if (sites.any { it.words.matches(name) }) m.groupValues[1] + "'de " + said.drop(m.range.last + 1) else said
    }

    /**
     * "Hürriyet sitesini aç", "Keşan Belediyesi'nin sitesine gir": any site by the name people give it. DuckDuckGo's
     * backslash goes straight to the first true result (advertisements are none), so no list of sites is needed.
     */
    fun named(command: Command): Pair<String, String>? {
        val said = command.raw.trim().trimEnd('.', '!', '?').replace(through, "").split(Regex("\\s+")).filter(String::isNotBlank)
            .dropWhile { Daily.isPolite(TurkishText.normalize(it)) }.dropLastWhile { Daily.isPolite(TurkishText.normalize(it)) }
        if (said.size !in 3..8 || !CommandWords.isVerbOf(TurkishText.normalize(said.last()), "ac", "gir", "git", "goster")) return null
        val words = said.dropLast(1)
        val at = TurkishText.normalize(words.last())
        val before = words.dropLast(1).map(TurkishText::normalize)
        if (!Regex("^sitesi(ni|ne)$").matches(at) && !(Regex("^sayfasi(ni|na)$").matches(at) && before.last() in KIND)) return null
        val name = words.dropLast(1).dropLastWhile { TurkishText.normalize(it) in KIND }
            .let { w -> w.dropLast(1) + listOfNotNull(w.lastOrNull()?.substringBefore('\'')?.substringBefore('’')?.replace(Regex("(?<=s[ıiuü])n[ıiuü]n$"), "")) }
        val norm = name.map(TurkishText::normalize)
        if (name.size !in 1..5 || norm.first() in NO_NAME || name.joinToString("").length < 2) return null
        val full = name.joinToString(" ")
        val known = sites.firstOrNull { it.words.matches(norm.joinToString(" ")) }
        val url = known?.let { "https://" + it.host } ?: ("https://duckduckgo.com/?kl=tr-tr&q=" + java.net.URLEncoder.encode("\\$full resmi site", "UTF-8").replace("+", "%20"))
        return full.replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("tr")) } + " sitesi" to url
    }

    private val KIND = setOf("resmi", "internet", "web", "kendi")
    private val NO_NAME = setOf("bu", "su", "o", "bir", "ilk", "ikinci", "ucuncu", "son", "ayni", "en", "baska", "diger", "haber", "alisveris", "bana", "onun", "guvenli", "yemek", "film", "dizi", "oyun")

    fun find(command: Command): Found? {
        val words = SpokenWords.of(plain(command.raw)).words.dropWhile { Daily.isPolite(it.norm) }.dropLastWhile { Daily.isPolite(it.norm) }
        val verb = words.lastOrNull()?.norm ?: return null
        // "Çanakkale'yi aç" only where there is one page about each thing.
        val opens = CommandWords.isVerbOf(verb, "ac", "oku", "git", "gir")
        if (words.size !in 3..12 || !(opens || CommandWords.isVerbOf(verb, "ara", "bul", "arat", "arastir", "bak", "goster") || verb in setOf("arar", "aratir", "bulur"))) return null
        for (n in minOf(3, words.size - 2) downTo 1) {
            val said = words.take(n).joinToString(" ") { it.norm }
            if (!inIt.containsMatchIn(said) && !inIt.matches(words[n - 1].ending)) continue
            val site = sites.firstOrNull { it.words.matches(said) || it.words.matches(said.replace(Regex(" (da|de|ta|te|dan|den|tan|ten)$"), "")) } ?: continue
            if (opens && site.name !in ONE_PAGE_EACH) return null
            val asked = words.drop(n).dropLast(1).let { q -> if (q.size > 1 && PAGE.matches(q.last().norm)) q.dropLast(1) else q }
            val query = (asked.dropLast(1).map { it.raw } + listOfNotNull(asked.lastOrNull()?.let { if (opens || '\'' in it.raw || '’' in it.raw) it.raw.substringBefore('\'').substringBefore('’') else it.raw })).joinToString(" ").take(MAX_QUERY)
            if (TurkishText.normalize(query).length < 2) return null
            val q = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            return Found(site.name, site.search?.plus(q) ?: "https://www.google.com/search?q=$q%20site%3A${site.host}", query)
        }
        return null
    }

    private val ONE_PAGE_EACH = setOf("Vikipedi", "Sözlük")
    private val PAGE = Regex("^(sayfa|madde|makale|konu|baslig)\\w*$")
    private const val MAX_QUERY = 80
}
