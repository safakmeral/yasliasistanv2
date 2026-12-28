package tr.yasliasistan.core.llm

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.masking.PersonalApps
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.text.TurkishText

/**
 * "Ayarlar, Pil, Pil kullanımı": the model knows the names of the menus, so it may give the whole way at once instead
 * of being asked on every page. The name is looked for on the live page (the task runner scrolls); when it is not
 * there, the job goes on with a new plan from where it is. Never among people's rows and never a button that sends or
 * calls: those are only touched on a page the model has seen.
 */
internal class NamedTap(name: String, /** What the user said: a setting it does not name is left for a step that asks. */ private val command: String? = null) : StepPlanner {
    private val wanted = TurkishText.normalize(name)
    private val words = TurkishText.tokens(name)

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val front = screen.frontPackage() ?: return null
        if (PersonalApps.reachesPeople(front)) return null
        val all = screen.elements.filter { it.packageName == front && it.enabled && !it.secret && !it.editable && it.clickable && !it.label.isNullOrBlank() }
        val found = all.firstOrNull { title(it) == wanted } ?: all.filter { near(it) }.singleOrNull() ?: all.filter { alike(it) }.singleOrNull()
        return found?.takeIf { command == null || UnaskedChange.of(it, screen, command) == null }?.let { ScreenAction.Tap(ElementRef.of(it)) }
    }

    private fun title(e: ScreenElement) = TurkishText.normalize(e.label.orEmpty().substringBefore(','))

    /** "Pil ve cihaz bakımı" for "Pil": the only row that begins with the name. */
    private fun near(e: ScreenElement): Boolean {
        val have = TurkishText.tokens(title(e))
        return words.isNotEmpty() && have.size <= words.size + 3 && have.take(words.size) == words
    }

    /** The same menu under a slightly other name: "Yazı tipi ve boyutu" for "Yazı tipi boyutu ve stili". */
    private fun alike(e: ScreenElement): Boolean {
        val have = TurkishText.tokens(title(e)).filter { it != "ve" }.toSet()
        val want = words.filter { it != "ve" }.toSet()
        val shared = want.count { w -> have.any { PlanNotes.sameWord(it, w) } }
        return shared >= 2 && (shared == have.size || shared * 4 >= want.size * 3)
    }

    /** Writes into the box that the touch before it opened ("Ara" and then the words), without asking in between. */
    internal class Typing(private val text: String) : StepPlanner {
        override fun plan(screen: ScreenSnapshot): ScreenAction? {
            val front = screen.frontPackage() ?: return null
            val boxes = screen.elements.filter { it.editable && !it.secret && it.enabled && it.packageName == front }
            // Where a box may be somebody's message, only a search box is written into.
            val box = boxes.firstOrNull { tr.yasliasistan.core.screen.SearchField.isField(it, screen) }
                ?: if (PersonalApps.reachesPeople(front)) null else boxes.firstOrNull { it.focused } ?: boxes.singleOrNull()
            return box?.let { ScreenAction.TypeText(ElementRef.of(it), text) }
        }
    }

    companion object {
        /** Stands in the plan until the box is there. */
        fun typing(text: String) = ScreenAction.TypeText(ElementRef(0, ElementRole.TEXT_FIELD, null, Bounds(0, 0, 0, 0), -1, null), text)

        private val NEVER = Regex("\\b(ara|call|gonder\\w*|send|sil|kaldir|sifirla\\w*|satin al|ode|onayla|paylas|cikis yap|oturumu kapat|bicimlendir)\\b")

        /** "Ara" as a menu name is the app's own search; it is opened only to write into it, never on a page of people. */
        fun isSearch(name: String) = TurkishText.normalize(name) in setOf("ara", "arama", "arama yap", "search", "arama cubugu", "arama kutusu")

        fun allows(name: String): Boolean = isSearch(name) || name.length in 2..40 && !NEVER.containsMatchIn(TurkishText.normalize(name))

        /** Stands in the plan until the real element is found. */
        fun action(name: String) = ScreenAction.Tap(ElementRef(0, ElementRole.LIST_ITEM, name, Bounds(0, 0, 0, 0), -1, null))
    }
}
