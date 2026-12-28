package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The [n]th (from 0) result of a search page or story of a news page: a title that can be touched. Paid places are
 * passed over: "ilk sonucu aç" never means an advertisement.
 */
class ResultPick(private val n: Int) : StepPlanner {
    override fun plan(screen: ScreenSnapshot): ScreenAction? = results(screen).getOrNull(n)?.let { ScreenAction.Tap(ElementRef.of(it), touch = true) }

    fun results(screen: ScreenSnapshot): List<ScreenElement> {
        val own = screen.elements.filter { it.packageName != "com.android.systemui" }
        val width = own.maxOfOrNull { it.bounds.right } ?: return emptyList()
        val titles = own.filter { it.heading && !it.editable && it.bounds.height >= MIN_HEIGHT && it.label.orEmpty().trim().length >= MIN_TITLE &&
            // The name of the site itself is a heading too, but a small one in the corner.
            (!it.clickable || it.bounds.right - it.bounds.left >= width * 45 / 100) }
        val paid = own.filter { isPaid(it.label.orEmpty()) }
        val out = ArrayList<ScreenElement>()
        titles.forEachIndexed { i, t ->
            // The mark stands above the title or beside it, but below the title before and above the one after.
            val from = titles.getOrNull(i - 1)?.let { it.bounds.top + it.bounds.height } ?: Int.MIN_VALUE
            val to = titles.getOrNull(i + 1)?.bounds?.top ?: Int.MAX_VALUE
            // "Hide ad" closes the paid part; what follows is a result.
            val marks = paid.filter { it.bounds.top in from until to && !(it.bounds.top < t.bounds.top && ENDS.containsMatchIn(norm(it))) }
            if (marks.any { it.bounds.top <= t.bounds.top + t.bounds.height } || marks.any { ENDS.containsMatchIn(norm(it)) }) return@forEachIndexed
            val touch = if (t.clickable) t else own.filter { it.clickable && it.bounds.holds(t) }.minByOrNull { it.bounds.height } ?: return@forEachIndexed
            if (out.none { it.id == touch.id }) out += touch
        }
        if (own.any { SEARCH.containsMatchIn(norm(it)) }) return out
        // The front page of a paper shows its stories as large tiles, with or without headings.
        val tiles = own.filter { e ->
            val label = norm(e)
            e.clickable && !e.editable && e.bounds.right - e.bounds.left >= width * 45 / 100 && e.bounds.height in width / 12..width * 2 &&
                label.length >= STORY && label.count { it == ' ' } >= STORY_WORDS && !NO_STORY.containsMatchIn(label) && !isPaid(e.label.orEmpty())
        }
        val all = (out + tiles).distinctBy { it.id }
        return all.filterNot { a -> all.any { b -> b !== a && b.bounds != a.bounds && b.bounds.holds(a) } }.sortedBy { it.bounds.top }
    }

    private fun tr.yasliasistan.core.screen.Bounds.holds(t: ScreenElement) = left <= t.bounds.left && right >= t.bounds.right && top <= t.bounds.top && top + height >= t.bounds.top + t.bounds.height

    private fun norm(e: ScreenElement) = TurkishText.normalize(e.label.orEmpty())
    private fun isPaid(label: String) = label.length <= MAX_MARK && PAID.containsMatchIn(TurkishText.normalize(label))

    private companion object {
        val PAID = Regex("\\bads?\\b|\\bsponsor|\\breklam")
        val ENDS = Regex("^(hide|gizle)|gizle$")
        val SEARCH = Regex("^(about this result|bu sonuc hakkinda|search results|arama sonuclari|web results|web sonuclari)")
        val NO_STORY = Regex("\\bcerez|\\bcookie|aydinlatma|gizlilik|kosullar|uygulamasi(ni)? indir")
        const val STORY = 22
        const val STORY_WORDS = 3
        const val MIN_TITLE = 12
        const val MAX_MARK = 32
        const val MIN_HEIGHT = 30
    }
}
