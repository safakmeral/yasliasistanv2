package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.DailyAction.SetAlarm
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.MediaKey
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.text.TurkishText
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
        OtherWords.plain(command)?.let { p -> decide(p)?.let { return it } }
        return decide(command)
    }

    private fun decide(command: Command): Decision? {
        val t = command.tokens
        RingingIntents.decide(t, facts.sound()?.alarm == true)?.let { return it }
        CommentIntents.decide(command)?.let { return it }
        MoreIntents.mail(t)?.let { return it }
        if (MessageWords.isToPerson(command.raw)) return null
        MathAnswer.of(command.raw)?.let { return Decision.Say(it) }
        FrontIntents.decide(t, facts)?.let { return it }
        KeepIntents.decide(command, facts)?.let { return it }
        PageIntents.deed(t)?.let { return it }
        PageIntents.move(t, facts.sound()?.inCall)?.let { return it }
        PageIntents.fact(t, facts)?.let { return it }
        PhoneIntents.state(t, facts)?.let { return it }
        ReachIntents.channel(command)?.let { return it }
        MoreIntents.decide(command, apps, facts)?.let { return it }
        if (facts.sound()?.mediaPlaying == true) MediaIntents.bare(t)?.let { return it }
        return MediaIntents.decide(t)
            ?: RestoreIntents.decide(t)
            ?: SoundIntents.decide(t, facts.sound())
            ?: TimeIntents.decide(Daily.joined(command), facts)
            ?: InfoIntents.decide(t, facts)
            ?: DateMath.answer(t, facts.now())?.let(Decision::Say)
            ?: PharmacyIntents.decide(command, facts)
            ?: StoreIntents.decide(command, apps)
            ?: PhoneIntents.decide(t)
            ?: PageIntents.appPage(command, apps)
            ?: PageIntents.page(t)
            ?: ReachIntents.decide(command, apps)
            ?: complaint(t)
    }
}

/**
 * "Ses tellerim ağrıyor", "başım dönüyor": a kind word and an offer to call somebody, never advice (FG-83). It is
 * answered on the phone, so nothing about the user's health goes to the internet. Emergencies were read before.
 */
private fun complaint(t: List<String>): Decision? {
    if (t.size > 7) return null
    val text = t.joinToString(" ")
    val asks = t.any { it == "ne" || it == "nasil" || it == "hangi" || it.startsWith("ilac") || it == "ara" || it.startsWith("yaz") || it.startsWith("soyle") }
    return if (!asks && AILING.containsMatchIn(text)) Decision.Say(DailyTexts.getWell()) else null
}

private val AILING = Regex(
    "\\b\\w+(m|mi|mu) (cok |biraz |hala |yine |feci )?(agriyor|sizliyor|yaniyor|tutuldu|sisti|donuyor|bulaniyor|kasiniyor)\\b|\\b(hastayim|hastalandim|halsizim|usuttum|grip oldum|atesim (var|cikti)|midem kotu|kendimi (iyi hissetmiyorum|kotu hissediyorum)|iyi degilim)\\b",
)

/** Shared helpers of the everyday rules. */
internal object Daily {
    fun act(action: Action, announcement: String, readback: String, certain: Boolean = true) =
        Decision.Act(action, certain = certain, readback = readback, announcement = announcement)

    /** Polite and joining words that never change what is asked. */
    private val polite = setOf(
        "lutfen", "bana", "benim", "bir", "bi", "hemen", "simdi", "su", "sunu", "bu", "bunu", "de", "da", "ki", "mi", "mu",
        "misin", "musun", "misiniz", "musunuz", "hadi", "haydi", "acaba", "efendim", "biraz", "artik", "ya", "yav", "abi", "abla",
        "kizim", "oglum", "evladim", "yavrum", "canim", "guzelim", "zahmet", "olmazsa", "rica", "etsem", "ederim", "ediyorum",
        "bakalim", "bakayim", "hey", "yardimci", "asistan", "liva", "levi", "sen", "siz", "ben", "beni", "bizim", "an", "tekrar", "yeniden", "peki", "tamam",
        "misinz", "miyim", "olur", "istiyorum", "ister", "istesem", "icin", "o", "onu", "ne", "olsa", "zahmetse", "gel",
    )

    fun isPolite(token: String) = token in polite

    fun rest(tokens: List<String>) = tokens.filterNot(::isPolite)

    /** The recognizer writes "8'e" also as "8 e": the ending goes back to its number. */
    fun joined(c: Command): Command =
        if (!LOOSE_ENDING.containsMatchIn(c.raw)) c else Command(LOOSE_ENDING.replace(c.raw) { it.groupValues[1] + it.groupValues[2] })

    private val LOOSE_ENDING = Regex("(?<!\\d)(\\d{1,2}) (e|a|ye|ya|deki|daki|teki|taki|de|da|te|ta|i|ı|u|ü|yi|yı|yu|yü)(?=\\s|$)", RegexOption.IGNORE_CASE)

    fun rejected(answer: Command) = ConfirmationParser.parse(answer.raw) == ConfirmationParser.Answer.NO

    val CANCELLED = Decision.Say("Tamam, yapmıyorum.")
}

/** "Şarkıyı durdur", "sıradakine geç", "müzik devam etsin": the keys of whatever plays. */
internal object MediaIntents {
    private fun isThing(w: String) = Regex("^(muzig|muzik|sarki|turku|video|film|ilahi|calan)\\w*$").matches(w)
    private val glue = setOf("sey", "seyi", "olan", "ettir", "ettirir", "et", "etsin", "etsene", "calmasin", "dursun", "oynatmayi", "calmayi", "telefonda", "su", "anda")

    private val AMOUNT = "((biraz|bir|az|\\S+( \\S+)?) ?(saniye|dakika|sn|dk)?(lik|luk)? )?"
    private val seek = Regex("^(videoyu |video |sarkiyi |filmi |muzigi |turkuyu |diziyi )?$AMOUNT(ileri|geri|ileriye|geriye) (sar|al|git|atla|gec|sarar|alir)(sana|iver)?( $AMOUNT)?$")
    private val restart = Regex("^(videoyu |video |sarkiyi |filmi |muzigi |turkuyu |diziyi )?(en )?(basa (sar|al|don|git)|bastan (baslat|oynat|cal|al|ac))(sana|iver|ir|ar)?$")

    /** "Videoyu on saniye ileri al", "başa sar". "Geri al" alone means our own last job. */
    private fun move(t: List<String>): Decision? {
        val text = t.filterNot { it in setOf("lutfen", "simdi", "hemen", "misin", "tekrar", "yeniden") }.joinToString(" ")
        if (restart.matches(text)) return Daily.act(DailyAction.PressMedia(MediaKey.RESTART), DailyTexts.media(MediaKey.RESTART), DailyTexts.confirmMedia(MediaKey.RESTART))
        if (!seek.matches(text)) return null
        val timed = t.any { it.startsWith("saniye") || it.startsWith("dakika") || it == "sn" || it == "dk" }
        if (!timed && t.none(::isThing) && t.none { it.startsWith("sar") }) return null
        val key = if (t.any { it.startsWith("ileri") }) MediaKey.FORWARD else MediaKey.BACK
        val amount = tr.yasliasistan.core.asr.TurkishNumbers.toDigits(t).firstNotNullOfOrNull { it.toIntOrNull() } ?: if (timed) 1 else 10
        val seconds = if (t.any { it.startsWith("dakika") || it == "dk" }) amount * 60 else amount
        return Daily.act(DailyAction.PressMedia(key, seconds.coerceIn(5, 600)), DailyTexts.media(key), DailyTexts.confirmMedia(key))
    }

    private val ordinals = listOf("(ilk|birinci|en ustteki|bastaki|1)", "(ikinci|2)", "(ucuncu|3)", "(dorduncu|4)", "(besinci|5)").map { Regex("^(listedeki |ekrandaki |cikan |su )*$it (cikan |siradaki )?(video|sarki|turku|klib|klip)\\w* (ac|cal|oynat|izle|dinle|izlet|gir|sec|tikla|bas|dokun)\\w*$") }

    /** "İkinci videoyu aç": counted on the page in front. */
    private fun nth(t: List<String>): Decision? {
        val text = t.filterNot { it in setOf("lutfen", "simdi", "hemen", "misin", "misiniz", "bana", "tamam") }.joinToString(" ")
        val n = ordinals.indexOfFirst { it.matches(text) }
        return if (n < 0) null else Daily.act(DailyAction.OpenNth(n), "Açıyorum.", "Açayım mı?")
    }

    private val isVideo = Regex("\\b(video|film|dizi|oynatma)\\w*")
    private val quicker = Regex("\\b(hizlandir|hizli)\\w*|\\bhiz\\w* (biraz )?(artir|arttir|yukselt)\\w*")
    private val slower = Regex("\\byavas\\w*|\\bhiz\\w* (biraz )?(azalt|dusur)\\w*")
    private val sharpness = Regex("^(video|goruntu|film|dizi)\\w* ((goruntu )?kalite\\w* )?(biraz |daha )*(net|kalite|artir|yukselt|arttir|dusur|azalt)\\w*( (yap|olsun|izle|getir|goster)\\w*)?$")

    /** "Videoyu hızlandır", "videonun hızını bir buçuk yap", "video kalitesini yükselt". */
    private fun player(t: List<String>): Decision? {
        val text = t.filterNot { it in setOf("lutfen", "simdi", "hemen", "misin", "misiniz", "bana", "bu", "su") }.joinToString(" ")
        if (t.size > 8 || !isVideo.containsMatchIn(text) || TOLD.containsMatchIn(text)) return null
        val a = when {
            Regex("\\bkalite|\\bnet(les|\\b)").containsMatchIn(text) && sharpness.matches(text) -> DailyAction.SetPlayer(sharper = !Regex("dusur|azalt").containsMatchIn(text))
            !Regex("\\b(hiz|yavas)").containsMatchIn(text) -> return null
            else -> DailyAction.SetPlayer(speed = speed(text) ?: return null)
        }
        return Daily.act(a, DailyTexts.player(a), DailyTexts.player(a))
    }

    private val TOLD = Regex("\\b(ac|bul|indir|ara|cek|gonder|nasil|neden|nerede)\\b|\\bhizli (ve|ofkeli)")

    private fun speed(text: String): Int? = when {
        Regex("\\bnormal|\\beski hiz|\\bkendi hiz").containsMatchIn(text) -> 100
        Regex("\\b(bir|1) (bucuk|5|nokta bes)\\b|\\b1[.,]5").containsMatchIn(text) -> 150
        Regex("\\b1[.,]?25|\\b(bir|1) (yirmi ?bes|25)\\b").containsMatchIn(text) -> 125
        Regex("\\b(yari|yarim|yarisi)\\w*|\\b0 ?[.,]? ?5\\b|\\bsifir (nokta )?bes\\b").containsMatchIn(text) -> 50
        Regex("\\b(iki|2)( kat\\w*| katina|x| yap\\w*| olsun)").containsMatchIn(text) -> 200
        quicker.containsMatchIn(text) -> if ("biraz" in text) 125 else 150
        slower.containsMatchIn(text) -> 75
        else -> null
    }

    /** One word while something plays: "durdur", "devam", "sonraki". */
    fun bare(t: List<String>): Decision? {
        val key = when (Daily.rest(t).joinToString(" ")) {
            "durdur", "duraklat", "dursun" -> MediaKey.PAUSE
            "sonraki", "siradaki", "sonrakine gec", "gec" -> MediaKey.NEXT
            "onceki", "oncekine gec" -> MediaKey.PREVIOUS
            "ileri sar", "ileri al", "ileri" -> MediaKey.FORWARD
            "geri sar" -> MediaKey.BACK
            else -> return null
        }
        return Daily.act(DailyAction.PressMedia(key), DailyTexts.media(key), DailyTexts.confirmMedia(key))
    }

    fun decide(t: List<String>): Decision? {
        move(t)?.let { return it }
        player(t)?.let { return it }
        nth(t)?.let { return it }
        val rest = Daily.rest(t)
        val next = rest.any { it.startsWith("siradaki") || it.startsWith("sonraki") || it.startsWith("oburu") || it == "digerine" }
        val previous = rest.any { it.startsWith("onceki") }
        val thing = rest.any(::isThing)
        val stop = rest.any { CommandWords.isVerbOf(it, "durdur", "kapat", "kes", "sustur", "duraklat") || it == "kapa" || it == "dursun" || it == "calmasin" }
        val on = rest.any { it == "devam" }
        val move = rest.any { CommandWords.isVerbOf(it, "gec", "ac", "cal", "atla", "don") }
        if (rest.any { !isThing(it) && it !in glue && !it.startsWith("siradaki") && !it.startsWith("sonraki") && !it.startsWith("onceki") && it != "digerine" && !it.startsWith("oburu") && it != "devam" && it != "kapa" && !CommandWords.isVerbOf(it, "durdur", "kapat", "kes", "sustur", "duraklat", "gec", "ac", "cal", "atla", "don") }) return null
        val key = when {
            thing && stop && !next -> MediaKey.PAUSE
            on && thing -> MediaKey.PLAY
            next && (thing || move) -> MediaKey.NEXT
            previous && thing -> MediaKey.PREVIOUS
            else -> return null
        }
        return Daily.act(DailyAction.PressMedia(key), DailyTexts.media(key), DailyTexts.confirmMedia(key))
    }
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
            // "10 dakika say", "5 dakika tut": counting with a length is a timer.
            (t.any { it in counting } && TurkishTime.parse(t)?.seconds != null) ||
            // A stopwatch counts up; only with a length is a timer meant.
            (t.any { it.startsWith("kronometre") } && TurkishTime.parse(t)?.seconds != null)
        val remind = t.any(::isRemind)
        val wake = t.any(::isWake)
        if (asksNext.containsMatchIn(t.joinToString(" ")) && TurkishTime.parse(t, bareHour = false)?.hour == null && t.size <= 8) return Decision.Say(DailyTexts.nextAlarm(facts.nextAlarm(), facts.now()))
        val warn = t.any(::isWarn)
        if (!alarm && !timer && !remind && !wake && !warn) return null
        if (timer && !alarm && t.any(::isOff) && t.all { isTimer(it) || isOff(it) || isGlue(it) || it in cancelGlue }) {
            return Daily.act(DailyAction.CancelTimer, DailyTexts.cancelTimer(), DailyTexts.confirmCancelTimer())
        }
        if ((alarm || remind) && t.any(::isOff)) return cancel(t)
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
        if (alarm && !remind && strangers(t, time) > MAX_STRANGERS) {
            // A time, "alarm" and "kur" were said: the rest may be a slip. It is read back, not handed on
            // (the cloud then set the alarm by hand on the clock's own page, at a wrong hour).
            if (!setting || strangers(t, time) > MAX_ODD_WORDS) return null
            val d = at(time, null, facts, mayAsk = true)
            return if (d is Decision.Act) Decision.Act(d.action, certain = false, readback = d.readback, announcement = d.announcement) else d
        }
        return at(time, label, facts, mayAsk = true)
    }

    /** "Akşam sekize kurduğun alarmı kapat", "sekizdeki alarmı iptal et", "bütün alarmları sil". */
    private fun cancel(t: List<String>): Decision? {
        val time = TurkishTime.parse(t, bareHour = true)
        val used = time?.used.orEmpty()
        val strange = t.withIndex().any { (i, w) -> i !in used && !isAlarm(w) && !isRemind(w) && !isOff(w) && !isGlue(w) && w !in cancelGlue }
        if (strange || time?.seconds != null) return null
        val hour = time?.hour
        if (hour == null) return cancelAct(DailyAction.CancelAlarm(all = t.any { it in allWords || it.startsWith("alarmlar") }))
        if (!time.ambiguous) return cancelAct(DailyAction.CancelAlarm(hour, time.minute))
        return Decision.Ask(DailyTexts.askPart(hour, time.minute), { answer ->
            val part = TurkishTime.partIn(answer.tokens)
            when {
                Daily.rejected(answer) -> Daily.CANCELLED
                part == null -> null
                else -> cancelAct(DailyAction.CancelAlarm(TurkishTime.inPart(hour, part), time.minute))
            }
        }, 2)
    }

    /** Every alarm at once is asked first; one alarm is easily set again. */
    fun cancelAct(a: DailyAction.CancelAlarm) = Daily.act(a, DailyTexts.cancelAlarm(a), DailyTexts.confirmCancelAlarm(a), certain = !a.all)

    private val allWords = setOf("butun", "hepsini", "hepsi", "tum", "tumunu")
    private val cancelGlue = allWords + setOf(
        "kurdugun", "kurdugum", "kurdugumuz", "kurulan", "kurulu", "kurmustun", "kurmustuk", "kurmustum", "kurdun", "kurduk", "kurdum", "olan", "calan", "calacak", "calmasin", "az", "once", "demin", "deminki", "onceki", "son", "acik", "etsene", "et", "eder",
    )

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
            w.raw.takeIf { range.none { it in used } && parts.none { p -> isRemind(p) || isAlarm(p) || (isGlue(p) && p !in keptInLabel && !w.raw.equals("su", ignoreCase = true)) } } // "su" is water, "şu" is glue
        }
        // "Şey ... ilacımı": searching for the word is no part of it.
        val kept = words.filterNot { w -> TurkishText.tokens(w).all { it in hesitation } }.ifEmpty { words }
        return kept.joinToString(" ").trim().takeIf { it.isNotEmpty() }?.take(MAX_LABEL)
    }

    private val hesitation = setOf("sey", "seyi", "sey yap", "yap", "yani", "hani", "iste", "neydi", "ee", "eee")

    /** What people have themselves reminded of: among several hearings of one sentence the one with such a word is right. */
    fun isUsualReminder(label: String): Boolean = TurkishText.tokens(label).any { w -> USUAL.any(w::startsWith) }
    private val USUAL = listOf(
        "ilac", "hap", "tansiyon", "seker", "insulin", "igne", "damla", "doktor", "hastane", "randevu", "tahlil", "yemek", "yemeg", "ocak", "ocag", "firin", "cay", "corba", "su ", "camasir", "bulasik", "namaz", "dua",
        "yuruyus", "spor", "toplanti", "ders", "fatura", "aramay", "almay", "icmey", "cop", "cicek", "cicegi", "kedi", "kopek", "mac", "dizi", "market", "pazar", "kek", "borek", "uyan", "kalk", "sulama", "kapatma", "odeme", "yikama", "krem", "vitamin", "torun", "okul",
    )

    /** "Alarmım kaçta", "yarın kaçta kalkacağım", "kurulu alarmım var mı": told, not opened. */
    private val asksNext = Regex(
        "\\balarm\\w* (saat )?(kaca|kacta|ne zaman)\\b|\\b(kacta|kaca|ne zaman) (alarm\\w*|uyanacagim|kalkacagim|uyandiracaksin|calacak)|\\b(kacta|ne zaman) (uyanmam|kalkmam) (lazim|gerek\\w*)|\\b(kurulu |acik |baska )alarm\\w* var( mi)?$|^(yarin |yarina |bu sabah |sabah |sabaha )?(icin )?alarm\\w* (kurulu|acik|var) (mi|mu)$",
    )

    private val counting = setOf("say", "sayar", "sayarmisin", "saysana", "sayin", "sayiver", "sayabilir", "tut", "tutar", "tutsana")

    private val keptInLabel = setOf("etmek", "ver", "ekle", "koy", "ac", "yap", "say", "tut", "telefon", "telefonu")

    private fun timer(time: SpokenTime?, facts: PhoneFacts, command: Command): Decision? {
        val seconds = time?.seconds
        if (seconds == null) {
            if (time?.hour != null) return at(time, null, facts, mayAsk = true)
            return Decision.Ask(DailyTexts.askTimer(), ::answerTimer, 0)
        }
        return timerAct(seconds)
    }

    private fun timerAct(seconds: Int, label: String? = null): Decision? {
        if (seconds !in 1..DailyAction.StartTimer.MAX_SECONDS) return null
        return DailyAction.StartTimer(seconds, label).let { Daily.act(it, DailyTexts.timer(it), DailyTexts.confirmTimer(it)) }
    }

    private fun answerTimer(answer: Command): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        TurkishTime.parse(answer.tokens)?.seconds?.let { return timerAct(it) }
        // "On beş": minutes were asked for.
        return TurkishTime.parse(answer.tokens + "dakika")?.seconds?.let(::timerAct)
    }

    /** "Akşam sekize kurduğun alarmı kapat" is no answer to "sabah mı, akşam mı?": it is a command of its own. */
    private fun isOwnCommand(answer: Command) = answer.tokens.size > 1 && answer.tokens.any(::isOff) || (answer.tokens.size > 3 && answer.tokens.any { isAlarm(it) || isRemind(it) || isTimer(it) }) || tellsSomethingElse(answer)

    /** "Bana bir fıkra anlat" has a "bir" in it and is no answer to "saat kaça?". */
    private fun tellsSomethingElse(answer: Command): Boolean {
        val t = answer.tokens
        val time = TurkishTime.parse(t, bareHour = true) ?: return false
        val used = time.used.map { t.getOrNull(it) }
        return used.all { it == "bir" } && strangers(t, time) >= 2
    }

    private fun answerWhen(answer: Command, label: String?, day: SpokenDay, facts: PhoneFacts): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        if (isOwnCommand(answer)) return null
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
            // An alarm rings only on a full minute: "2 dakika sonra" was up to a minute late. A timer counts seconds.
            if (s < SHORT_TIMER) return timerAct(s, label)!!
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
        if (isOwnCommand(answer)) return null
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
    private const val MAX_ODD_WORDS = 4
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
        return one(t, facts) ?: several(t, facts) ?: abilities(t, rest)
    }

    private fun one(t: List<String>, facts: PhoneFacts): Decision.Say? {
        val rest = Daily.rest(t)
        return (clock(t, rest, facts) ?: date(t, rest, facts) ?: battery(t, rest, facts)) as? Decision.Say
    }

    private val joiners = setOf("ve", "ile", "hem", "ayrica", "sonra")

    /** "Saat kaç ve bugün günlerden ne", "günü ve saati söyle": each question is answered, in the order it was asked. */
    private fun several(t: List<String>, facts: PhoneFacts): Decision.Say? {
        if (t.size !in 3..16) return null
        val said = LinkedHashSet<String>()
        var from = 0
        while (from < t.size) {
            // The longest stretch that is one question; "ve" may stand before it.
            val start = (from until t.size).firstOrNull { t[it] !in joiners } ?: break
            val end = (t.size downTo start + 1).firstOrNull { one(t.subList(start, it), facts) != null } ?: return bothNamed(t, facts)
            said += one(t.subList(start, end), facts)!!.text
            from = end
        }
        return if (said.size < 2) bothNamed(t, facts) else Decision.Say(said.joinToString(" "))
    }

    /** "Günü ve saati söyler misin": one verb for both. */
    private fun bothNamed(t: List<String>, facts: PhoneFacts): Decision.Say? {
        val day = t.any { it.startsWith("gun") || it.startsWith("tarih") }
        val asks = t.any { it.startsWith("kac") || it.startsWith("soyle") || it.startsWith("ne") || it.startsWith("ogren") }
        if (!day || !asks || t.none { it.startsWith("saat") } || Daily.rest(t).any { it !in clockWords && it !in dateWords && it !in joiners && it != "saatini" && it != "tarihini" }) return null
        val now = facts.now()
        return Decision.Say(DailyTexts.date(now.toLocalDate()) + " " + DailyTexts.clock(now.toLocalTime()))
    }

    private val abilityWords = setOf("neler", "nelere", "baska", "soyle", "soyler", "soylesene", "anlat", "anlatir", "say", "sayar", "seyler", "seyleri", "ozelliklerin", "ozelliklerini", "becerilerin", "yaptigin", "yaptiklarin", "yaptiklarini", "var", "yapiyorsun", "yaparsin", "yaparsiniz", "isler", "isleri", "is", "ise", "isi", "hangi", "yarar", "yararsin", "yariyorsun", "senin", "sana", "size", "konuda", "konularda", "yardim", "komutlar", "komut")

    /** "Ne yapabilirsin?", "Sana ne diyebilirim?", "Ne işe yararsın?": answered with examples, without the internet. */
    private fun abilities(t: List<String>, rest: List<String>): Decision? {
        val asks = rest.any {
            it.startsWith("yapabilir") || it.startsWith("yapabildi") || it.startsWith("yaparsin") || it.startsWith("yapiyorsun") || it.startsWith("ozellikler") || it.startsWith("yaptiklarin") || it.startsWith("yapabiliyor") || it.startsWith("diyebilir") || it.startsWith("sorabilir") ||
                it.startsWith("soyleyebilir") || it.startsWith("edebilir") || it.startsWith("yarar") || it.startsWith("yariyor")
        }
        // "Bu ne işe yarar?" asks about a thing, not about the assistant.
        val question = t.any { it in setOf("ne", "neler", "nelere", "hangi") } && t.none { it in setOf("bu", "su", "o", "bunu", "sunu", "onu") }
        if (rest.any { it == "kimsin" || it == "kimsiniz" } && rest.size <= 2 || (rest.any { it == "adin" || it == "ismin" || it == "adiniz" } && t.size <= 4 && t.any { it == "ne" || it == "nedir" || it == "soyle" })) return Decision.Say(DailyTexts.whoAmI())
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
    private val batteryWords = setOf("kac", "yuzde", "ne", "kadar", "kaldi", "kalmis", "var", "durumu", "durum", "nasil", "telefon", "telefonun", "telefonumun", "telefonda", "telefonumda", "soyle", "soyler", "bitti", "bitiyor", "bitmis", "bitecek", "az", "azaldi", "dolu", "doldu", "yeter", "yeterli", "nedir", "seviyesi", "goster", "gosterir", "oldu", "azalmis", "kaldigini", "suan", "mı", "dolmus", "oluyor", "cihazin", "olmuyor", "doluyor", "takili", "mi", "mu")

    private fun battery(t: List<String>, rest: List<String>, facts: PhoneFacts): Decision? {
        if (t.none(::isBattery) || rest.any { !isBattery(it) && it !in batteryWords }) return null
        val b = facts.battery() ?: return Decision.Say(DailyTexts.batteryUnknown())
        val asksCharging = t.any { it == "oluyor" || it == "olmuyor" || it == "doluyor" } || ("takili" in t)
        return Decision.Say(if (asksCharging) DailyTexts.charging(b.percent, b.charging) else DailyTexts.battery(b.percent, b.charging))
    }
}
