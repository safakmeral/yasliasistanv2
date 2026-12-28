package tr.yasliasistan.core.brain

import tr.yasliasistan.core.masking.MaskCategory
import tr.yasliasistan.core.masking.NumberRules

/**
 * Phone, card, identity and account numbers of one job: the agent sees `[TEL_1]`, the phone types the real one.
 * The same number gets the same name however it is written, so "555 111 22 33" in a box is seen to be the wanted
 * number, and half of it is seen to be not. Everything else stays readable: an agent that sees only
 * placeholders cannot find its way.
 */
class PrivateNumbers {
    private val real = LinkedHashMap<String, String>()
    private val names = HashMap<String, String>()

    fun hide(text: String): String {
        val noIban = IBAN.replace(text) { m -> name("IBAN", m.value.replace(" ", "").uppercase()) }
        return RUN.replace(noIban) { m ->
            val digits = m.value.filter(Char::isDigit)
            when (NumberRules.classify(digits, Int.MAX_VALUE)?.first) {
                MaskCategory.TEL -> if (digits.startsWith("444")) m.value else name("TEL", NumberRules.phoneKey(digits)!!)
                MaskCategory.TCKN -> name("TCKN", digits)
                MaskCategory.KART -> name("KART", digits)
                else -> m.value
            }
        }
    }

    /** Puts the real numbers back; stays on the phone. */
    fun show(text: String): String = real.entries.fold(text) { s, (name, value) -> s.replace(name, value) }

    private fun name(kind: String, value: String): String = names.getOrPut("$kind$value") {
        "[${kind}_${real.keys.count { it.startsWith("[$kind") } + 1}]".also { real[it] = value }
    }

    private companion object {
        val RUN = Regex("(?<![\\p{L}\\p{N}])\\+?\\(?\\d(?:[ .\\-/()]{0,2}\\d){6,18}(?![\\p{L}\\p{N}])")
        val IBAN = Regex("(?i)(?<![\\p{L}\\p{N}])tr\\d{2}(?: ?\\d){22}(?!\\d)")
    }
}
