package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.decision.TeachTopic

/**
 * "Öğret" mode (final plan, B3): "alarm kurmayı öğret", "fener açmayı öğretir misin", "bana öğret",
 * "ben yapayım". The teaching words are taken off, the job is read by the same rules as a normal
 * command ([inner]) and its answer is shown instead of done. "Nasıl" and "göster" alone do not start
 * it ("hava nasıl"). It holds for one job only: the next command is done by the assistant again.
 */
class TeachRule(
    private val inner: List<Rule>,
    /** B5: the job the assistant has just got stuck in ("öğret" alone then means that one). */
    private val unfinished: () -> String? = { null },
) : Rule {

    override fun apply(command: Command): Decision? {
        val t = command.tokens
        if (!isTeach(t)) return null
        val photo = t.any(CommandWords::isPhotoNoun) && t.any(CommandWords::isSendStem)
        // Sending a photo has its own guide, with the person asked for by the clarification rules.
        if (photo) return null
        // "Ayşe'ye yaz: bana örgü öğret" is a message; "Ayşe'ye mesaj yazmayı öğret" is a lesson.
        if ((MessageWords.isToPerson(command.raw) || t.any { CommandWords.isVerbOf(it, "yaz", "gonder", "yolla", "ilet") }) && !(isTeach(t.takeLast(2)) && t.any(::isInfinitive))) return null
        val job = strip(command)
        if (job.tokens.all(Daily::isPolite)) unfinished()?.let { return lesson(Command(it)) }
        if (job.tokens.all(Daily::isPolite)) return Decision.Ask(DailyTexts.askWhatToTeach(), ::answer, 0)
        return lesson(job)
    }

    private fun answer(answer: Command): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val job = strip(answer)
        if (job.tokens.all(Daily::isPolite)) return Decision.Say(DailyTexts.cannotTeach())
        return lesson(job)
    }

    private fun lesson(job: Command): Decision {
        val t = job.tokens
        place(t)?.let { return teach(DailyAction.Teach(topic = it)) }
        val first = inner.firstOrNull()?.apply(job)
        example(t, first)?.let { return teach(DailyAction.Teach(it)) }
        first?.let { return wrap(it, job) }
        reach(t)?.let { return teach(DailyAction.Teach(topic = it)) }
        // "Bluetooth öğret", "ekran döndürmeyi öğret": the thing alone; turning it on is the lesson.
        val other = inner.drop(1).firstNotNullOfOrNull { it.apply(job) }
            ?: Command((if (t.last().startsWith("dondur")) "ekran döndürmeyi" else job.raw) + " aç").let { on -> inner.firstOrNull()?.apply(on) }
        return if (other != null) wrap(other, job) else teach(DailyAction.Teach(goal = job.raw))
    }

    private fun wrap(d: Decision, job: Command): Decision = when (d) {
        is Decision.Act -> when (val a = d.action) {
            is Action.OpenSystemScreen -> Decision.Act(a.copy(guide = true), certain = true, readback = DailyTexts.confirmTeach(), announcement = DailyTexts.teach())
            Action.RequestContactsPermission -> d
            // No ready lesson for these: the way is asked for with the user's own words.
            is DailyAction.OpenPage, is DailyAction.OpenThing, is DailyAction.WithPerson, is DailyAction.GoHome, is DailyAction.SetHome -> teach(DailyAction.Teach(goal = job.raw))
            else -> teach(DailyAction.Teach(a))
        }
        is Decision.Choose -> d.options.firstOrNull()?.let { teach(DailyAction.Teach(it)) } ?: Decision.Say(DailyTexts.cannotTeach())
        // The answer would only fill in a detail a lesson does not need.
        is Decision.Ask -> teach(DailyAction.Teach(goal = job.raw))
        is Decision.Say, is Decision.Means, Decision.CannotDo -> d
    }

    /** "Alarm kurmayı öğret" without a time: the lesson uses an example instead of asking. */
    private fun example(t: List<String>, d: Decision?): Action? {
        if (d != null && d !is Decision.Ask) return null
        return when {
            t.any { it.startsWith("alarm") || it.startsWith("calar") || it.startsWith("uyan") || it.startsWith("hatirlat") } -> DailyAction.SetAlarm(EXAMPLE_HOUR, 0)
            t.any { it.startsWith("zamanlayici") || it.startsWith("sayac") } -> DailyAction.StartTimer(EXAMPLE_TIMER)
            t.any { it.startsWith("internet") || it.startsWith("wifi") } && d is Decision.Ask -> DailyAction.SetSwitch(tr.yasliasistan.core.decision.PhoneToggle.WIFI, true)
            t.any { it.startsWith("rehber") || it.startsWith("kisi") || it.startsWith("numara") } && t.any { CommandWords.isVerbOf(it, "ekle", "kaydet") } ->
                DailyAction.AddContact(null, null)
            else -> null
        }
    }

    /** "YouTube'da arama yapmayı", "internette aramayı", "haritada yer bulmayı": no query is needed. */
    private fun place(t: List<String>): TeachTopic? {
        val searches = t.any { CommandWords.isCallVerb(it) || it.startsWith("arama") || CommandWords.isVerbOf(it, "bul", "gir", "arat", "bak", "izle") || it == "tarifi" }
        return when {
            !searches -> null
            t.any { it.startsWith("youtube") || it.startsWith("yutup") || it.startsWith("video") } -> TeachTopic.YOUTUBE_SEARCH
            t.any { it.startsWith("harita") || it == "yol" || it == "adres" } -> TeachTopic.MAP_SEARCH
            t.any { it.startsWith("internet") || it.startsWith("google") } -> TeachTopic.WEB_SEARCH
            else -> null
        }
    }

    private fun reach(t: List<String>): TeachTopic? = when {
        t.any { CommandWords.isMessageNoun(it) || CommandWords.isSms(it) || it.startsWith("mesaj") } || (t.any(CommandWords::isWhatsApp) && t.any(CommandWords::isMessageVerb)) ->
            if (t.any(CommandWords::isWhatsApp)) TeachTopic.WHATSAPP else TeachTopic.MESSAGE
        t.any(CommandWords::isCallVerb) || t.any { it == "arama" } || (t.any { it.startsWith("telefon") } && t.any { CommandWords.isVerbOf(it, "et") }) -> TeachTopic.CALL
        else -> null
    }

    private fun teach(what: DailyAction.Teach) =
        Decision.Act(what, certain = true, readback = DailyTexts.confirmTeach(), announcement = DailyTexts.teach())

    companion object {
        private const val EXAMPLE_HOUR = 7
        private const val EXAMPLE_TIMER = 600

        /** "Öğretmeni ara" is a person; recognizer slips "öret", "öyret" are taken. */
        private fun isTeachWord(w: String) = TEACH.any { w.startsWith(it) } && !w.startsWith("ogretmen") && !w.startsWith("ogretim")
        private val TEACH = listOf("ogret", "oyret", "ograt")
        private val SELF_VERBS = setOf("yapayim", "yapacagim", "yaparim", "basayim", "deneyeyim")

        private fun isInfinitive(w: String) = w.length > 5 && INFINITIVE.containsMatchIn(w)
        private val INFINITIVE = Regex("(mayi|meyi|masini|mesini|mak|mek)$")
        private val HOW_IT_IS_DONE = Regex("(?:[iu]?l|[iu]?n)(?:[dt][iu]g[iu]n[iu]|[ae]cag[iu]n[iu]|[iu]r)$")
        private val WRAPPING = setOf("nasil", "nasi", "kendim", "adim", "yolunu", "seklini", "isterim", "istiyorum", "istedim", "istiyom", "goster", "gosterir", "bana")

        fun isTeach(t: List<String>): Boolean =
            t.any(::isTeachWord) ||
                ("kendim" in t && t.any { it in SELF_VERBS }) ||
                t.zipWithNext().any { (a, b) -> a == "ben" && b in SELF_VERBS } ||
                (t.any { it.startsWith("ogrenmek") || it == "ogreneyim" } && t.any { isInfinitive(it) && !it.startsWith("ogren") })

        /** The job alone, in request form: "alarm kurmayı öğretir misin" -> "alarm kur". */
        internal fun strip(command: Command): Command {
            val how = command.tokens.any { it == "nasil" || it == "nasi" }
            return Command(
                SpokenWords.of(command.raw).words.mapNotNull { w ->
                    val n = w.norm
                    when {
                        n.split(' ').any(::isTeachWord) || n.startsWith("ogrenmek") || n == "ogreneyim" || n in SELF_VERBS || n in WRAPPING -> null
                        isInfinitive(n) && w.raw.length == n.length -> w.raw.dropLast(INFINITIVE.find(n)!!.value.length)
                        how && w.raw.length == n.length && HOW_IT_IS_DONE.containsMatchIn(n) -> w.raw.dropLast(HOW_IT_IS_DONE.find(n)!!.value.length)
                        else -> w.raw
                    }
                }.joinToString(" "),
            )
        }
    }
}
