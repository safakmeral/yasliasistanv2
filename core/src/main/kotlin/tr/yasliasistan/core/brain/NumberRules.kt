package tr.yasliasistan.core.brain

internal enum class NumberKind { TEL, TCKN, KART }

/** Check digits: tells a phone, card or identity number from any other number. */
internal object NumberRules {

    fun isValidTckn(d: String): Boolean {
        if (d.length != 11 || d[0] == '0' || !d.all { it.isDigit() }) return false
        val n = d.map { it - '0' }
        val odd = n[0] + n[2] + n[4] + n[6] + n[8]
        val even = n[1] + n[3] + n[5] + n[7]
        val c10 = ((odd * 7 - even) % 10 + 10) % 10
        val c11 = (n.take(10).sum()) % 10
        return n[9] == c10 && n[10] == c11
    }

    fun isValidLuhn(d: String): Boolean {
        if (d.isEmpty() || !d.all { it.isDigit() }) return false
        var sum = 0
        d.reversed().forEachIndexed { i, ch ->
            var v = ch - '0'
            if (i % 2 == 1) { v *= 2; if (v > 9) v -= 9 }
            sum += v
        }
        return sum % 10 == 0
    }

    /** Turkish phone number reduced to its 10 national digits, or null. */
    fun phoneKey(d: String): String? {
        if (d.length == 7 && d.startsWith("444")) return d
        val national = when {
            d.length == 14 && d.startsWith("0090") -> d.substring(4)
            d.length == 12 && d.startsWith("90") -> d.substring(2)
            d.length == 11 && d.startsWith("0") -> d.substring(1)
            d.length == 10 -> d
            else -> return null
        }
        return if (national[0] in '2'..'5') national else null
    }

    /** What a run of digits is; null: just a number, it stays readable. */
    fun kindOf(digits: String): NumberKind? = when {
        phoneKey(digits) != null -> NumberKind.TEL
        isValidTckn(digits) -> NumberKind.TCKN
        digits.length in 13..19 && isValidLuhn(digits) -> NumberKind.KART
        else -> null
    }
}
