package tr.yasliasistan.speech.ears

import tr.yasliasistan.core.dialog.UtteranceEnd
import tr.yasliasistan.core.wake.WakePhrase
import java.util.Locale

/** What one recognizer made of the turn. */
sealed interface Ear {
    data object Waiting : Ear

    /** Off, failed, too late, or it heard no words. */
    data object Silent : Ear

    data class Said(val text: String) : Ear {
        override fun toString() = "Said(<${text.length} chars>)"
    }
}

/**
 * Up to three recognizers hear the same sentence: the phone's own (it also tells when the user is done), the
 * small Turkish model on the phone, and, when the user allowed it, the large one on the internet.
 *
 * - The two on the phone agree: that is it, at once; nothing is waited for.
 * - They differ: the large one decides, if it answers in time; the others stay as other guesses.
 * - Heard by one of them only: used, but asked back before anything is done ([Pick.unsure]).
 *
 * Pure logic.
 */
object EarJudge {

    class Pick(val text: String?, val others: List<String>, val unsure: Boolean, val by: String)

    /** Null: wait. [phoneOthers]: next guesses of the phone's recognizer; [phoneFinal]: its words were final. */
    fun pick(phone: String?, phoneFinal: Boolean, phoneOthers: List<String>, small: Ear, large: Ear): Pick? {
        val s = (small as? Ear.Said)?.text
        val l = (large as? Ear.Said)?.text
        if (phone != null && s != null && same(phone, s)) return Pick(tidier(phone, s), others(phone, listOf(l) + phoneOthers), unsure = false, by = "both")
        if (l != null) {
            val alone = phone == null && (s == null || !same(s, l))
            if (alone && small == Ear.Waiting) return null
            return Pick(l, others(l, listOf(s, phone) + phoneOthers), unsure = alone, by = "large")
        }
        if (large == Ear.Waiting || small == Ear.Waiting) return null
        return when {
            // Measured with recordings on the phone: where the two differ, the phone's own is right more often.
            phone != null -> Pick(phone, others(phone, listOf(s) + phoneOthers), unsure = !phoneFinal && s == null, by = "phone")
            s != null -> Pick(s, emptyList(), unsure = true, by = "small alone")
            else -> Pick(null, emptyList(), unsure = false, by = "none")
        }
    }

    /**
     * The turn need not wait for the slowest recognizer (the phone's own is often a second behind): the user paused
     * after a sentence that sounds whole, and either a second recognizer heard the same or the phone [knows] it as a
     * harmless command. [phone] may lag behind, but must not say something else.
     */
    fun settled(small: String, knows: Boolean, phone: String?, large: String?): Boolean {
        if (small.isBlank() || UtteranceEnd.waitMs(small) > UtteranceEnd.COMPLETE_MS) return false
        // "Riva saat kaç": how each of them spells our own name does not matter.
        fun bare(t: String) = key(WakePhrase.after(t)?.takeIf { it.isNotBlank() } ?: t)
        val said = bare(small)
        val p = phone?.takeIf { it.isNotBlank() }?.let(::bare)
        if (large != null && said == bare(large) || said == p) return true
        return knows && large == null && (p == null || said.startsWith(p) || WakePhrase.after(phone.orEmpty())?.isBlank() == true)
    }

    /** The one with marks and capitals reads better in a message. */
    private fun tidier(a: String, b: String) = if (b.any { it == ',' || it == '?' || it == '.' } && b.first().isUpperCase()) b else a

    private fun others(chosen: String, all: List<String?>): List<String> {
        val seen = hashSetOf(key(chosen))
        return all.filterNotNull().filter { it.isNotBlank() && seen.add(key(it)) }.take(MAX_OTHERS)
    }

    fun same(a: String, b: String) = key(a) == key(b)

    private val turkish: Locale = Locale.forLanguageTag("tr")

    /** Marks, capitals, spaces and digits do not count: "saat 15.30'da" is "saat on beş otuzda". */
    private fun key(text: String) = NUMBER.replace(text.lowercase(turkish)) { inWords(it.value.toInt()) }.filter { it.isLetterOrDigit() }

    private val NUMBER = Regex("\\d{1,4}")
    private val ones = listOf("", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
    private val tens = listOf("", "on", "yirmi", "otuz", "kırk", "elli", "altmış", "yetmiş", "seksen", "doksan")

    private fun inWords(n: Int): String = when {
        n == 0 -> "sıfır"
        n < 100 -> tens[n / 10] + ones[n % 10]
        n < 1000 -> (if (n / 100 > 1) ones[n / 100] else "") + "yüz" + if (n % 100 > 0) inWords(n % 100) else ""
        else -> (if (n / 1000 > 1) inWords(n / 1000) else "") + "bin" + if (n % 1000 > 0) inWords(n % 1000) else ""
    }

    private const val MAX_OTHERS = 6
}
