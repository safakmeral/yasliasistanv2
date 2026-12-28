package tr.yasliasistan.core.brain

import tr.yasliasistan.core.contacts.ContactName
import tr.yasliasistan.core.text.TurkishText

/**
 * Saved names that sound like the spoken one, best first. It does not decide who is meant: the model, which knows
 * the whole conversation, chooses from the list. So nothing is lost to a rule, whether a name is written in one
 * word or two, misheard by a letter, or carries a surname or a place.
 */
object NameSearch {
    data class Hit(val contact: ContactName, /** 1 = the same name. */ val closeness: Double) {
        override fun toString() = "Hit(${contact.id})"
    }

    fun find(spoken: String, all: List<ContactName>, most: Int = 6): List<Hit> {
        val wanted = sound(spoken)
        if (wanted.isEmpty()) return emptyList()
        val words = TurkishText.tokens(spoken).map(::sound).filter(String::isNotEmpty)
        val hits = all.mapNotNull { c ->
            val parts = TurkishText.tokens(c.displayName).map(::sound).filter(String::isNotEmpty)
            if (parts.isEmpty()) return@mapNotNull null
            val whole = alike(wanted, parts.joinToString(""))
            // Any run of the saved words against the whole of what was said: "Emir Can" in "Emircan Yılmaz".
            val runs = parts.indices.flatMap { i -> (i until parts.size).map { j -> parts.subList(i, j + 1).joinToString("") } }
            val run = runs.maxOf { alike(wanted, it) }
            // One word of what was said: "Ayşe teyze" said, "Ayşe Yılmaz" saved. A word that only sounds a little like it says nothing.
            val said = words.maxOf { w -> runs.maxOf { alike(w, it) } }.takeIf { it >= SURE } ?: 0.0
            val score = maxOf(whole, run * 0.95, said * PART)
            if (score < ENOUGH) null else Hit(c, if (whole >= 1.0) 1.0 else minOf(score, 0.99))
        }.sortedByDescending { it.closeness }
        val best = hits.firstOrNull()?.closeness ?: return emptyList()
        return hits.filter { it.closeness >= best - SPREAD || it.closeness >= SURE }.distinctBy { it.contact.displayName }.take(most)
    }

    /** Letters that sound alike become one, so that a recognizer's spelling does not matter. */
    private fun sound(text: String): String = TurkishText.normalize(text).filter(Char::isLetterOrDigit)
        .map { ALIKE[it] ?: it }.joinToString("").replace(Regex("(.)\\1+"), "$1")

    private val ALIKE = mapOf('b' to 'p', 'd' to 't', 'c' to 's', 'j' to 's', 'z' to 's', 'g' to 'k', 'q' to 'k', 'v' to 'f', 'w' to 'f', 'm' to 'n')

    private fun alike(a: String, b: String): Double {
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 0.0
        return 1.0 - distance(a, b).toDouble() / longest
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    private const val ENOUGH = 0.7
    private const val SURE = 0.9
    private const val PART = 0.75
    private const val SPREAD = 0.25
}
