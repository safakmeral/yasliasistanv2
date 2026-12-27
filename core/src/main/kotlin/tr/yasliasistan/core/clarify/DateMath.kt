package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.asr.TurkishNumbers
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Sums with the calendar and the clock, answered at once on the phone: "2003 kaç sene önceydi", "1950 doğumluyum kaç
 * yaşındayım", "yılbaşına kaç gün var", "23 Nisan hangi güne geliyor", "saat sekize ne kadar var".
 */
internal object DateMath {
    private val months = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")

    /** Days with a fixed date. The religious feasts move every year and are left to the cloud. */
    private val named = listOf(
        Regex("\\byilbasi\\w*") to (1 to 1), Regex("\\byeni yil\\w*") to (1 to 1), Regex("\\bsevgililer gunu\\w*") to (2 to 14),
        Regex("\\bcumhuriyet bayrami\\w*") to (10 to 29), Regex("\\bzafer bayrami\\w*") to (8 to 30), Regex("\\bcocuk bayrami\\w*") to (4 to 23),
    )

    fun answer(tokens: List<String>, now: LocalDateTime): String? {
        val t = TurkishNumbers.toDigits(tokens)
        val today = now.toLocalDate()
        return age(t, today) ?: yearsAgo(t, today) ?: until(t, today) ?: weekday(t, today) ?: timeLeft(t, now)
    }

    private fun isYear(w: String) = w.length == 4 && w.all(Char::isDigit) && w.toInt() in 1000..2999
    private fun yearIn(t: List<String>): Int? = t.filter(::isYear).singleOrNull()?.toInt()
    private val yearGlue = setOf("yil", "yili", "yilinda", "yilindan", "yilinin", "sene", "senesi", "senesinde", "senesinden", "kac", "once", "onceydi", "onceymis", "sonra", "oldu", "olmus", "gecti", "gecmis", "uzerinden", "simdiye", "bugune", "kadar", "beri", "den", "dan", "ten", "tan", "de", "da", "u", "i", "e", "a", "eder", "ediyor", "bugunden", "yildir", "senedir", "var")

    private fun yearsAgo(t: List<String>, today: LocalDate): String? {
        val y = yearIn(t) ?: return null
        val asks = t.any { it == "kac" } && t.any { it.startsWith("yil") || it.startsWith("sene") }
        if (!asks || t.any { !isYear(it) && it !in yearGlue && !Daily.isPolite(it) }) return null
        val n = today.year - y
        return when {
            n > 0 -> "$y, $n yıl önceydi."
            n < 0 -> "$y yılına ${-n} yıl var."
            else -> "$y, içinde bulunduğumuz yıl."
        }
    }

    private val ageGlue = setOf("dogumluyum", "dogumlu", "dogumluyuz", "dogdum", "dogan", "dogmus", "yilinda", "senesinde", "kac", "yasinda", "yasindayim", "yasimdayim", "yasina", "girdim", "olur", "oldum", "olmus", "biri", "birisi", "kisi", "de", "da", "te", "ta", "ben", "yasindadir", "yas")

    private fun age(t: List<String>, today: LocalDate): String? {
        val y = yearIn(t) ?: return null
        if (t.none { it.startsWith("dog") } || t.none { it.startsWith("yas") } || t.none { it == "kac" } || y > today.year) return null
        if (t.any { !isYear(it) && it !in ageGlue && !Daily.isPolite(it) }) return null
        val n = today.year - y
        return "$y doğumlu biri bu yıl $n yaşını doldurur."
    }

    /** The day named in [t] with the places it takes; the next one from [today] on. */
    private fun dayIn(t: List<String>, today: LocalDate): Pair<LocalDate, Set<Int>>? {
        val text = t.joinToString(" ")
        named.firstNotNullOfOrNull { (r, d) -> r.find(text)?.let { it to d } }?.let { (m, d) ->
            val from = text.substring(0, m.range.first).count { it == ' ' }
            val size = m.value.split(' ').size
            return next(d.first, d.second, today)!! to (from until from + size).toSet()
        }
        for (i in 1 until t.size) {
            val month = months.indexOfFirst { t[i] == it || (t[i].startsWith(it) && t[i].length <= it.length + 4) } + 1
            val day = t[i - 1].toIntOrNull() ?: continue
            if (month == 0) continue
            val year = t.getOrNull(i + 1)?.takeIf(::isYear)?.toInt()
            val date = (if (year != null) date(year, month, day) else next(month, day, today)) ?: return null
            return date to setOfNotNull(i - 1, i, (i + 1).takeIf { year != null })
        }
        return null
    }

    private fun date(y: Int, m: Int, d: Int): LocalDate? = try { LocalDate.of(y, m, d) } catch (_: DateTimeException) { null }
    private fun next(m: Int, d: Int, today: LocalDate): LocalDate? = (0..4).firstNotNullOfOrNull { n -> date(today.year + n, m, d)?.takeUnless { it.isBefore(today) } }

    private val untilGlue = setOf("kac", "gun", "gunu", "ne", "kadar", "var", "kaldi", "kalmis", "sonra", "hafta", "ay", "zaman", "a", "e", "ya", "ye", "tarihine", "daha")

    private fun until(t: List<String>, today: LocalDate): String? {
        val (date, used) = dayIn(t, today) ?: return null
        if (t.none { it == "kac" || it == "kadar" } || t.none { it == "var" || it == "kaldi" || it == "kalmis" || it == "sonra" }) return null
        if (t.withIndex().any { (i, w) -> i !in used && w !in untilGlue && !Daily.isPolite(w) }) return null
        val n = ChronoUnit.DAYS.between(today, date)
        val name = DailyTexts.dayName(date)
        return if (n == 0L) "O gün bugün: $name." else if (n < 0) "$name geçti, ${-n} gün önceydi." else "$n gün var. $name."
    }

    private val weekdayGlue = setOf("hangi", "gun", "gunu", "gune", "gunlerden", "ne", "neye", "denk", "geliyor", "gelir", "dusuyor", "duser", "nedir", "bu", "yil", "sene", "tarihi", "gunudur")

    private fun weekday(t: List<String>, today: LocalDate): String? {
        val (date, used) = dayIn(t, today) ?: return null
        if (t.none { it.startsWith("gun") || it == "neye" } || t.none { it == "hangi" || it == "ne" || it == "neye" }) return null
        if (t.withIndex().any { (i, w) -> i !in used && w !in weekdayGlue && !Daily.isPolite(w) }) return null
        return "${DailyTexts.dayName(date)}."
    }

    private val leftGlue = setOf("saat", "saate", "ne", "kac", "kadar", "var", "kaldi", "dakika", "zaman", "daha", "olmasina")

    private fun timeLeft(t: List<String>, now: LocalDateTime): String? {
        if (t.none { it == "kaldi" || it == "var" } || t.none { it == "kac" || it == "kadar" }) return null
        val time = TurkishTime.parse(t, bareHour = true) ?: return null
        val hour = time.hour ?: return null
        if (time.day != SpokenDay() || t.withIndex().any { (i, w) -> i !in time.used && w !in leftGlue && !Daily.isPolite(w) }) return null
        val nowM = now.hour * 60 + now.minute
        val left = (if (time.ambiguous) listOf(hour % 12, hour % 12 + 12) else listOf(hour)).map { h -> Math.floorMod(h * 60 + time.minute - nowM, 24 * 60) }.filter { it > 0 }.minOrNull() ?: return null
        val at = (nowM + left) % (24 * 60)
        return "${DailyTexts.time(at / 60, at % 60).replaceFirstChar { it.uppercaseChar() }} olmasına ${DailyTexts.length(left * 60)} var."
    }
}
