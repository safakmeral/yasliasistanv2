package tr.yasliasistan.core.masking

/**
 * The words of the user's own command that were sent in the clear (a name, number or address in it was
 * replaced by a placeholder and is not here). A screen text made only of these words tells the cloud
 * nothing it was not told already, so it may stay readable: after "indirilenler klasörünü aç" the folder
 * "İndirilenler" is no secret, and without its name the model cannot find it.
 */
internal class SaidWords(masked: String) {
    private val words: List<String> = masked.replace(PLACEHOLDER, " ").let(::split).filter { it.length >= MIN_LENGTH && it !in GLUE }

    val isEmpty: Boolean get() = words.isEmpty()

    /** Every word of [text] was said (Turkish endings may differ). */
    fun coversAll(text: String): Boolean {
        val own = split(text)
        return own.isNotEmpty() && words.isNotEmpty() && own.all(::said)
    }

    /** The said words found in [text], as they are written there; empty when there are none. */
    fun within(text: String): List<String> =
        if (words.isEmpty()) emptyList() else text.split(BREAKS).filter { it.isNotBlank() && said(TurkishFold.fold(it)) }.distinct().take(MAX_SHOWN)

    private fun said(word: String) = words.any { same(it, word) }

    /** Same word up to a Turkish ending: one is the start of the other and at most [MAX_ENDING] letters are added. */
    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        if (short.length < MIN_STEM || long.length - short.length > MAX_ENDING) return false
        // "klasor" / "klasoru", "kitap" / "kitabi": the last letter of the stem may soften.
        return long.startsWith(short) || (short.length > MIN_STEM && long.startsWith(short.dropLast(1)))
    }

    private fun split(s: String) = TurkishFold.fold(s).split(BREAKS).filter { it.isNotEmpty() }

    private companion object {
        val PLACEHOLDER = Regex("\\[[A-Z]+_\\d+]")
        val BREAKS = Regex("[^\\p{L}\\p{N}]+")
        const val MIN_LENGTH = 3
        const val MIN_STEM = 4
        const val MAX_ENDING = 5
        const val MAX_SHOWN = 6
        val GLUE = setOf("ve", "ile", "icin", "bana", "benim", "bir", "bunu", "sunu", "lutfen", "soru", "cevap", "var", "yok", "evet", "hayir")
    }
}
