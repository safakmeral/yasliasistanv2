package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.text.TurkishText

/** "Play Store'da sudoku ara", "Trendyol'da terlik bul": looking for something inside an app, not for a person or a page of the web. */
object InAppSearch {
    class Request(val app: InstalledApp, val query: String)

    fun parse(command: String, apps: List<InstalledApp>): Request? {
        val words = command.substringBefore('\n').trim().trimEnd('.', '!', '?').split(Regex("\\s+"))
        val (app, used) = appIn(words, apps) ?: return null
        val rest = words.drop(used).dropLastWhile { TurkishText.normalize(it) in POLITE }
        val verb = rest.lastOrNull()?.let(TurkishText::normalize) ?: return null
        if (!CommandWords.isVerbOf(verb, "ara", "bul", "arat", "arastir") && verb !in setOf("arar", "aratir", "bulur")) return null
        val query = rest.dropLast(1).dropWhile { TurkishText.normalize(it) in POLITE }.joinToString(" ")
        return if (query.length < 2 || query.length > MAX_QUERY) null else Request(app, query)
    }

    /** The command begins with an app's name and "-da / -dan". WhatsApp and the phone's own apps do call people: not those. */
    fun isInsideAnApp(command: String, apps: List<InstalledApp>): Boolean =
        appIn(command.trim().split(Regex("\\s+")), apps) != null

    private fun appIn(said: List<String>, apps: List<InstalledApp>): Pair<InstalledApp, Int>? {
        val skip = said.takeWhile { TurkishText.normalize(it) in POLITE }.size
        val words = said.drop(skip)
        val open = apps.filterNot(::callsPeople).associateBy { key(it.label) }.filterKeys { it.length >= 2 }
        // "Fotoğraflarımda kedi ara": the thing is said instead of the app that holds it.
        words.firstOrNull()?.let(TurkishText::normalize)?.takeIf { PHOTOS.matches(it) && words.size > 2 }?.let {
            apps.firstOrNull { a -> "gallery" in a.packageName || "photos" in a.packageName || TurkishText.normalize(a.label) in setOf("galeri", "fotograflar") }?.let { return it to skip + 1 }
        }
        for (n in minOf(MAX_APP_WORDS, words.size - 2) downTo 1) {
            val text = words.take(n).joinToString(" ")
            val name = text.replace(IN_APP, "")
            if (name != text) open[key(name)]?.let { return it to skip + n }
        }
        return null
    }

    private fun callsPeople(app: InstalledApp) = app.packageName.startsWith("com.whatsapp") ||
        listOf("dialer", "contacts", "incallui", "telecom").any { it in app.packageName }

    private fun key(s: String) = TurkishText.tokens(s).joinToString("")

    private val PHOTOS = Regex("^(fotograflar|resimler|galeri)(im|imiz|in)?(da|de|den|dan|in icinde)$")
    private const val MAX_QUERY = 80
    private const val MAX_APP_WORDS = 5
    private val IN_APP = Regex("(\\s+uygulamas[ıi]n)?['’]?[dt][ae]n?$", RegexOption.IGNORE_CASE)
    private val POLITE = setOf("lutfen", "bana", "bir", "hadi", "haydi", "misin", "musun", "misiniz", "musunuz", "simdi", "hemen", "hey", "yardimci", "istiyorum")
}
