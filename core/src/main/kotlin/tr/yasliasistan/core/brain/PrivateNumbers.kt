package tr.yasliasistan.core.brain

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
            when (NumberRules.kindOf(digits)) {
                NumberKind.TEL -> if (digits.startsWith("444")) m.value else name("TEL", NumberRules.phoneKey(digits)!!)
                NumberKind.TCKN -> name("TCKN", digits)
                NumberKind.KART -> name("KART", digits)
                null -> m.value
            }
        }
    }

    /** The name of the phone number of this job, when there is just one. */
    fun given(): String? = real.keys.singleOrNull { it.startsWith("[TEL") }

    /** Puts the real numbers back; stays on the phone. */
    fun show(text: String): String = real.entries.fold(text) { s, (name, value) -> s.replace(name, value) }

    /** [text] is a phone number that nobody in this job has mentioned: the model made it up. */
    fun invented(text: String): Boolean {
        val key = NumberRules.phoneKey(text.filter(Char::isDigit))?.takeIf { it.length == 10 && text.none(Char::isLetter) } ?: return false
        return key !in real.values
    }

    private fun name(kind: String, value: String): String = names.getOrPut("$kind$value") {
        "[${kind}_${real.keys.count { it.startsWith("[$kind") } + 1}]".also { real[it] = value }
    }

    companion object {
        /** How many digits a phone number in [text] has that is a digit short or long; null = none is. */
        fun misheard(text: String): Int? = (MOBILE.findAll(text) + if ("numara" in text.lowercase()) BEGUN.findAll(text) else emptySequence()).map { m -> m.value.filter(Char::isDigit) }
            .firstOrNull { (it.startsWith("05") || it.length == 9 || it.length == 11) && NumberRules.kindOf(it) == null }?.length

        private val BEGUN = Regex("(?<![\\p{L}\\p{N}.])05\\d?(?![.\\p{N}])")
        private val MOBILE = Regex("(?<![\\p{L}\\p{N}])0? ?5\\d{2}(?:[ .\\-]?\\d)*(?![\\p{L}\\p{N}])")

        val NAME = Regex("\\[(?:TEL|TCKN|KART|IBAN)_\\d+]")
        private val RUN = Regex("(?<![\\p{L}\\p{N}])\\+?\\(?\\d(?:[ .\\-/()]{0,2}\\d){6,18}(?![\\p{L}\\p{N}])")
        private val IBAN = Regex("(?i)(?<![\\p{L}\\p{N}])tr\\d{2}(?: ?\\d){22}(?!\\d)")
    }
}
