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
internal class NamedTap(name: String) : StepPlanner {
    private val wanted = TurkishText.normalize(name)
    private val words = TurkishText.tokens(name)

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val front = screen.frontPackage() ?: return null
        if (PersonalApps.holdsPeople(front)) return null
        val all = screen.elements.filter { it.packageName == front && it.enabled && !it.secret && !it.editable && it.clickable && !it.label.isNullOrBlank() }
        val found = all.firstOrNull { title(it) == wanted } ?: all.filter { near(it) }.singleOrNull() ?: all.filter { alike(it) }.singleOrNull()
        return found?.let { ScreenAction.Tap(ElementRef.of(it)) }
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

    companion object {
        private val NEVER = Regex("\\b(ara|call|gonder\\w*|send|sil|kaldir|sifirla\\w*|satin al|ode|onayla|paylas|cikis yap|oturumu kapat|bicimlendir)\\b")

        fun allows(name: String): Boolean = name.length in 2..40 && !NEVER.containsMatchIn(TurkishText.normalize(name))

        /** Stands in the plan until the real element is found. */
        fun action(name: String) = ScreenAction.Tap(ElementRef(0, ElementRole.LIST_ITEM, name, Bounds(0, 0, 0, 0), -1, null))
    }
}
