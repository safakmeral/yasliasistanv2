package tr.yasliasistan.core.wake

import java.util.Locale
import tr.yasliasistan.core.text.TurkishText

/**
 * "Liva": the one word the assistant is called with (27.12.2026; before: "Hey yardımcı"). The small speech
 * model writes it a little differently now and then, so a few spellings that are no Turkish words count too,
 * but only when they are all that was said. "Liva" itself counts at the start of a sentence as well ("Liva,
 * feneri aç"). Inside a sentence ("bizim Liva geldi") and with an ending ("Liva'yı ara": a person) it does not.
 */
object WakePhrase {
    const val WORD = "Liva"

    private val turkish: Locale = Locale.forLanguageTag("tr")
    private val EXACT = setOf("liva", "livaa", "liiva", "livva")

    /** What the small model wrote for a lone "Liva" (docs/olcum/liva-2026-12-27.md); none is a common word. */
    private val NEAR = setOf("leva", "riva", "niva", "lifa", "livia", "livah", "liba", "yiva", "ziva")

    /** Its own name: it does not wake the assistant, but said in front of a command it is no part of the command. */
    private val NAME = setOf("levi", "levy")

    /** Short calls that may stand before it. */
    private val CALLS = setOf("hey", "ey", "hei", "he", "e", "a", "ee", "eee", "bak", "alo", "canim", "kizim")

    fun heardIn(text: String): Boolean {
        val words = wordsOf(text)
        if (words.isEmpty()) return false
        if (words[0] in EXACT) return true
        val rest = words.dropWhile { it in CALLS }
        if (words.size - rest.size > MAX_CALLS) return false
        return rest.firstOrNull() in EXACT || (rest.size == 1 && rest[0] in NEAR) || (rest.size == 2 && rest.all { it in EXACT || it in NEAR })
    }

    /**
     * The words after a call at the start of [text] ("Liva feneri aç" gives "feneri aç"), an empty text when only
     * the call was said, null when it does not start with one.
     */
    fun after(text: String): String? {
        val raw = text.trim().split(SPACES).filter { TurkishText.tokens(it).isNotEmpty() }
        val words = raw.map(::plain)
        var at = 0
        var called = false
        while (at < words.size) {
            var next = at
            while (next < words.size && next - at < MAX_CALLS && words[next] in CALLS) next++
            val word = words.getOrNull(next) ?: break
            if (word !in EXACT && word !in NEAR && word !in NAME) break
            called = true
            at = next + 1
        }
        return if (called) raw.drop(at).joinToString(" ") else null
    }

    private fun wordsOf(text: String) = text.trim().split(SPACES).filter { TurkishText.tokens(it).isNotEmpty() }.map(::plain)

    /** The word without signs around it; an ending after an apostrophe stays, so "Liva'yı" is another word. */
    private fun plain(raw: String): String = raw.lowercase(turkish).trim { !it.isLetterOrDigit() }.replace('ı', 'i').replace('î', 'i').replace('â', 'a').replace('w', 'v')

    private val SPACES = Regex("\\s+")
    private const val MAX_CALLS = 2
}

/** What decides whether the microphone may wait for "Liva" right now. */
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
