package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.decision.StoreDeed
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * Finds the wanted app in the store's result list and presses its own "Yükle" (or "Güncelle"). A result is told by
 * the name its card begins with, never by its place: the first card is often an advert for another app. A button
 * that shows a price is never pressed.
 */
class StoreSteps(name: String, private val deed: StoreDeed) : StepPlanner {
    enum class Found { NOTHING, READY, INSTALLED, COSTS, OTHER_NAME }

    @Volatile
    var found = Found.NOTHING
        private set

    private val wanted = TurkishText.tokens(name).filter { it.length > 1 || it.all(Char::isDigit) }
    private var opened = false

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val all = screen.elements.filter { it.packageName == STORE && it.enabled }
        val width = screen.elements.maxOfOrNull { it.bounds.right } ?: return null
        val cards = all.filter { it.clickable && !it.editable && it.bounds.width > width * 2 / 3 && it.bounds.height > width / 10 }.sortedBy { it.bounds.top }
        val mine = cards.firstOrNull { isWanted(it.label) }
        val inside = if (mine != null) all.filter { it !== mine && within(it, mine) } else if (opened || all.any { !it.clickable && isWanted(it.label) }) all.filter { it.bounds.width < width || isWord(it, GET) } else emptyList()
        press(inside)?.let { return it }
        if (found == Found.INSTALLED || found == Found.COSTS) return ScreenAction.Done
        if (mine != null && !opened) {
            opened = true
            return ScreenAction.Tap(ElementRef.of(mine))
        }
        if (cards.isNotEmpty() && mine == null && all.any { isWord(it, GET) }) found = Found.OTHER_NAME
        return null
    }

    private fun press(buttons: List<ScreenElement>): ScreenAction? {
        val wantedWords = if (deed == StoreDeed.INSTALL) GET else RENEW
        buttons.firstOrNull { it.clickable && isWord(it, wantedWords) }?.let {
            found = Found.READY
            return ScreenAction.Tap(ElementRef.of(it))
        }
        if (buttons.any { it.clickable && (isWord(it, OPEN) || deed == StoreDeed.INSTALL && isWord(it, RENEW)) }) found = Found.INSTALLED
        else if (buttons.any { it.clickable && PRICE.containsMatchIn(it.label.orEmpty()) && it.label.orEmpty().length < 40 }) found = Found.COSTS
        return null
    }

    /** The pressed button has turned into something else ("İptal", "%12", "Aç"). */
    fun started(screen: ScreenSnapshot): Boolean {
        val words = screen.elements.filter { it.packageName == STORE }
        return words.any { isWord(it, RUNNING) || TurkishText.normalize(it.label.orEmpty()).let { l -> "bekleniyor" in l || "indiriliyor" in l || "yukleniyor" in l } }
    }

    private fun isWord(e: ScreenElement, words: Set<String>) = TurkishText.normalize(e.label.orEmpty().substringBefore(',')).trim() in words

    private fun within(e: ScreenElement, card: ScreenElement) = e.bounds.centerY in card.bounds.top..card.bounds.bottom

    /** "subway surf" is "Subway Surfers SYBO Games ..."; the words stand at the beginning of the card. */
    private fun isWanted(label: String?): Boolean {
        if (wanted.isEmpty()) return false
        val head = TurkishText.tokens(label ?: return false).take(wanted.size + 2)
        return wanted.all { w -> head.any { h -> h == w || (w.length >= 4 && (h.startsWith(w) || w.startsWith(h) && h.length >= 4)) || near(h, w) } } ||
            head.joinToString("").startsWith(wanted.joinToString(""))
    }

    /** One letter off, as the recognizer writes foreign names. */
    private fun near(a: String, b: String): Boolean {
        if (minOf(a.length, b.length) < 5 || kotlin.math.abs(a.length - b.length) > 1) return false
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length] <= 1
    }

    companion object {
        const val STORE = "com.android.vending"
        private val GET = setOf("yukle", "install", "al", "indir")
        private val RENEW = setOf("guncelle", "update")
        private val OPEN = setOf("ac", "oyna", "open", "play")
        private val RUNNING = setOf("iptal", "iptal et", "cancel", "ac", "oyna")
        private val PRICE = Regex("[₺$€]|\\bTL\\b|\\bTRY\\b")
    }
}
