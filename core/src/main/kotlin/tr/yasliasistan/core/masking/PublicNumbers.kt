package tr.yasliasistan.core.masking

/**
 * Numbers that say nothing about the user (docs/MASKELEME.md §5.1): the year in a question about the world ("1923'te
 * ne oldu") and the numbers of a sum ("1250 çarpı 18 kaç eder"). Without them the answer can only be a guess. One word
 * that smells of a code, an account, an address or a birthday, and every number stays hidden. The final audit runs the
 * same rule on the same words, so both agree.
 */
internal class PublicNumbers(private val ctx: MaskContext) {
    private val words = ctx.tokens.map { it.fold }
    private val said = words.joinToString(" ")
    private val private = words.any { w -> PRIVATE_STEMS.any(w::startsWith) || w in PRIVATE_WORDS }
    private val sum = SUM.containsMatchIn(said)

    /** [digits]: the number; [valueEnd]: where it ends in the text; [ending]: a case ending grown together with it. */
    fun has(digits: String, valueEnd: Int, ending: String?): Boolean {
        if (private || digits.length > MAX_DIGITS) return false
        return sum || (digits.toInt() in YEARS && isYear(valueEnd, ending))
    }

    private fun isYear(valueEnd: Int, ending: String?): Boolean {
        val i = ctx.tokenized.tokenAt(valueEnd - 1)
        val token = ctx.tokens.getOrNull(i) ?: return false
        val suffix = TurkishFold.lower(ending ?: ctx.text.substring(token.baseEnd, token.coreEnd)).trim('\'', '’')
        return suffix in WHEN || ctx.tokens.getOrNull(i + 1)?.fold.orEmpty().let { it.startsWith("yil") || it.startsWith("sene") }
    }

    private companion object {
        const val MAX_DIGITS = 9
        val YEARS = 1000..2100
        val WHEN = setOf("de", "da", "te", "ta", "den", "dan", "ten", "tan")
        val SUM = Regex("\\b(carpi|arti|eksi|bolu|yuzde\\w*|karesi\\w*|karekok\\w*|kac (eder|yapar|dolar|euro|avro|sterlin|lira|tl|metre|santim\\w*|kilometre|mil|kilo\\w*|gram|litre|saat|dakika|gun|hafta|ay|yil)\\w*)\\b")
        val PRIVATE_STEMS = listOf(
            "sifre", "parola", "kod", "pin", "kart", "hesap", "hesab", "iban", "kimlik", "numara", "telefon", "dogdu", "dogum", "maas", "borc",
            "mahalle", "sokak", "sokag", "cadde", "daire", "kapi", "plaka", "abone", "musteri", "fatura", "gonder", "mesaj", "ode", "yatir", "havale",
        )
        val PRIVATE_WORDS = setOf("tc", "no", "eft", "ayliğim", "ayligim")
    }
}
