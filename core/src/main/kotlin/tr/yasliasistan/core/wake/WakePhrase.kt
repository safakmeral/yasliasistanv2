package tr.yasliasistan.core.wake

import tr.yasliasistan.core.text.TurkishText

/**
 * "Hey yardımcı" (B8). The small speech model often hears it a little wrong ("hey yardımcım",
 * "ey yardımcı", "heyyardımcı"), so near spellings count; "yardımcı" alone, inside a normal sentence,
 * does not.
 *
 * Measured on the phone: "yardımcı" is nearly always heard right, the short "hey" often is not ("ne",
 * "bey", "her", "eee" or nothing). So when the whole piece is just "yardımcı" with at most one
 * short word before it, it counts as a call too; one more word after it and it does not.
 */
object WakePhrase {
    private const val NAME = "yardimci"
    private val CALLS = setOf("hey", "ey", "hei", "hay", "he", "hey hey", "hej", "ehey", "hep")

    fun heardIn(text: String): Boolean {
        val words = TurkishText.tokens(text)
        if (words.size in 1..2 && isName(words.last()) && (words.size == 1 || words[0].length <= MAX_CALL_LETTERS)) return true
        // The two words run together: "...eyardımcı"
        if (words.size == 1 && words[0].endsWith(NAME) && words[0].length <= NAME.length + MAX_GLUED) return true
        words.forEachIndexed { i, word ->
            // One word: "heyyardimci"
            if (CALLS.any { it.length >= 2 && word.startsWith(it) && isName(word.removePrefix(it)) }) return true
            if (word !in CALLS) return@forEachIndexed
            val next = words.getOrNull(i + 1) ?: return@forEachIndexed
            if (isName(next)) return true
            // Two pieces: "hey yardim ci"
            words.getOrNull(i + 2)?.let { if (it.startsWith("c") && isName(next + it)) return true }
        }
        return false
    }

    /**
     * The words after a call at the start of [text] ("hey yardımcı feneri aç" gives "feneri aç"), an empty
     * text when only the call was said, null when it does not start with one.
     */
    fun after(text: String): String? {
        var rest = text.trim()
        var called = false
        while (true) {
            val next = withoutCall(rest) ?: break
            called = true
            rest = next
        }
        return rest.takeIf { called }
    }

    private fun withoutCall(text: String): String? {
        val raw = text.split(Regex("\\s+")).filter { TurkishText.tokens(it).isNotEmpty() }
        if (raw.isEmpty()) return null
        val words = raw.map { TurkishText.tokens(it).joinToString("") }
        if (words.size <= 2 && heardIn(text)) return ""
        val used = when {
            CALLS.any { it.length >= 2 && words[0].startsWith(it) && isName(words[0].removePrefix(it)) } -> 1
            words[0] in CALLS && isName(words[1]) -> 2
            else -> return null
        }
        if (words[used].startsWith("ol")) return null // "yardımcı ol" is a wish
        return raw.drop(used).joinToString(" ")
    }

    private fun isName(word: String): Boolean =
        word.length in NAME.length - 1..NAME.length + 2 && word.take(2) == NAME.take(2) && distance(word, NAME) <= MAX_ERRORS

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }

    private const val MAX_ERRORS = 2
    private const val MAX_CALL_LETTERS = 5
    private const val MAX_GLUED = 3
}

/** What decides whether the microphone may wait for "Hey yardımcı" right now. */
data class WakeConditions(
    /** The user's own choice; off by default. */
    val enabled: Boolean,
    val micGranted: Boolean,
    val modelReady: Boolean,
    val screenOn: Boolean,
    val batteryPercent: Int,
    val charging: Boolean,
    /** A phone or internet call. */
    val inCall: Boolean,
    /** The assistant is listening, talking or working itself. */
    val assistantBusy: Boolean,
) {
    val mayListen: Boolean
        get() = enabled && micGranted && modelReady && screenOn && !inCall && !assistantBusy &&
            (charging || batteryPercent >= MIN_BATTERY)

    companion object {
        const val MIN_BATTERY = 20
    }
}
