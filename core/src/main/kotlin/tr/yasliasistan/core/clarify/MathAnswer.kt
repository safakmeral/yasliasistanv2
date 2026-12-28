package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.text.TurkishText
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * "12 kere 5 kaç eder", "yüz bölü dört", "1000'in yüzde 20'si", "100'den 35 çıkar": answered at once, on the phone.
 * One sum of two numbers; anything with other words in it is left to the next layer.
 */
internal object MathAnswer {
    private enum class Op(val said: String) { PLUS("artı"), MINUS("eksi"), TIMES("çarpı"), DIVIDE("bölü"), PERCENT("yüzde") }

    private val OPS = mapOf(
        "arti" to Op.PLUS, "eksi" to Op.MINUS, "carpi" to Op.TIMES, "kere" to Op.TIMES, "kez" to Op.TIMES, "defa" to Op.TIMES, "bolu" to Op.DIVIDE,
        "+" to Op.PLUS, "-" to Op.MINUS, "*" to Op.TIMES, "×" to Op.TIMES, "x" to Op.TIMES, "/" to Op.DIVIDE, "÷" to Op.DIVIDE,
    )
    private val LAST = mapOf("cikar" to Op.MINUS, "cikart" to Op.MINUS, "cikarsa" to Op.MINUS, "cikarirsan" to Op.MINUS, "ekle" to Op.PLUS, "eklersem" to Op.PLUS, "topla" to Op.PLUS, "carp" to Op.TIMES, "bol" to Op.DIVIDE)
    private val FILL = setOf("kac", "eder", "ediyor", "yapar", "yapiyor", "hesapla", "hesaplar", "sonucu", "sonuc", "nedir", "ne", "kadar", "kactir", "esittir", "=", "ile", "lira", "liranin", "lirayi", "liraya", "liradan", "tl")
    private val ONES = listOf("sifir", "bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz")
    private val TENS = listOf("on", "yirmi", "otuz", "kirk", "elli", "altmis", "yetmis", "seksen", "doksan")

    /** "Yüzün", "dörde", "ondan": the number in a word with its ending. */
    private val ENDINGS = setOf("e", "a", "i", "u", "ye", "ya", "yi", "yu", "in", "un", "nin", "nun", "den", "dan", "ten", "tan", "si", "u", "nu")
    private fun plain(w: String): String {
        val s = if (w.startsWith("dord")) "dort" + w.drop(4) else w
        val k = (ONES + TENS + listOf("yuz", "bin", "milyon")).filter { s.startsWith(it) }.maxByOrNull { it.length } ?: return w
        return if (s == k || s.drop(k.length) in ENDINGS) k else w
    }

    private class Measure(val said: String, val kind: Int, val size: String, val words: Regex)
    private val measures = listOf(
        Measure("milimetre", 0, "0.001", Regex("milimetre|milim|mm")), Measure("santim", 0, "0.01", Regex("santim|santimetre|cm")), Measure("metre", 0, "1", Regex("metre|m")),
        Measure("kilometre", 0, "1000", Regex("kilometre|km")), Measure("mil", 0, "1609.344", Regex("mil")), Measure("inç", 0, "0.0254", Regex("inc|inch")), Measure("fit", 0, "0.3048", Regex("fit|feet")),
        Measure("miligram", 1, "0.001", Regex("miligram|mg")), Measure("gram", 1, "1", Regex("gram|gr")), Measure("kilo", 1, "1000", Regex("kilo|kilogram|kg")), Measure("ton", 1, "1000000", Regex("ton")), Measure("libre", 1, "453.59237", Regex("libre|pound")),
        Measure("mililitre", 2, "0.001", Regex("mililitre|ml")), Measure("litre", 2, "1", Regex("litre|lt")),
        Measure("saniye", 3, "1", Regex("saniye")), Measure("dakika", 3, "60", Regex("dakika")), Measure("saat", 3, "3600", Regex("saat")), Measure("gün", 3, "86400", Regex("gun")), Measure("hafta", 3, "604800", Regex("hafta")),
        Measure("metrekare", 4, "1", Regex("metrekare")), Measure("dönüm", 4, "1000", Regex("donum")), Measure("hektar", 4, "10000", Regex("hektar")),
    )

    /** "İki kilo kaç gram", "100 kilometre kaç mil". */
    private fun converted(words: List<String>): String? {
        val w = words.filterNot { it in setOf("eder", "yapar", "ediyor", "nedir", "olur") }
        val ask = w.indexOf("kac")
        if (ask < 1 || ask != w.size - 2) return null
        val from = measures.firstOrNull { it.words.matches(w[ask - 1]) } ?: return null
        val to = measures.firstOrNull { it.words.matches(w.last()) && it.kind == from.kind && it !== from } ?: return null
        val n = if (ask == 1) BigDecimal.ONE else number(w.take(ask - 1)) ?: return null
        val r = (n * BigDecimal(from.size)).divide(BigDecimal(to.size), 9, RoundingMode.HALF_UP)
        val short = if (r.abs() < BigDecimal.ONE) r.setScale(4, RoundingMode.HALF_UP) else r.setScale(2, RoundingMode.HALF_UP)
        return "${show(n)} ${from.said}, ${if (short.compareTo(r) != 0) "yaklaşık " else ""}${show(short)} ${to.said} eder."
    }

    fun of(raw: String): String? {
        val spaced = raw.trim().trimEnd('?', '.', '!').replace(Regex("(?<=\\d)['’][a-zçğıöşü]+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("%\\s*(?=\\d)"), "yüzde ").replace(Regex("(?<=[\\d\\s])([+*×÷/=x-])(?=[\\d\\s])"), " $1 ")
        val words = spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { w -> if (w.any(Char::isDigit) || w in OPS || w == "=") w else TurkishText.normalize(w) }
        if (words.none { it in FILL || it in OPS || it in LAST || it == "yuzde" }) return null
        converted(words)?.let { return it }
        var op: Op? = null
        val sides = mutableListOf(mutableListOf<String>())
        var closed = false // "yüz lirayı ...": the first number is said to its end
        for (w in words) {
            val o = OPS[w] ?: if (w == "yuzde" && sides.last().isNotEmpty()) Op.PERCENT else null
            when {
                o != null && (op != null || sides.last().isEmpty()) -> return null
                o != null -> { op = o; sides += mutableListOf<String>() }
                w in FILL -> if (w.startsWith("lira") && w.length > 4) closed = true
                LAST[w] != null && op == null -> op = LAST[w]
                // "Yüz lirayı dörde": the ending closes the first number.
                op == null && sides.size == 1 && sides.last().isNotEmpty() && (closed || plain(sides.last().last()) != sides.last().last()) -> sides += mutableListOf(w)
                // "100'den 35 çıkar": a second figure starts the second number.
                w[0].isDigit() && sides.last().isNotEmpty() -> sides += mutableListOf(w)
                else -> sides.last() += w
            }
        }
        if (op == null || sides.size != 2) return null
        val a = number(sides[0]) ?: return null
        val b = number(sides[1]) ?: return null
        if (op == Op.DIVIDE && b.signum() == 0) return "Sıfıra bölünmez."
        val r = when (op!!) {
            Op.PLUS -> a + b
            Op.MINUS -> a - b
            Op.TIMES -> a * b
            Op.DIVIDE -> a.divide(b, 6, RoundingMode.HALF_UP)
            Op.PERCENT -> (a * b).divide(BigDecimal(100), 6, RoundingMode.HALF_UP)
        }
        val short = r.setScale(2, RoundingMode.HALF_UP)
        val about = if (short.compareTo(r) != 0) "yaklaşık " else ""
        val sum = if (op == Op.PERCENT) "${show(a)} sayısının yüzde ${show(b)} kadarı" else "${show(a)} ${op!!.said} ${show(b)}"
        return "$sum, $about${show(short)} eder."
    }

    private fun show(n: BigDecimal): String {
        val s = n.stripTrailingZeros().toPlainString().replace('.', ',')
        return if (s.startsWith("-")) "eksi " + s.drop(1) else s
    }

    private fun number(words: List<String>): BigDecimal? {
        if (words.size == 1 && words[0][0].isDigit()) {
            val w = words[0]
            return when {
                Regex("\\d{1,3}(\\.\\d{3})+(,\\d+)?").matches(w) -> BigDecimal(w.replace(".", "").replace(',', '.'))
                Regex("\\d{1,12}([.,]\\d{1,6})?").matches(w) -> BigDecimal(w.replace(',', '.'))
                else -> null
            }
        }
        var total = 0L
        var part = 0L
        for (w in words.map(::plain)) {
            when (w) {
                in ONES -> part += ONES.indexOf(w)
                in TENS -> part += (TENS.indexOf(w) + 1) * 10
                "yuz" -> part = maxOf(part, 1) * 100
                "bin" -> { total += maxOf(part, 1) * 1000; part = 0 }
                "milyon" -> { total += maxOf(part, 1) * 1_000_000; part = 0 }
                else -> return null
            }
        }
        return if (words.isEmpty()) null else BigDecimal(total + part)
    }
}
