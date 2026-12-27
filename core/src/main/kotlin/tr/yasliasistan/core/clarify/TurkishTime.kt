package tr.yasliasistan.core.clarify

/** Part of the day said with an hour. */
enum class DayPart { MORNING, NOON, AFTERNOON, EVENING, NIGHT }

/** The day an alarm is for; null fields = not said. [weekdays] with [repeats] = every week. */
internal data class SpokenDay(val offset: Int? = null, val weekdays: Set<Int> = emptySet(), val repeats: Boolean = false)

/**
 * What a command says about time. Either [seconds] ("20 dakika sonra") or [hour]/[minute].
 * [ambiguous]: an hour of 1..12 without a part of the day ("saat yedide").
 * [used]: indices of the tokens that belong to the time, so the rest can become the label.
 */
internal data class SpokenTime(
    val hour: Int? = null,
    val minute: Int = 0,
    val ambiguous: Boolean = false,
    val seconds: Int? = null,
    /** "sonra" was said with [seconds] (a moment from now, not only a length). */
    val fromNow: Boolean = false,
    val day: SpokenDay = SpokenDay(),
    val used: Set<Int> = emptySet(),
)

/**
 * Turkish time expressions (final plan, B2): "yarın sabah yedide", "yedi buçukta", "on beş otuzda",
 * "7.00'de", "sekize çeyrek kala", "yediyi on geçe", "20 dakika sonra", "bir buçuk saat sonra".
 * Tokens are normalized with TurkishText. Pure; it never guesses morning or evening.
 */
internal object TurkishTime {

    private val units = listOf("bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz")
    private val tens = listOf("on", "yirmi", "otuz", "kirk", "elli")

    /** Case endings after a spoken number, by meaning. */
    private val locative = setOf("de", "da", "te", "ta", "nda", "nde", "deki", "daki", "teki", "taki")
    private val dative = setOf("e", "a", "ye", "ya", "ne", "na")
    private val accusative = setOf("i", "u", "yi", "yu", "ni", "nu")
    private val others = setOf("den", "dan", "ten", "tan", "lik", "luk", "in", "un", "nin", "nun", "ncu", "nci")

    /** Number words with an ending that is far more often another word ("ona mesaj at", "altında"). */
    private val slippery = setOf("ona", "onu", "onda", "ondan", "onun", "biri", "birine", "birde", "bire", "birden", "altinda", "altindan", "altina", "ucu", "ucun", "onda", "onlik")

    private class Num(val value: Int, val next: Int, val ending: String, val slippery: Boolean, val digits: String? = null)

    private fun split(token: String, stem: String): String? =
        if (token.startsWith(stem)) token.substring(stem.length).takeIf { it.isEmpty() || it in locative || it in dative || it in accusative || it in others } else null

    private fun unit(token: String): Pair<Int, String>? {
        units.forEachIndexed { i, w -> split(token, w)?.let { return (i + 1) to it } }
        // "dörde", "dördü": the t softens.
        if (token.startsWith("dord")) return token.substring(4).takeIf { it in setOf("e", "u") }?.let { 4 to it }
        return null
    }

    /** A number 0..99 starting at token [i]: "15", "07", "on beş", "onbeş", "yirmi üçte". */
    private fun number(t: List<String>, i: Int): Num? {
        val token = t.getOrNull(i) ?: return null
        val lead = token.takeWhile(Char::isDigit)
        if (lead.length > 2) return null
        if (lead.isNotEmpty()) {
            // The recognizer writes "beşe" as "5şe": the last letter of the number word stays before the ending.
            val sound = units.getOrNull(lead.toInt().rem(10) - 1)?.last()
            val endings = locative + dative + accusative + others
            val rest = token.drop(lead.length).let { r -> if (r !in endings && r.length > 1 && r[0] == sound && r.drop(1) in endings) r.drop(1) else r }
            if ( (rest.isNotEmpty() && rest !in locative && rest !in dative && rest !in accusative && rest !in others)) return null
            return Num(lead.toInt(), i + 1, rest, slippery = false, digits = lead)
        }
        if (token == "sifir") return Num(0, i + 1, "", slippery = false)
        if (token in slippery) {
            val (v, e) = unit(token) ?: (10 to token.drop(2))
            return Num(v, i + 1, e, slippery = true)
        }
        for ((n, w) in tens.withIndex()) {
            val value = (n + 1) * 10
            if (token == w) {
                val u = t.getOrNull(i + 1)?.let { unit(it) }
                return if (u != null) Num(value + u.first, i + 2, u.second, slippery = false) else Num(value, i + 1, "", slippery = false)
            }
            split(token, w)?.let { return Num(value, i + 1, it, slippery = false) }
            // Written together: "onbeş", "yirmibeşte".
            if (token.startsWith(w)) unit(token.substring(w.length))?.let { return Num(value + it.first, i + 1, it.second, slippery = false) }
        }
        return unit(token)?.let { Num(it.first, i + 1, it.second, slippery = false) }
    }

    // --- Lengths -------------------------------------------------------------------------------

    private fun unitSeconds(token: String?): Int? = when {
        token == null -> null
        token.startsWith("saniye") || token == "sn" -> 1
        token.startsWith("dakika") || token == "dk" || token == "dakka" || token.startsWith("dakka") -> 60
        token == "saat" || token in setOf("saatlik", "saate", "saatte", "saatligine") -> 3600
        else -> null
    }

    private fun isAfter(token: String?) = token != null && (token.startsWith("sonra") || token == "icinde" || token == "gecince")

    private class Length(val seconds: Int, val next: Int)

    /** One length at [i]: "20 dakika", "yarım saat", "bir buçuk saat", "bir saat on dakika", "çeyrek saat". */
    private fun length(t: List<String>, i: Int): Length? {
        val first = lengthPart(t, i) ?: return null
        val second = lengthPart(t, first.next)?.takeIf { it.seconds < first.seconds }
        return if (second != null) Length(first.seconds + second.seconds, second.next) else first
    }

    private fun lengthPart(t: List<String>, i: Int): Length? {
        val token = t.getOrNull(i) ?: return null
        if (token == "yarim" || token == "ceyrek") {
            val unit = unitSeconds(t.getOrNull(i + 1)) ?: return null
            return if (unit < 60) null else Length(if (token == "yarim") unit / 2 else unit / 4, i + 2)
        }
        val n = number(t, i)?.takeIf { it.ending.isEmpty() && !it.slippery } ?: return null
        val half = t.getOrNull(n.next) == "bucuk"
        val at = if (half) n.next + 1 else n.next
        val unit = unitSeconds(t.getOrNull(at)) ?: return null
        val seconds = n.value * unit + if (half) unit / 2 else 0
        return if (seconds > 0) Length(seconds, at + 1) else null
    }

    // --- Day and part of the day ----------------------------------------------------------------

    private fun dayPart(t: List<String>, i: Int): Pair<DayPart, Int>? {
        val w = t[i]
        if (w == "ogleden" && t.getOrNull(i + 1) == "sonra") return DayPart.AFTERNOON to 2
        if (w == "ogleden" && t.getOrNull(i + 1) == "once") return DayPart.MORNING to 2
        return when {
            w in setOf("sabah", "sabahi", "sabahin", "sabaha", "sabahleyin", "sabahlari") -> DayPart.MORNING to 1
            w in setOf("ogle", "oglen", "ogleyin", "ogleye", "oglene") -> DayPart.NOON to 1
            w.startsWith("ikindi") -> DayPart.AFTERNOON to 1
            w in setOf("aksam", "aksami", "aksama", "aksamleyin", "aksamustu", "aksamlari", "aksamki", "ksam", "sam") -> DayPart.EVENING to 1
            w in setOf("gece", "geceleyin", "geceye", "geceleri", "geceki") -> DayPart.NIGHT to 1
            else -> null
        }
    }

    private val weekdayNames = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")

    private fun weekday(token: String): Int? {
        // Longest first: "cumartesi" before "cuma", "pazartesi" before "pazar".
        val hit = weekdayNames.withIndex().sortedByDescending { it.value.length }.firstOrNull { token.startsWith(it.value) } ?: return null
        return if (token.length - hit.value.length <= 5) hit.index + 1 else null
    }

    private fun day(t: List<String>, used: MutableSet<Int>): SpokenDay {
        var offset: Int? = null
        val days = sortedSetOf<Int>()
        var every = false
        fun take(i: Int) = used.add(i)
        t.forEachIndexed { i, w ->
            when {
                w == "her" && t.getOrNull(i + 1)?.let { it.startsWith("gun") || it in setOf("sabah", "aksam", "gece", "ogle", "oglen") } == true -> {
                    if ("hafta" !in t) days += 1..7
                    every = true; take(i); if (t[i + 1].startsWith("gun")) take(i + 1)
                }
                w == "her" && t.getOrNull(i + 1)?.let(::weekday) != null -> { every = true; take(i) }
                w == "hafta" && t.getOrNull(i + 1)?.startsWith("ici") == true -> { days += 1..5; every = true; take(i); take(i + 1) }
                w == "hafta" && t.getOrNull(i + 1)?.startsWith("son") == true -> { days += 6..7; every = true; take(i); take(i + 1) }
                w == "bugun" || w == "bugune" -> { offset = 0; take(i) }
                w == "yarin" || w == "yarina" || w == "yarinki" -> { offset = 1; take(i) }
                (w == "obur" || w == "oburku" || w == "ertesi") && t.getOrNull(i + 1)?.startsWith("gun") == true -> {
                    offset = if (w == "ertesi") 1 else 2; take(i); take(i + 1)
                }
                w == "gunu" && i > 0 && weekday(t[i - 1]) != null -> take(i)
                else -> weekday(w)?.let {
                    days += it
                    // "cumaları", "pazartesileri": every week.
                    if (w.endsWith("leri") || w.endsWith("lari")) every = true
                    take(i)
                }
            }
        }
        return SpokenDay(offset, days, every)
    }

    // --- Clock ---------------------------------------------------------------------------------

    private class Clock(val hour: Int, val minute: Int, val exact: Boolean, val from: Int, val next: Int)

    private fun clockAt(t: List<String>, i: Int, only: Boolean, partNear: Boolean): Clock? {
        val said = t.getOrNull(i - 1) == "saat" || t.getOrNull(i - 1) == "saati" || t.getOrNull(i - 1) == "saatini"
        if (t[i] == "yarimda" || (t[i] == "yarim" && said)) return Clock(12, 30, exact = false, from = i, next = i + 1)
        val h = number(t, i) ?: return null
        val next = t.getOrNull(h.next)
        // "sekize çeyrek kala / var", "sekize on kala"
        if (h.ending in dative || h.ending in accusative) {
            val quarter = next == "ceyrek"
            val m = if (quarter) null else number(t, h.next)?.takeIf { it.ending.isEmpty() }
            val end = if (quarter) h.next + 1 else m?.next
            if (end != null && h.value in 1..24) {
                val minutes = if (quarter) 15 else m!!.value
                val word = t.getOrNull(end)
                if (h.ending in dative && word != null && (word == "var" || word.startsWith("kala")) && minutes in 1..59) {
                    val hour = if (h.value == 1) 12 else h.value - 1
                    return Clock(hour, 60 - minutes, exact = h.value > 13 || h.digits?.startsWith("0") == true, from = i, next = end + 1)
                }
                if (h.ending in accusative && word != null && (word.startsWith("gec")) && minutes in 1..59) {
                    return Clock(h.value % 24, minutes, exact = h.value > 12 || h.digits?.startsWith("0") == true, from = i, next = end + 1)
                }
            }
        }
        if (h.value > 24) return null
        val exact = h.value > 12 || h.value == 0 || h.digits?.startsWith("0") == true
        val anchored = said || partNear
        if (h.slippery && !anchored) return null
        if (h.ending.isEmpty() && next != null && next.startsWith("bucu")) {
            return Clock(h.value % 24, 30, exact, i, h.next + 1)
        }
        // "on beş otuzda", "7 00", "yedi kırk beşte"
        val m = if (h.ending.isEmpty()) number(t, h.next) else null
        if (m != null && m.value in 0..59 && unitSeconds(t.getOrNull(m.next)) == null) {
            val written = m.digits?.length == 2
            if (written || anchored || m.ending in locative || m.ending in dative || (only && m.digits == null && m.value >= 5)) {
                return Clock(h.value % 24, m.value, exact, i, m.next)
            }
        }
        // A bare hour needs a sign that it is one: "saat 7", "yedide", "sabah 7", or the only number said.
        val sign = anchored || h.ending in locative || h.ending in dative || only
        // "7 saat", "20 dakika" are lengths, not hours.
        if (!sign || (h.ending.isEmpty() && unitSeconds(next) != null && !said)) return null
        return Clock(h.value % 24, 0, exact, i, h.next)
    }

    /** [bareHour]: a single number counts as an hour ("7 alarmı kur"); set only for alarm commands. */
    fun parse(t: List<String>, bareHour: Boolean = false): SpokenTime? {
        val used = sortedSetOf<Int>()
        // Lengths first: "20 dakika sonra", "bir saat on dakikalık zamanlayıcı".
        for (i in t.indices) {
            val prev = t.getOrNull(i - 1)
            // "saat 7 saat..." never; "saat yedide" is a clock.
            if (prev == "saat" && unitSeconds(t.getOrNull(i + 1)) == null) continue
            val len = length(t, i) ?: continue
            var next = len.next
            val after = isAfter(t.getOrNull(next)) || t.getOrNull(next - 1).let { it == "saate" || it == "dakikaya" || it == "dakikada" }
            used += i until next
            if (isAfter(t.getOrNull(next))) used += next++
            return SpokenTime(seconds = len.seconds, fromNow = after, used = used)
        }
        val day = day(t, used)
        var part: DayPart? = null
        var partAt = -1
        for (i in t.indices) dayPart(t, i)?.let { (p, n) ->
            // "yarın akşam": the first one said counts.
            if (part == null) {
                part = p
                partAt = i
                used += i until i + n
            }
        }
        if (part == DayPart.NIGHT && t.getOrNull(partAt + 1)?.startsWith("yarisi") == true) {
            used += partAt + 1
            return SpokenTime(0, 0, ambiguous = false, day = day, used = used)
        }
        for (i in t.indices) {
            if (i in used) continue
            val c = clockAt(t, i, only = bareHour, partNear = partAt in 0 until i && i - partAt <= 3) ?: continue
            used += c.from until c.next
            if (t.getOrNull(c.from - 1) in setOf("saat", "saati", "saatini")) used += c.from - 1
            val p = part
            val hour = if (c.exact || p == null) c.hour else inPart(c.hour, p)
            return SpokenTime(hour, c.minute, ambiguous = !c.exact && p == null, day = day, used = used)
        }
        if (part == DayPart.NOON) return SpokenTime(12, 0, day = day, used = used)
        return if (used.isEmpty()) null else SpokenTime(day = day, used = used)
    }

    /** The 24-hour value of a 1..12 hour said with a part of the day. */
    fun inPart(hour: Int, part: DayPart): Int = when (part) {
        DayPart.MORNING -> if (hour == 12) 12 else hour
        DayPart.NOON -> if (hour in 1..5) hour + 12 else hour
        DayPart.AFTERNOON -> if (hour in 1..11) hour + 12 else hour
        DayPart.EVENING -> if (hour in 3..11) hour + 12 else if (hour == 12) 0 else hour
        DayPart.NIGHT -> if (hour in 7..11) hour + 12 else if (hour == 12) 0 else hour
    }

    /** The two parts of the day an ambiguous hour may mean, earlier first. */
    fun choices(hour: Int): Pair<DayPart, DayPart> = when (hour) {
        12 -> DayPart.NIGHT to DayPart.NOON
        in 1..4 -> DayPart.NIGHT to DayPart.AFTERNOON
        else -> DayPart.MORNING to DayPart.EVENING
    }

    /** The part of the day said in a short answer ("akşam", "akşam yedide"). */
    fun partIn(t: List<String>): DayPart? = t.indices.firstNotNullOfOrNull { dayPart(t, it)?.first }
}
