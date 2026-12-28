package tr.yasliasistan.core.masking

/**
 * The texts an app's maker wrote into the app (its string resources), read on the phone. A text on the screen that is
 * among them ("Toplam kullanma süresi") was written by the maker for everybody and hides nothing; everything else on
 * the screen came from somewhere else and is judged by the other rules. Works for every phone and every app.
 * Only hashes are kept; numbers count as one sign, so "%d gün" also covers "7 gün".
 */
class MakerWords(texts: Sequence<CharSequence>) {
    private val hashes: LongArray = texts.mapNotNull { t -> if ('%' in t) template(t.toString()) else t.toString() }
        .map(::key).filter { k -> k.any(Char::isLetter) }.map(::hash).toHashSet().toLongArray().apply { sort() }

    val size: Int get() = hashes.size

    fun has(text: String): Boolean = key(text).let { k -> k.any(Char::isLetter) && java.util.Arrays.binarySearch(hashes, hash(k)) >= 0 }

    private companion object {
        val NUMBER_SLOT = Regex("%(\\d+\\$)?[,0-9]*d")
        val DIGITS = Regex("\\d+")
        val SPACES = Regex("\\s+")

        /** A text with a place for words ("%s ile paylaş") may carry a name: not usable. */
        fun template(t: String): String? = NUMBER_SLOT.replace(t, "0").replace("%%", "٪").takeIf { '%' !in it }?.replace('٪', '%')

        fun key(t: String) = DIGITS.replace(TurkishFold.fold(t.trim().trimEnd('.', ':', '…')), "0").replace(SPACES, " ")

        /** FNV-1a, 64 bit. */
        fun hash(s: String): Long {
            var h = -3750763034362895579L
            for (c in s) h = (h xor c.code.toLong()) * 1099511628211L
            return h
        }
    }
}
