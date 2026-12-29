package tr.yasliasistan.core.brain

import tr.yasliasistan.core.text.TurkishText

/**
 * Takes out of a text what belongs to the user: numbers, addresses, names from the address book, what was dictated.
 * For texts that are kept for later or that leave as a search on the internet. [people] are single words, normalized.
 */
class Personal(private val people: Set<String>) {

    /** [given]: texts of this job that the user dictated. */
    fun strip(text: String, given: Collection<String> = emptyList()): String {
        var t = PrivateNumbers.NAME.replace(PrivateNumbers().hide(MAIL.replace(text, "(adres)")), "(numara)")
        given.filter { it.length > 2 }.sortedByDescending { it.length }.forEach { t = t.replace(it, "(metin)", ignoreCase = true) }
        t = DIGITS.replace(QUOTED.replace(t, "(metin)"), "(numara)")
        return WORD.replace(t) { m -> if (m.value[0].isUpperCase() && isPerson(m.value)) "(kişi)" else m.value }
    }

    private fun isPerson(word: String): Boolean {
        val w = TurkishText.normalize(word)
        return w in people || w.length > 3 && people.any { it.length > 2 && TurkishText.isStemWithSuffix(w, it) }
    }

    private companion object {
        val MAIL = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
        val QUOTED = Regex("[\"“”«]([^\"“”»]{2,})[\"“”»]")
        val DIGITS = Regex("\\d(?:[ .\\-]?\\d){3,}")
        val WORD = Regex("\\p{L}+(?:['’]\\p{L}+)?")
    }
}
