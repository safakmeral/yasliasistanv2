package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.DailyAction.SetAlarm
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.dialog.ConfirmationParser
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Everyday jobs without the internet (final plan, B2): alarm, timer, reminder, time, date, battery,
 * torch, switches, silent mode, camera, photos, search, calling a said number, emergency.
 *
 * Every group is strict: a command with words the group does not know is left to the next layer,
 * so "Ayşe saat kaçta gelecek" is never answered with the clock. A message or photo to a person is
 * never read here (its text may hold any of these words).
 */
class DailyRule(
    private val facts: PhoneFacts,
    private val apps: InstalledAppsSource,
) : Rule {

    override fun apply(command: Command): Decision? {
        val t = command.tokens
        if (t.isEmpty()) return null
        ReachIntents.emergency(t)?.let { return it }
        if (MessageWords.isToPerson(command.raw)) return null
        MathAnswer.of(command.raw)?.let { return Decision.Say(it) }
        return TimeIntents.decide(command, facts)
            ?: InfoIntents.decide(t, facts)
            ?: PhoneIntents.decide(t)
            ?: ReachIntents.decide(command, apps)
    }
}

/** Shared helpers of the everyday rules. */
internal object Daily {
    fun act(action: Action, announcement: String, readback: String, certain: Boolean = true) =
        Decision.Act(action, certain = certain, readback = readback, announcement = announcement)

    /** Polite and joining words that never change what is asked. */
    private val polite = setOf(
        "lutfen", "bana", "benim", "bir", "bi", "hemen", "simdi", "su", "sunu", "bu", "bunu", "de", "da", "ki", "mi", "mu",
        "misin", "musun", "misiniz", "musunuz", "hadi", "haydi", "acaba", "efendim", "biraz", "artik", "ya", "yav", "abi", "abla",
        "kizim", "oglum", "evladim", "yavrum", "canim", "guzelim", "zahmet", "olmazsa", "rica", "etsem", "ederim", "ediyorum",
        "bakalim", "bakayim", "hey", "yardimci", "asistan", "sen", "siz", "ben", "beni", "bizim", "an", "tekrar", "yeniden", "peki", "tamam",
        "misinz", "miyim", "olur", "istiyorum", "ister", "istesem", "icin", "o", "onu", "ne", "olsa", "zahmetse", "gel",
    )

    fun isPolite(token: String) = token in polite

    fun rest(tokens: List<String>) = tokens.filterNot(::isPolite)

    fun rejected(answer: Command) = ConfirmationParser.parse(answer.raw) == ConfirmationParser.Answer.NO

    val CANCELLED = Decision.Say("Tamam, yapmıyorum.")
}

/** Alarm, timer and reminder. */
internal object TimeIntents {

    private fun isAlarm(w: String) = w.startsWith("alarm") || w.startsWith("alarim") || w.startsWith("alaram") || w.startsWith("calar")
    private fun isTimer(w: String) =
        w.startsWith("zamanlayici") || w.startsWith("kronometre") || w.startsWith("sayac") || w.startsWith("geri") || w.startsWith("sayim")
    private fun isRemind(w: String) = w.startsWith("hatirlat") && !w.startsWith("hatirlatma") || w in setOf("hatirlatma", "hatirlatici")
    private fun isWake(w: String) = w.startsWith("uyandir") || w == "kaldir" || w == "kaldirir" || w == "uyanmam" || w == "uyanacagim" || w == "uyanmaliyim" || w == "kalkmam" || w == "kalkacagim" || w == "kalkmaliyim"
    private fun isWarn(w: String) = CommandWords.isVerbOf(w, "uyar", "haber", "seslen") || w == "uyarir" || w == "haber"
    private fun isSet(w: String) =
        CommandWords.isVerbOf(w, "kur", "ayarla", "koy", "ekle", "olustur", "yap", "baslat", "ac", "tut", "say", "ver") || w == "kurar" || w == "kurulsun" || w == "calsin" || w == "olsun" || w == "kurun" || w == "kurabilir" || w == "gur" || w == "kurmani" || w == "lazim" || w == "gerek" || w == "kuralim"
    private fun isOff(w: String) = CommandWords.isVerbOf(w, "kapat", "iptal", "sil", "durdur", "kaldir") || w == "iptal" || w == "kapa"
    private fun isShow(w: String) = w.startsWith("goster") || w.startsWith("listele") || w == "neler" || w == "hangi" || w == "hangileri" || w == "bak" || w == "var" || w == "kacta" || w == "kaca" || w == "kurulu" || w == "gor" || w == "gorebilir"

    /** Words of an alarm command that are neither time nor label. */
    private fun isGlue(w: String) = Daily.isPolite(w) || isSet(w) || w in setOf("saat", "saati", "saatini", "adet", "tane", "etmek", "et", "eder", "edin", "zaman", "bana", "diye", "kalsin", "gelince", "olunca", "gore", "telefon", "telefonu", "telefona", "telefonun")

    private val months = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")

    /** "Takvime yarın saat 3'e doktor randevusu ekle": the calendar's own form, filled in. */
    private fun event(command: Command, facts: PhoneFacts): Decision? {
        val all = command.tokens
        if (all.none { it.startsWith("takvim") } || all.none { CommandWords.isVerbOf(it, "ekle", "yaz", "kaydet", "koy", "not", "isle", "gir") }) return null
        val now = facts.now()
        // "3 Ocak'ta": taken out first, so the 3 is not read as an hour.
        val m = all.indices.firstOrNull { i -> i > 0 && months.any { all[i].startsWith(it) } && all[i - 1].toIntOrNull() in 1..31 }
        val date = m?.let { i ->
            val month = months.indexOfFirst { all[i].startsWith(it) } + 1
            val d = try { java.time.LocalDate.of(now.year, month, all[i - 1].toInt()) } catch (_: java.time.DateTimeException) { return null }
            if (d.isBefore(now.toLocalDate())) d.plusYears(1) else d
        }
        val t = all.mapIndexed { i, w -> if (m != null && (i == m || i == m - 1)) "" else w }
        val time = TurkishTime.parse(t)
        val at = time?.seconds?.let { now.plusSeconds(it.toLong()) }
        val day = date ?: at?.toLocalDate() ?: time?.day?.offset?.let { now.toLocalDate().plusDays(it.toLong()) }
            ?: time?.day?.weekdays?.firstOrNull()?.let { w -> (0L..6L).map { now.toLocalDate().plusDays(it) }.first { it.dayOfWeek.value == w } }
        // Appointments are in the daytime: "saat 3" is the afternoon. The user sees the form before saving.
        val hour = time?.hour?.let { if (time.ambiguous && it in 1..7) it + 12 else it }
        val start = at ?: hour?.let { h ->
            val that = (day ?: now.toLocalDate()).atTime(h % 24, time.minute)
            if (day == null && that.isBefore(now)) that.plusDays(1) else that
        } ?: day?.atStartOfDay()
        val used = time?.used.orEmpty() + listOfNotNull(m, m?.minus(1))
        var i = 0
        val title = SpokenWords.of(command.raw).words.mapNotNull { w ->
            val parts = w.norm.split(' ')
            val range = i until i + parts.size
            i += parts.size
            w.raw.takeIf {
                range.none { it in used } && parts.none { p -> p.startsWith("takvim") || p in setOf("saat", "saati", "diye") || Daily.isPolite(p) || CommandWords.isVerbOf(p, "ekle", "yaz", "kaydet", "koy", "not", "isle", "gir") }
            }
        }.joinToString(" ").trim().takeIf { it.isNotEmpty() }?.take(MAX_LABEL)
        return Daily.act(DailyAction.AddEvent(title, start, allDay = start != null && at == null && hour == null), "Takvime ekliyorum.", "Takvimde yeni kayıt sayfasını açayım mı?")
    }

    fun decide(command: Command, facts: PhoneFacts): Decision? {
        event(command, facts)?.let { return it }
        val t = command.tokens
        val alarm = t.any(::isAlarm)
        val timer = t.any { it.startsWith("zamanlayici") || it.startsWith("sayac") } ||
            (t.any { it == "geri" } && t.any { it.startsWith("say") }) ||
            // A stopwatch counts up; only with a length is a timer meant.
            (t.any { it.startsWith("kronometre") } && TurkishTime.parse(t)?.seconds != null)
        val remind = t.any(::isRemind)
        val wake = t.any(::isWake)
        val warn = t.any(::isWarn)
        if (!alarm && !timer && !remind && !wake && !warn) return null
        if (alarm && t.any(::isOff)) {
            if (t.any { !isAlarm(it) && !isOff(it) && !isGlue(it) && TurkishTime.parse(listOf(it), bareHour = true) == null }) return null
            return Daily.act(DailyAction.ShowAlarms, DailyTexts.cancelAlarm(), DailyTexts.showAlarms().removeSuffix(".") + " mı?")
        }
        val time = TurkishTime.parse(t, bareHour = alarm || wake)
        val setting = t.any(::isSet)
        if (alarm && !setting && !remind && !wake && (time == null || t.any(::isShow))) {
            // "Alarmlarım", "alarmlarımı göster", "kurulu alarm var mı".
            val known = t.all { isAlarm(it) || isShow(it) || isGlue(it) }
            return if (known) Daily.act(DailyAction.ShowAlarms, DailyTexts.showAlarms(), "Alarmlarınızı açayım mı?") else null
        }
        val label = if (remind) labelOf(command, time) else null
        // "Uyar" and "uyandır" need a time next to them; alone they are other sentences.
        if ((warn || wake) && !alarm && !remind && (time == null || (time.hour == null && time.seconds == null)) && !setting) return null
        if ((warn || wake || timer) && !alarm && !remind && strangers(t, time) > MAX_STRANGERS) return null
        if (timer && !alarm && !remind) return timer(time, facts, command)
        if (time == null || (time.hour == null && time.seconds == null)) {
            if (!alarm && !remind && !wake) return null
            if (remind && label == null && !setting && t.size > MAX_BARE_REMIND) return null
            if (alarm && strangers(t, time) > MAX_STRANGERS) return null
            val day = time?.day ?: SpokenDay()
            return Decision.Ask(DailyTexts.askWhen(), { answerWhen(it, label, day, facts) }, 0)
        }
        if (alarm && !remind && strangers(t, time) > MAX_STRANGERS) return null
        return at(time, label, facts, mayAsk = true)
    }

    /** Words that belong to nothing we know: a few are tolerated (recognizer slips), a sentence of them is not ours. */
    private fun strangers(t: List<String>, time: SpokenTime?): Int = t.withIndex().count { (i, w) ->
        i !in time?.used.orEmpty() && !isAlarm(w) && !isTimer(w) && !isRemind(w) && !isWake(w) && !isWarn(w) && !isGlue(w)
    }

    /** The user's own words for what to remember: "ilacımı almayı". */
    private fun labelOf(command: Command, time: SpokenTime?): String? {
        val used = time?.used.orEmpty()
        var i = 0
        val words = SpokenWords.of(command.raw).words.mapNotNull { w ->
            val parts = w.norm.split(' ')
            val range = i until i + parts.size
            i += parts.size
            w.raw.takeIf { range.none { it in used } && parts.none { p -> isRemind(p) || isAlarm(p) || (isGlue(p) && p !in keptInLabel) } }
        }
        return words.joinToString(" ").trim().takeIf { it.isNotEmpty() }?.take(MAX_LABEL)
    }

    private val keptInLabel = setOf("etmek", "ver", "ekle", "koy", "ac", "yap", "say", "tut", "telefon", "telefonu")

    private fun timer(time: SpokenTime?, facts: PhoneFacts, command: Command): Decision? {
        val seconds = time?.seconds
        if (seconds == null) {
            if (time?.hour != null) return at(time, null, facts, mayAsk = true)
            return Decision.Ask(DailyTexts.askTimer(), ::answerTimer, 0)
        }
        return timerAct(seconds)
    }

    private fun timerAct(seconds: Int): Decision? {
        if (seconds !in 1..DailyAction.StartTimer.MAX_SECONDS) return null
        return Daily.act(DailyAction.StartTimer(seconds), DailyTexts.timer(seconds), DailyTexts.confirmTimer(seconds))
    }

    private fun answerTimer(answer: Command): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        TurkishTime.parse(answer.tokens)?.seconds?.let { return timerAct(it) }
        // "On beş": minutes were asked for.
        return TurkishTime.parse(answer.tokens + "dakika")?.seconds?.let(::timerAct)
    }

    private fun answerWhen(answer: Command, label: String?, day: SpokenDay, facts: PhoneFacts): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val time = TurkishTime.parse(answer.tokens, bareHour = true)
        if (time == null || (time.hour == null && time.seconds == null)) {
            return if (answer.tokens.size > 4) null else Decision.Say(DailyTexts.notUnderstoodTime())
        }
        val merged = if (time.day == SpokenDay()) time.copy(day = day) else time
        return at(merged, label, facts, mayAsk = false)
    }

    /** [mayAsk] = the one question (FG-06) is still free; otherwise the next ring from now is taken and read back. */
    private fun at(time: SpokenTime, label: String?, facts: PhoneFacts, mayAsk: Boolean): Decision {
        val now = facts.now()
        time.seconds?.let { s ->
            if (!time.fromNow && label == null && s < SHORT_TIMER) return timerAct(s)!!
            val then = now.plusSeconds(s.toLong() + ROUND_UP)
            return alarm(SetAlarm(then.hour, then.minute, label), SpokenDay(), then, now, certain = s < DAY_SECONDS)
        }
        val hour = time.hour!!
        if (time.ambiguous) {
            if (mayAsk) {
                return Decision.Ask(DailyTexts.askPart(hour, time.minute), { answerPart(it, time, label, facts) }, 2)
            }
            // Asked once already: the next time this hour comes, read back before it is set.
            val (a, b) = TurkishTime.choices(hour)
            val next = listOf(a, b).map { TurkishTime.inPart(hour, it) }
                .minBy { h -> minutesUntil(now, h, time.minute) }
            return alarm(SetAlarm(next, time.minute, label), time.day, null, now, certain = false)
        }
        return alarm(SetAlarm(hour, time.minute, label), time.day, null, now, certain = true)
    }

    private fun answerPart(answer: Command, time: SpokenTime, label: String?, facts: PhoneFacts): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val again = TurkishTime.parse(answer.tokens, bareHour = true)
        val part = TurkishTime.partIn(answer.tokens)
        val hour = when {
            again?.hour != null && !again.ambiguous && part != DayPart.NOON -> return at(again.copy(day = time.day), label, facts, mayAsk = false)
            part != null -> TurkishTime.inPart(time.hour!!, part)
            else -> return if (answer.tokens.size > 3) null else at(time, label, facts, mayAsk = false)
        }
        return alarm(SetAlarm(hour, time.minute, label), time.day, null, facts.now(), certain = true)
    }

    private fun minutesUntil(now: LocalDateTime, hour: Int, minute: Int): Int {
        val m = (hour * 60 + minute) - (now.hour * 60 + now.minute)
        return if (m <= 0) m + 24 * 60 else m
    }

    /**
     * The clock app rings at the next [SetAlarm.hour]:[SetAlarm.minute]; it knows weekdays but no
     * date. A day further away is offered as a weekly alarm, asked first.
     */
    private fun alarm(a: SetAlarm, day: SpokenDay, then: LocalDateTime?, now: LocalDateTime, certain: Boolean): Decision {
        if (day.repeats) {
            val r = a.copy(weekdays = day.weekdays)
            return Daily.act(r, DailyTexts.alarm(r), DailyTexts.confirmAlarm(r), certain)
        }
        val next = if (LocalTime.of(a.hour, a.minute).isAfter(now.toLocalTime())) now.toLocalDate() else now.toLocalDate().plusDays(1)
        val wanted = when {
            then != null -> then.toLocalDate()
            day.offset != null -> now.toLocalDate().plusDays(day.offset.toLong())
            day.weekdays.size == 1 -> (0L..7L).map { now.toLocalDate().plusDays(it) }.first { it.dayOfWeek.value in day.weekdays && !it.isBefore(next) }
            day.weekdays.isNotEmpty() -> null
            else -> next
        }
        if (wanted == next) return Daily.act(a, DailyTexts.alarm(a), DailyTexts.confirmAlarm(a), certain)
        val days = wanted?.let { setOf(it.dayOfWeek.value) } ?: day.weekdays
        // "Bugün yedide" when seven has passed: tomorrow's ring, asked first.
        if (day.offset == 0) return Daily.act(a, DailyTexts.alarm(a), "O saat bugün geçti. Yarın ${DailyTexts.time(a.hour, a.minute)} için kurayım mı?", certain = false)
        val weekly = a.copy(weekdays = days)
        return Daily.act(weekly, DailyTexts.alarm(weekly), DailyTexts.confirmWeekly(weekly), certain = false)
    }

    private const val MAX_LABEL = 60
    private const val MAX_STRANGERS = 1
    private const val MAX_BARE_REMIND = 3
    private const val SHORT_TIMER = 3600
    private const val DAY_SECONDS = 23 * 3600

    /** An alarm rings on the full minute: "5 dakika sonra" must not become 4 minutes and some. */
    private const val ROUND_UP = 30
}

/** Time, date and battery: answered at once, nothing is opened. */
internal object InfoIntents {

    fun decide(t: List<String>, facts: PhoneFacts): Decision? {
        val rest = Daily.rest(t)
        return clock(t, rest, facts) ?: date(t, rest, facts) ?: battery(t, rest, facts) ?: abilities(t, rest)
    }

    private val abilityWords = setOf("neler", "nelere", "baska", "isler", "isleri", "is", "ise", "isi", "hangi", "yarar", "yararsin", "yariyorsun", "senin", "sana", "size", "konuda", "konularda", "yardim", "komutlar", "komut")

    /** "Ne yapabilirsin?", "Sana ne diyebilirim?", "Ne işe yararsın?": answered with examples, without the internet. */
    private fun abilities(t: List<String>, rest: List<String>): Decision? {
        val asks = rest.any {
            it.startsWith("yapabilir") || it.startsWith("yapabiliyor") || it.startsWith("diyebilir") || it.startsWith("sorabilir") ||
                it.startsWith("soyleyebilir") || it.startsWith("edebilir") || it.startsWith("yarar") || it.startsWith("yariyor")
        }
        // "Bu ne işe yarar?" asks about a thing, not about the assistant.
        val question = t.any { it in setOf("ne", "neler", "nelere", "hangi") } && t.none { it in setOf("bu", "su", "o", "bunu", "sunu", "onu") }
        val verb = Regex("(yapabil|diyebil|sorabil|soyleyebil|edebil|yarar|yariyor)\\w*")
        return if (asks && question && rest.all { it in abilityWords || verb.matches(it) }) Decision.Say(DailyTexts.abilities()) else null
    }

    private val clockWords = setOf("saat", "saati", "saatin", "saatimiz", "kac", "kaci", "kactir", "kacdir", "soyle", "soyler", "soylesene", "soyleyin", "oldu", "olmus", "var", "nedir", "ogren", "ogrenebilir", "ogrenmek", "saatler", "gosteriyor", "suan", "suanda", "kacti", "bilgisi", "zaman")

    private fun clock(t: List<String>, rest: List<String>, facts: PhoneFacts): Decision? {
        val saat = t.indexOfFirst { it.startsWith("saat") }
        if (saat < 0 || rest.any { it !in clockWords }) return null
        val asks = t.any { it.startsWith("kac") || it.startsWith("soyle") || it == "nedir" || it.startsWith("ogren") } || t.size == 1
        return if (asks) Decision.Say(DailyTexts.clock(facts.now().toLocalTime())) else null
    }

    private val dateWords = setOf("bugun", "bugunun", "yarin", "gun", "gunu", "gunun", "gunlerden", "gunlerde", "tarih", "tarihi", "tarihte", "ayin", "ayindayiz", "hangi", "kac", "kaci", "nedir", "soyle", "soyler", "gundeyiz", "gunundeyiz", "aydayiz", "ay", "kacinci", "kacindayiz", "hangisi", "oldu", "suan", "gunde", "gundayiz", "yildayiz", "yil", "takvimde", "ayi", "gunlerde", "hafta", "haftanin")

    private fun date(t: List<String>, rest: List<String>, facts: PhoneFacts): Decision? {
        if (rest.isEmpty() || rest.any { it !in dateWords }) return null
        val strong = t.any { it.startsWith("gunlerden") || it.startsWith("tarih") || it == "gundeyiz" || it == "gunundeyiz" || it == "aydayiz" || it == "kacindayiz" || it == "ayindayiz" || it == "yildayiz" } ||
            (t.any { it == "ayin" } && t.any { it.startsWith("kac") }) ||
            (t.any { it.startsWith("bugun") } && t.any { it == "ne" || it == "hangi" || it == "nedir" || it.startsWith("kac") })
        if (!strong) return null
        val today = facts.now().toLocalDate()
        return if ("yarin" in t) Decision.Say(DailyTexts.date(today.plusDays(1), "Yarın")) else Decision.Say(DailyTexts.date(today))
    }

    private fun isBattery(w: String) = w.startsWith("sarj") || w.startsWith("sarz") || w.startsWith("batarya") || w == "pil" || w == "pili" || w == "pilim" || w == "pilin" || w == "pilimin"
    private val batteryWords = setOf("kac", "yuzde", "ne", "kadar", "kaldi", "kalmis", "var", "durumu", "durum", "nasil", "telefon", "telefonun", "telefonumun", "telefonda", "telefonumda", "soyle", "soyler", "bitti", "bitiyor", "bitmis", "bitecek", "az", "azaldi", "dolu", "doldu", "yeter", "yeterli", "nedir", "seviyesi", "goster", "gosterir", "oldu", "azalmis", "kaldigini", "suan", "mı", "dolmus", "oluyor", "cihazin")

    private fun battery(t: List<String>, rest: List<String>, facts: PhoneFacts): Decision? {
        if (t.none(::isBattery) || rest.any { !isBattery(it) && it !in batteryWords }) return null
        val b = facts.battery() ?: return Decision.Say(DailyTexts.batteryUnknown())
        return Decision.Say(DailyTexts.battery(b.percent, b.charging))
    }
}
