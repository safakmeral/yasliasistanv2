package tr.yasliasistan.core.brain

import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.TextKind

/**
 * Where a job on the screen has been, what was tried there and what came of it. A person knows "I have been here and
 * that button led nowhere"; the model sees each screen as if for the first time, so it is told. The same thing on a
 * screen that has not changed is not done a third time, whatever the model says: that is what a loop is.
 */
internal class JobMap(private val numbers: PrivateNumbers) {
    class Tried(val what: String) {
        var times = 0
        var came = ""
    }

    private class Place(val name: String, val app: String, val marks: Set<String>, var shown: String) {
        val tried = LinkedHashMap<String, Tried>()
        val title get() = "\"$name\" ($app)"
    }

    private val places = ArrayList<Place>()
    private var here: Place? = null
    private var state = 0

    /** What was done on the screen before and waits for the screen after it. */
    private var pending: Pair<Place, Tried>? = null
    private val spent = HashMap<String, Int>()

    /** The screen as it is now; [shown] is its text. */
    fun arrive(screen: ScreenSnapshot, app: String, shown: String) {
        val marks = marks(screen)
        val now = places.filter { it.app == app }.maxByOrNull { alike(it.marks, marks) }?.takeIf { alike(it.marks, marks) >= SAME }
            ?: Place(nameOf(screen, app), app, marks, shown).also { places += it }
        val before = state
        now.shown = shown
        state = (app + shown.lines().joinToString("\n") { it.substringAfter(' ') }.replace(DIGITS, "#")).hashCode()
        pending?.let { (from, tried) ->
            tried.came = if (from !== now) "${now.title} açıldı" else if (state == before) "hiçbir şey değişmedi" else "aynı ekranda bir şey değişti"
            // It did something here and may well be wanted once more: the next key, the next row.
            if (from === now && state != before) spent.remove(key(before, tried.what))
        }
        pending = null
        here = now
    }

    /** Null = may be done; otherwise what came of it the times before. */
    fun spent(what: String): Tried? = here?.tried?.get(what)?.takeIf { (spent[key(state, what)] ?: 0) >= MOST }

    /** True when the very same thing was already done on this very screen. */
    fun did(what: String): Boolean {
        val now = here ?: return false
        val tried = now.tried.getOrPut(what) { Tried(what) }.also { it.times++ }
        pending = now to tried
        return spent.merge(key(state, what), 1, Int::plus)!! > 1
    }

    /** The user has told something new: what led nowhere before may be right now. */
    fun forgive() = spent.clear()

    /** For the next step: only what was tried on the screen in front. */
    fun here(): String = here?.tried?.values?.joinToString("\n", transform = ::line).orEmpty()

    /** For thinking it all over: every screen seen, what it holds and what was tried there, the latest last. */
    fun all(): String = places.takeLast(MOST_PLACES).joinToString("\n\n") { p ->
        "${if (p === here) "ŞU ANKİ EKRAN" else "EKRAN"} ${p.title}\n${p.shown.take(if (p === here) LONG else SHORT)}\nBurada denenenler: " +
            if (p.tried.isEmpty()) "yok" else "\n" + p.tried.values.joinToString("\n", transform = ::line)
    }

    private fun line(t: Tried) = "- ${t.what}" + (if (t.times > 1) " (${t.times} kez)" else "") + if (t.came.isEmpty()) "" else " → ${t.came}"

    private fun key(state: Int, what: String) = "$state $what"

    private fun nameOf(s: ScreenSnapshot, app: String) =
        (s.elements.firstOrNull { it.heading && !it.label.isNullOrBlank() } ?: s.elements.firstOrNull { !it.actionable && !it.label.isNullOrBlank() })
            ?.label?.let { numbers.hide(it).take(NAME) } ?: app

    /** What stays while the contents change: the names of the buttons, not the rows of a list. */
    private fun marks(s: ScreenSnapshot) = s.elements.filter { it.textKind != TextKind.LIST_CONTENT && it.textKind != TextKind.USER_INPUT }
        .mapNotNull { e -> (e.label?.replace(DIGITS, "#") ?: e.viewId)?.take(NAME) }.toSet()

    private fun alike(a: Set<String>, b: Set<String>): Double = if (a.isEmpty() && b.isEmpty()) 1.0 else a.intersect(b).size.toDouble() / a.union(b).size

    private companion object {
        const val MOST = 2
        const val SAME = 0.6
        const val MOST_PLACES = 8
        const val LONG = 6_000
        const val SHORT = 1_500
        const val NAME = 40
        val DIGITS = Regex("\\d+")
    }
}
