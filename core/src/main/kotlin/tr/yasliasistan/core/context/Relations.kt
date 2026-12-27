package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.clarify.Daily
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.RestoreIntents
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.MediaKey
import tr.yasliasistan.core.decision.Restorable
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.SystemScreen
import tr.yasliasistan.core.decision.VolumeChange

/**
 * What a few words mean next to the job done just before. The meaning belongs to no job: "bir tık daha" is
 * [AGAIN] after the text size, after the volume and after the brightness alike. The cloud answers in the same
 * terms, so what is learned in one place holds everywhere ([PhraseBook]).
 */
enum class Relation(val wire: String) {
    /** The same step once more, in the same direction. */
    AGAIN("bir_daha"),

    /** The same thing the other way round. */
    OPPOSITE("tersi"),

    /** Take the last job back. */
    UNDO("geri_al");

    companion object {
        fun ofWire(s: String?) = entries.firstOrNull { it.wire == s }
    }
}

/** Turns a [Relation] and the last job into the job wanted now; null when the two do not fit. */
internal object Relations {

    fun apply(relation: Relation, last: Action?): Decision.Act? = when (relation) {
        Relation.AGAIN -> direction(last)?.let { step(last, it) }
        Relation.OPPOSITE -> direction(last)?.let { step(last, !it) } ?: turned(last)
        Relation.UNDO -> undone(last) ?: apply(Relation.OPPOSITE, last)
    }

    /** One step up or down of whatever was changed last. */
    fun step(last: Action?, up: Boolean): Decision.Act? = when (last) {
        is Action.AdjustVolume -> volume(up, last.target)
        is DailyAction.SetVolumeLevel -> volume(up, last.target)
        // Something plays: "biraz daha aç" is about how loud it is.
        is DailyAction.Play, is DailyAction.PressMedia -> volume(up, SoundTarget.MEDIA)
        is Action.OpenSystemScreen -> if (last.guide) null else screen(last, up)
        // "Yukarı" is what lies above.
        is DailyAction.ScrollPage -> scroll(down = !up)
        else -> AmountShift.step(last, up)
    }

    /** The other state of a switch. */
    fun turned(last: Action?): Decision.Act? = when (last) {
        is DailyAction.SetSwitch -> switchTo(last, !last.on)
        is DailyAction.Torch -> torch(!last.on)
        is DailyAction.Silence -> silence(!last.on)
        else -> null
    }

    /** The last switch brought to [on]; asked for the state it already has, it is simply done again (and says so). */
    fun turnedTo(last: Action?, on: Boolean): Decision.Act? = when (last) {
        is DailyAction.SetSwitch -> switchTo(last, on)
        is DailyAction.Torch -> torch(on)
        is DailyAction.PressMedia -> media(if (on) MediaKey.PLAY else MediaKey.PAUSE)
        is DailyAction.Play -> if (on) null else media(MediaKey.PAUSE)
        else -> null
    }

    /** "Kapat", "iptal et": the switch goes off again, the alarm is cancelled, the song stops; null = nothing to take back. */
    fun takenBack(last: Action?): Decision.Act? =
        if (last is DailyAction.PressMedia && last.key == MediaKey.PAUSE) null else turnedTo(last, false) ?: undone(last)

    private fun undone(last: Action?): Decision.Act? = when (last) {
        is DailyAction.SetAlarm -> cancelAlarm(last)
        is DailyAction.StartTimer, is DailyAction.ExtendTimer -> cancelTimer()
        is DailyAction.MoveAlarm -> cancelAlarm(last.to)
        is DailyAction.CancelAlarm -> last.hour?.let { h -> DailyAction.SetAlarm(h, last.minute).let { act(it, DailyTexts.alarm(it), DailyTexts.confirmAlarm(it)) } }
        is DailyAction.Play -> media(MediaKey.PAUSE)
        is DailyAction.PressMedia -> media(if (last.key == MediaKey.PAUSE) MediaKey.PLAY else MediaKey.PAUSE)
        else -> null
    }

    /** "Eski haline getir" without saying what: whatever was changed last goes back to where it was before. */
    fun restored(last: Action?): Decision.Act? = when {
        last is Action.OpenSystemScreen && !last.guide -> RestoreIntents.act(if (last.screen == SystemScreen.BRIGHTNESS) Restorable.BRIGHTNESS else Restorable.TEXT_SIZE)
        last is Action.AdjustVolume && last.target == SoundTarget.MEDIA || last is DailyAction.SetVolumeLevel && last.target == SoundTarget.MEDIA -> RestoreIntents.act(Restorable.SOUND)
        else -> null
    }

    fun cancelAlarm(a: DailyAction.SetAlarm) = DailyAction.CancelAlarm(a.hour, a.minute).let { act(it, DailyTexts.cancelAlarm(it), DailyTexts.confirmCancelAlarm(it)) }
    fun cancelTimer() = act(DailyAction.CancelTimer, DailyTexts.cancelTimer(), DailyTexts.confirmCancelTimer())
    fun media(key: MediaKey) = act(DailyAction.PressMedia(key), DailyTexts.media(key), DailyTexts.confirmMedia(key))

    private fun direction(last: Action?): Boolean? = when (last) {
        is Action.AdjustVolume -> if (last.change == VolumeChange.SHOW) null else last.change == VolumeChange.UP
        is Action.OpenSystemScreen -> last.raise
        is DailyAction.ScrollPage -> !last.down
        else -> AmountShift.direction(last)
    }

    fun scroll(down: Boolean) = DailyAction.ScrollPage(down).let { act(it, DailyTexts.scrolling(it), DailyTexts.confirmScrolling(it)) }

    private fun volume(up: Boolean, target: SoundTarget) =
        Action.AdjustVolume(if (up) VolumeChange.UP else VolumeChange.DOWN, target).let { act(it, DailyTexts.soundStep(it), DailyTexts.confirmSoundStep(it)) }

    private fun screen(last: Action.OpenSystemScreen, up: Boolean) =
        Action.OpenSystemScreen(last.screen, up).let { act(it, DailyTexts.screenStep(it.screen, up), DailyTexts.confirmScreenStep(it.screen, up)) }

    private fun switchTo(s: DailyAction.SetSwitch, on: Boolean) = s.copy(on = on).let { act(it, DailyTexts.switching(it), DailyTexts.confirmSwitch(it)) }
    private fun torch(on: Boolean) = act(DailyAction.Torch(on), DailyTexts.torch(on), DailyTexts.confirmTorch(on))
    private fun silence(on: Boolean) = DailyAction.Silence(on).let { act(it, DailyTexts.silence(it), DailyTexts.confirmSilence(it)) }
    private fun act(a: Action, announcement: String, readback: String) = Decision.Act(a, certain = true, readback = readback, announcement = announcement)
}

/**
 * Short words that only make sense after another job: "bir tık daha", "biraz daha kıs", "yetmedi", "çok oldu",
 * "iptal et", "kapat". Every word has to be one of these (or one learned as such, [soft]); a sentence that names
 * its own subject belongs to the ordinary rules.
 */
internal object FollowUpCommands {

    /** "A little", in the many ways people say it. Others are learned ([PhraseBook]) or taken from their place ([SpokenAmounts]). */
    val amounts = setOf(
        "tik", "tikcik", "azicik", "azcik", "birazcik", "biraz", "kademe", "nebze", "gidim", "gidimcik", "tutam", "parmak", "parca", "miktar", "ufak", "ufacik", "minik", "hafif", "hafifce",
        "zirnik", "damla", "milim", "santim", "dirhem", "kirinti", "cimdik", "nefes", "adim", "basamak", "cizgi",
    )

    /** Words of amount and joining words; none of them says what is to be done. */
    private val little = amounts + setOf(
        "daha", "az", "cok", "iyice", "tane", "boy", "derece", "numara", "kez", "kere", "defa", "sefer",
        "yine", "gene", "tekrar", "hala", "halen", "oldu", "hele", "sey", "oyle", "boyle", "ayni", "sekilde", "sonuncuyu", "sonuncu", "son",
    )
    private val upWords = setOf("yuksek", "buyuk", "artsin", "buyusun", "yukselsin", "yukari", "acilsin", "parlak", "yukselt", "buyut")
    private val downWords = setOf("kisik", "kucuk", "alcak", "azalsin", "kuculsun", "asagi", "kisilsin", "dusuk", "dussun")
    private val notEnough = setOf("yetmedi", "yetmez", "yetmiyor", "yetersiz", "duyamiyorum", "duymuyorum", "goremiyorum", "gormuyorum", "okuyamiyorum")
    private val tooMuch = setOf("fazla", "fazlaydi", "abarttin", "abartma")
    private val goOn = setOf("devam", "yap", "olsun", "yapsana", "yapar", "et", "eder", "yapin")
    private val back = setOf("iptal", "vazgectim", "vazgec", "gerial", "eskisi", "eski", "haline", "geri", "gibi", "onceki", "getir", "dondur", "cevir", "al", "alir")

    /** How it is now, as a complaint: "çok küçük", "hâlâ kısık". */
    private val tooBig = setOf("yuksek", "buyuk", "parlak")
    private val tooSmall = setOf("kisik", "kucuk", "alcak", "dusuk")

    private fun isUp(w: String) = w in upWords || CommandWords.isVerbOf(w, "ac", "artir", "arttir", "yukselt", "buyut", "cogalt", "parlat", "fazlalastir")
    private fun isDown(w: String) = w in downWords || CommandWords.isVerbOf(w, "kis", "azalt", "dusur", "alcalt", "kucult", "indir", "karart")
    private fun isOff(w: String) = CommandWords.isVerbOf(w, "kapat", "sondur", "durdur", "sustur") || w == "kapa"
    private fun isBack(w: String) = w in back || CommandWords.isVerbOf(w, "sil")

    /** What is left after the words known here; the cloud's answer teaches these ([PhraseBook.learn]). */
    fun strangers(tokens: List<String>, soft: Set<String> = emptySet()) =
        content(tokens).filterNot { it in little || SpokenAmounts.isCount(it) || it in soft || isUp(it) || isDown(it) || isOff(it) || isBack(it) || it in notEnough || it in tooMuch || it in goOn }

    fun hasDirectionOrMore(tokens: List<String>) = tokens.any { isUp(it) || isDown(it) || it == "daha" || it == "tik" }

    /**
     * "Bi zerre daha büyüt": a word standing between "bir" and "daha" next to a verb of size can only be an amount.
     * Not with "aç" ("bir şarkı daha aç").
     */
    private fun oddAmounts(t: List<String>): List<String> = SpokenAmounts.oddWords(t) { (isUp(it) || isDown(it)) && !CommandWords.isVerbOf(it, "ac") }

    /** One of the words is an order of its own. */
    fun namesAnAct(tokens: List<String>) = tokens.any { CommandWords.isVerbOf(it, "ara", "yaz", "gonder", "at", "cal", "oku", "goster", "bul", "kur", "sil", "gec", "git", "gir", "cik", "ver", "al", "koy", "soyle", "anlat", "kapat", "durdur", "oynat", "cek", "yolla") }

    fun content(tokens: List<String>) = tokens.filterNot { it != "biraz" && Daily.isPolite(it) && it != "tekrar" }

    fun of(command: Command, last: Action?, soft: Set<String> = emptySet()): Decision.Act? {
        last ?: return null
        AmountShift.of(command, last, soft)?.let { return it }
        return ordinary(command, last, soft + oddAmounts(command.tokens))
    }

    private fun ordinary(command: Command, last: Action, soft: Set<String>): Decision.Act? {
        val t = command.tokens
        val words = content(t)
        if (words.isEmpty() || t.size > MAX_WORDS || strangers(t, soft).isNotEmpty()) return null
        val more = words.any { it == "daha" || it == "tik" || it in soft || it == "tekrar" || it == "yine" || it == "gene" }
        val up = words.any(::isUp)
        val down = words.any(::isDown)
        val off = words.any(::isOff)
        if (takesBack(command, last)) return Relations.takenBack(last)
        // Time has its own words for more and less, and a page is only gone up and down.
        if (AmountShift.direction(last) != null && (up || down || words.none { it in notEnough || it in tooMuch || it == "daha" || isBack(it) || isOff(it) || (it == "oldu" && "cok" in words) })) return null
        if (last is DailyAction.ScrollPage && words.any { (isUp(it) || isDown(it)) && it != "yukari" && it != "asagi" }) return null
        val undo = words.any { it in setOf("iptal", "vazgectim", "vazgec", "gerial") || CommandWords.isVerbOf(it, "sil") } ||
            (words.any { it == "geri" } && t.any { it == "al" }) || (words.any { it == "eski" || it == "eskisi" || it == "onceki" } && words.size > 1)
        return when {
            words.any { it == "eski" || it == "eskisi" || it == "onceki" } -> Relations.restored(last) ?: Relations.apply(Relation.UNDO, last)
            undo -> Relations.apply(Relation.UNDO, last)
            up && down -> null
            // "Çok küçük", "hâlâ kısık", "fazla büyük oldu": how it is, not where it should go.
            "daha" !in words && words.any { it in tooBig || it in tooSmall } && words.any { it in setOf("cok", "hala", "halen", "yine", "gene", "oldu", "biraz") || it in tooMuch } ->
                Relations.step(last, up = words.any { it in tooSmall })
            // "Çok oldu", "fazla oldu": too far.
            !more && (words.any { it in tooMuch } || ("cok" in words && "oldu" in words)) -> Relations.apply(Relation.OPPOSITE, last)
            // "Hâlâ küçük", "yetmedi", "yine duyamıyorum": not far enough.
            words.any { it in notEnough } || words.any { it == "hala" || it == "halen" } -> Relations.apply(Relation.AGAIN, last)
            off -> Relations.takenBack(last)
            up || down -> Relations.step(last, up) ?: if (up) Relations.turnedTo(last, true) else null
            more || words.any { it in goOn } || words.all { it == "biraz" || it in little } -> Relations.apply(Relation.AGAIN, last)
            else -> null
        }
    }

    /** "İptal et", "kapat", "durdur" right after a job that can be taken back: the job is meant, not the assistant. */
    fun takesBack(command: Command, last: Action?): Boolean {
        val words = content(command.tokens)
        val playing = last is DailyAction.Play || (last is DailyAction.PressMedia && last.key != MediaKey.PAUSE)
        return words.isNotEmpty() && words.size <= 3 && Relations.takenBack(last) != null &&
            words.any { it == "iptal" || it.startsWith("vazgec") || isOff(it) || CommandWords.isVerbOf(it, "sil") || (playing && it in setOf("dur", "sus", "kes")) } &&
            words.all { it in setOf("iptal", "et", "eder", "edin", "vazgec", "vazgectim", "dur", "sus", "kes") || isOff(it) || CommandWords.isVerbOf(it, "sil") }
    }

    /** "Durdur", "kapat", "dur", "sus": what is said to something that plays, and nothing else with it. */
    fun stopsSound(command: Command): Boolean {
        val words = content(command.tokens)
        return words.isNotEmpty() && words.size <= 3 && words.all { it in setOf("dur", "sus", "kes", "sussun", "dursun", "duraklat", "kesin", "ses", "sesi", "sesini") || isOff(it) } && words.any { !it.startsWith("ses") }
    }

    /** Of these, the words nobody says about a lamp or a switch. */
    fun saysStop(command: Command) = command.tokens.any { it in setOf("dur", "sus", "kes", "dursun", "sussun", "duraklat") || CommandWords.isVerbOf(it, "durdur", "sustur") }

    /** "Yanlış anladın", "onu demedim": the last job was not what was meant. */
    fun isWrong(t: List<String>): Boolean = t.size <= 5 && WRONG.containsMatchIn(t.joinToString(" "))

    private val WRONG = Regex("\\b(yanlis (anladin|yaptin|oldu)\\w*|onu (demedim|istemedim|kastetmedim)|oyle demedim|bunu (istemedim|demedim)|ben (onu|oyle) demedim)\\b")
    private const val MAX_WORDS = 7
}
