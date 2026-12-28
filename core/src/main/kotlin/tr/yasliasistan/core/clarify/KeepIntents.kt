package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.text.TurkishText

/**
 * Remembers where things are: "gözlüğümü çekmeceye koydum", later "gözlüğüm nerede". The sentence is kept among the
 * user's notes on the phone, nothing of it leaves the phone, and it is said back in the user's own words.
 */
internal object KeepIntents {
    private val put = Regex("^(koydum|biraktim|sakladim|koymustum|birakmistim|saklamistim|yerlestirdim|park ettim|park etmistim)$")
    private val where = Regex("^(nereye|nerede|nerde|hangi) .*(koy|birak|sakla|yerlestir|park)\\w*( et\\w*)?( hatirl\\w+( mu\\w*| mi\\w*)?| soyle\\w*| biliyor mu\\w*)?$")
    private val keep = Regex("^(?:bana |lütfen )?(?:şunu |bunu )?(?:unutma|aklında tut|aklında olsun|aklında bulunsun|hatırında tut)(?:lütfen)?\\s*[:,.]?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val keepLast = Regex("^(.+?)[,.]?\\s+(?:bunu |şunu |sakın )*(?:unutma|aklında tut|aklında olsun|aklında bulunsun|hatırında tut)$", RegexOption.IGNORE_CASE)
    private val here = setOf("buraya", "burada", "suraya", "surada")
    private val soft = setOf("ben", "bak", "lutfen", "simdi", "bugun", "az", "once", "demin", "ya", "bir", "acaba", "benim", "en", "son")

    private const val COUNT = "\\d+|yar[ıi]m|bir|iki|[üu][çc]|d[öo]rt|be[şs]|alt[ıi]|yedi|sekiz|dokuz|on|on be[şs]|on iki|yirmi|otuz|k[ıi]rk|k[ıi]rk be[şs]|birka[çc]|ka[çc]"
    private val everyHours = Regex("(\\bher )?\\b($COUNT) (saatte|dakikada) bir\\b|\\bher ($COUNT) (saatte|dakikada)\\b|\\b(her )?saat baş[ıi]\\b|\\b(her )?saat basi\\b|\\bher (saatte|dakika)( bir)?\\b", RegexOption.IGNORE_CASE)

    /** "İki saatte bir su içmemi hatırlat": clocks ring at a time or on days, not every few hours; said plainly, not half done. */
    private fun everyFewHours(command: Command, facts: PhoneFacts): Decision? {
        val t = command.tokens
        if (t.none { CommandWords.isVerbOf(it, "hatirlat", "kur", "uyar") } || !everyHours.containsMatchIn(t.joinToString(" "))) return null
        val what = command.raw.trim().trimEnd('.', '!').replace(everyHours, " ").replace(Regex("\\s+"), " ").trim()
        return Decision.Ask("Birkaç saatte bir çalan hatırlatma kuramıyorum, ama söylediğiniz saate kurarım; her saat için bir kez söylemeniz yeter. İlki kaçta olsun?", { a ->
            if (Daily.rejected(a) && a.tokens.size <= 3) Daily.CANCELLED else if (TurkishTime.parse(a.tokens) == null) null else TimeIntents.decide(Daily.joined(Command("${a.raw.trim().trimEnd('.')} $what")), facts)
        }, 0)
    }

    fun decide(command: Command, facts: PhoneFacts): Decision? {
        everyFewHours(command, facts)?.let { return it }
        val t = command.tokens
        if (t.size !in 2..16) return null
        val raw = command.raw.trim().trimEnd('.', '!', '?')
        val said = (keepLast.matchEntire(raw) ?: keep.matchEntire(raw))?.groupValues?.get(1)?.trim()
        val told = said ?: raw
        val words = TurkishText.tokens(told)
        val end = words.takeLast(2).joinToString(" ").let { if (it.startsWith("park ")) it else words.lastOrNull().orEmpty() }
        if (put.matches(end) && words.size in 3..12 && words.none { it.startsWith("nere") || it.startsWith("nerd") || it == "hangi" || it == "kime" }) {
            val thing = words.first { it !in soft }
            // "Arabamı buraya park ettim" says nothing later on: the place is asked for.
            if (words.any { it in here }) return Decision.Ask("Neresi olduğunu da söyleyin, aklımda tutayım. Örneğin: eksi ikinci kat, B 14.", { a -> place(a, told) }, 0)
            if (thing.matches(Regex(".*[iu]$")) || said != null) return note(told)
        }
        if (said != null && words.size >= 2) return if (tellsTime(words)) TimeIntents.decide(Daily.joined(Command("$told hatırlat")), facts) else note(told)
        // Asked for by name.
        val asked = t.filterNot { it in soft }
        val thing = asked.takeWhile { !Regex("^(nereye|nerede\\w*|nerde\\w*|neredeydi|hangi)$").matches(it) }
        if (thing.isEmpty() || thing.size > 4 || thing.size == asked.size) return null
        val rest = asked.drop(thing.size).joinToString(" ")
        val put = where.matches(rest)
        val simply = Regex("^(nerede|nerde|neredeydi|nerdeydi)( kald\\w*| ola\\w*| biliyor mu\\w*| hatirl\\w+.*)?$").matches(rest) && Notes.find(facts.notes(), thing) != null
        if (!put && !simply) return null
        return DailyAction.Note(DailyAction.Note.Deed.FIND, false, listOf(thing.joinToString(" "))).let { Daily.act(it, DailyTexts.noting(it), DailyTexts.confirmNote(it)) }
    }

    private fun place(answer: Command, told: String): Decision? {
        val said = answer.raw.trim().trimEnd('.', '!')
        return when {
            Daily.rejected(answer) && answer.tokens.size <= 3 -> Daily.CANCELLED
            said.isEmpty() || said.length > 120 -> null
            else -> note(told.split(Regex("\\s+")).filterNot { TurkishText.normalize(it) in here }.joinToString(" ") + ", yeri: $said")
        }
    }

    /** "Yarın ilacımı almayı unutma" is a reminder, not a thing to know. */
    private fun tellsTime(words: List<String>) = words.any { Regex("^(yarin|saat\\w*|aksam\\w*|sabah\\w*|dakika\\w*|haftaya|pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|\\d+)$").matches(it) }

    private fun note(text: String) = DailyAction.Note(DailyAction.Note.Deed.ADD, false, listOf(text.take(300))).let { Daily.act(it, "Aklımda tutuyorum.", "Aklımda tutayım mı?") }
}

/** Finds a note by a word of it, whatever its ending. */
internal object Notes {
    fun find(notes: List<String>, thing: List<String>): String? = notes.asReversed().firstOrNull { n ->
        val words = TurkishText.tokens(n)
        thing.all { asked -> words.any { same(asked, it) } }
    }

    /** "Gözlüğüm" and "gözlüğümü", "arabam" and "arabamı": the beginning is the same, at most the endings differ. */
    private fun same(a: String, b: String): Boolean {
        val common = a.commonPrefixWith(b).length
        return a == b || (common >= 3 && maxOf(a.length, b.length) - common <= 3)
    }
}
