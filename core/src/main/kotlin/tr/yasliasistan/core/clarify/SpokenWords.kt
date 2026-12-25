package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.text.TurkishText

/**
 * The words of a command as they were said together with their normalized form, so a rule can match
 * on "taksim" and still hand "Taksim" to the map. Kept in memory for one decision; never logged.
 */
internal class SpokenWords private constructor(val words: List<Word>) {

    /** [raw] without surrounding punctuation; [norm] may hold a space ("wi fi", "7 00"). */
    class Word(val raw: String, val norm: String) {
        /** The word without an apostrophe ending: "Taksim'e" -> "Taksim". */
        val stem: String get() = raw.substringBefore('\'').substringBefore('’')

        /** The case ending after an apostrophe, normalized; "" = none written. */
        val ending: String
            get() = raw.indexOfFirst { it == '\'' || it == '’' }.let { if (it < 0) "" else TurkishText.normalize(raw.substring(it + 1)) }
    }

    override fun toString() = "SpokenWords(${words.size})"

    companion object {
        private val edges = Regex("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$")

        fun of(text: String): SpokenWords = SpokenWords(
            text.trim().split(Regex("\\s+")).mapNotNull { piece ->
                val raw = piece.replace(edges, "")
                val norm = TurkishText.normalize(raw)
                if (norm.isEmpty()) null else Word(raw, norm)
            },
        )
    }
}
