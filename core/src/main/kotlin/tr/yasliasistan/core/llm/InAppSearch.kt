package tr.yasliasistan.core.llm

import tr.yasliasistan.core.action.ActionKind
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.SearchField
import tr.yasliasistan.core.text.TurkishText

/**
 * "Play Store'da sudoku ara", "Trendyol'da terlik bul": looking for something inside an app is the same few
 * steps everywhere (open it, touch its search, type, search), so it is done on the phone, at once and
 * without the cloud. When an app hides its search somewhere else the cloud goes on from there.
 */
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

    /** The search as a ready note; [PlanNotes.tasksOf] turns it into steps. */
    fun noteOf(r: Request): PlanNotes.Found {
        val pkg = r.app.packageName
        val touch = NoteStep(ActionKind.TAP, pkg, text = SEARCH)
        val steps = listOf(
            NoteStep(ActionKind.OPEN_APP, pkg, appLabel = r.app.label, activity = r.app.activityName),
            touch, touch, // a tab or magnifier first, then the box itself
            NoteStep(ActionKind.TYPE, pkg, fromCommand = true),
        )
        return PlanNotes.Found(PlanNote(emptyList(), null, "${r.app.label} içinde ${r.query} arıyorum.", steps, 0), r.query)
    }

    /** Touches the app's search: the box itself, else what opens it. */
    internal class Opener(private val pkg: String?) : StepPlanner {
        override fun plan(screen: ScreenSnapshot): ScreenAction? {
            val app = pkg ?: screen.frontPackage() ?: return null
            val all = screen.elements.filter { it.enabled && !it.secret && it.packageName == app }
            val e = all.firstOrNull { SearchField.isField(it, screen) } ?: all.filter { it.clickable && !it.selected && saysSearch(it) }.maxByOrNull { it.bounds.width } ?: return null
            return ScreenAction.Tap(ElementRef.of(e))
        }

        private fun saysSearch(e: ScreenElement): Boolean {
            val words = TurkishText.tokens(e.label.orEmpty())
            if (words.any { it in OTHER_SEARCH }) return false
            return SearchField.isOpener(e) || (words.size in 1..MAX_LABEL_WORDS && words.any { it in SEARCH_WORDS })
        }
    }

    private val PHOTOS = Regex("^(fotograflar|resimler|galeri)(im|imiz|in)?(da|de|den|dan|in icinde)$")
    internal const val SEARCH = "search"
    private const val MAX_QUERY = 80
    private const val MAX_APP_WORDS = 5
    private const val MAX_LABEL_WORDS = 6
    private val IN_APP = Regex("(\\s+uygulamas[ıi]n)?['’]?[dt][ae]n?$", RegexOption.IGNORE_CASE)
    private val POLITE = setOf("lutfen", "bana", "bir", "hadi", "haydi", "misin", "musun", "misiniz", "musunuz", "simdi", "hemen", "hey", "yardimci", "istiyorum")
    private val SEARCH_WORDS = setOf("ara", "arayin", "arama", "kesfet", "search", "find")
    private val OTHER_SEARCH = setOf("sesli", "sesle", "ses", "voice", "mikrofon", "kamera", "kamerayla", "gorsel", "gorselle", "fotograf", "temizle", "sil", "clear", "gecmisi", "gecmis", "filtre", "kaydet")
}
