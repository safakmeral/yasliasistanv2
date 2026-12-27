package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.Daily
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.StoreDeed
import tr.yasliasistan.core.text.TurkishText

/**
 * "Hayır, Ezel'i aç", "onu değil, Çukur'u", "öyle değil, sesi kıs": harmless jobs are done without asking, so being
 * put right afterwards has to be just as easy. Gives the sentence that was really wanted.
 */
internal object Corrections {
    private val no = setOf("hayir", "yok", "yo", "yoo", "yanlis", "degil", "olmadi", "olmaz")
    private val pointing = setOf("onu", "bunu", "sunu", "o", "bu", "su", "oyle", "boyle", "ondan", "bundan", "ben", "sana", "dedim", "demedim", "istedim", "istemedim", "ya", "ama", "sey", "yani", "aslinda", "yerine", "onun")

    /** What is left may be a thank-you or the end of the talk, never a title. */
    private val nothing = Regex("^(gerek\\w*|tesekkur\\w*|sag|ol|sagol|tamam|bir|sey|iste\\w*|kalsin|bosver\\w*|vazgec\\w*|iptal|et|dur|kapat|yeter|baska|bu|kadar|simdilik|sonra|yok|hic\\w*)$")

    /** [text] without its "no"; null when it is no correction. [last]: the job done just before. */
    fun of(text: String, last: Action?): String? {
        val raw = text.trim().trimEnd('.', '!', '?').split(Regex("\\s+"))
        val norm = raw.map { TurkishText.normalize(it).trim(',', '.', ' ') }
        // "Hayır ...", or "onu değil ...", "Ezel değil ...": the no stands at the beginning or right after what was wrong.
        val at = norm.indexOfLast { it in no }
        if (at < 0 || at > MAX_LEAD || at == raw.lastIndex) return null
        if (norm[at] != "degil" && norm.take(at).any { it !in no && it !in pointing }) return null
        val rest = raw.drop(at + 1).dropWhile { TurkishText.normalize(it).trim(',') in pointing }
        val words = rest.flatMap { TurkishText.tokens(it) }
        if (words.isEmpty() || words.all { nothing.matches(it) || Daily.isPolite(it) }) return null
        val said = rest.joinToString(" ")
        if (FollowUpCommands.namesAnAct(words) || hasVerb(words)) return said
        if (words.size > MAX_NAME) return null
        // Only the name: the same job with it.
        val name = rest.joinToString(" ") { it.trim(',').substringBefore('\'').substringBefore('’') }
        return when (last) {
            is DailyAction.Play -> "YouTube'da $name aç"
            is DailyAction.Search -> when (last.place) {
                tr.yasliasistan.core.decision.SearchPlace.WEB -> "internette $name ara"
                tr.yasliasistan.core.decision.SearchPlace.IMAGES -> "internette $name resmi ara"
                tr.yasliasistan.core.decision.SearchPlace.MAP -> "haritada $name ara"
                tr.yasliasistan.core.decision.SearchPlace.ROUTE -> "$name yol tarifi"
                tr.yasliasistan.core.decision.SearchPlace.YOUTUBE -> "YouTube'da $name ara"
            }
            is DailyAction.StoreJob -> if (last.deed == StoreDeed.INSTALL) "$name uygulamasını indir" else "$name uygulamasını güncelle"
            is DailyAction.FindPharmacy -> "$name nöbetçi eczane"
            is Action.OpenApp -> "$name aç"
            is Action.CallContact -> "$name ara"
            else -> null
        }
    }

    private fun hasVerb(words: List<String>) = words.any { tr.yasliasistan.core.clarify.CommandWords.isVerbOf(it, "ac", "indir", "yukle", "kis", "artir", "azalt", "yukselt", "buyut", "kucult", "izle", "dinle", "guncelle", "baslat", "durdur", "yap", "ayarla", "iptal", "don", "cal") }

    private const val MAX_LEAD = 4
    private const val MAX_NAME = 5
}

/** "Bir iki fiske kadar daha küçült", "iki kademe kıs": how many steps, and words of amount nobody could list. */
internal object SpokenAmounts {
    private val counts = mapOf("bir" to 1, "bi" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5, "birkac" to 2, "kac" to 2, "2" to 2, "3" to 3, "4" to 4, "5" to 5)
    private val notAmount = Regex("^(yuzde|saat|dakika|saniye|gun|sarki\\w*|video\\w*|alarm\\w*|mesaj\\w*|numara\\w*|sayfa\\w*|bin|yuz)$")

    fun isCount(w: String) = w in counts || w == "kadar"

    /** The words between the number and the verb: "fiske" in "bir iki fiske kadar daha küçült". */
    fun oddWords(t: List<String>, isSizeVerb: (String) -> Boolean): List<String> {
        if (t.none(isSizeVerb)) return emptyList()
        val first = t.indexOfFirst { it in counts }
        if (first < 0) return emptyList()
        val from = (first until t.size).first { it == t.size - 1 || t[it + 1] !in counts } + 1
        return t.drop(from).takeWhile { it != "daha" && it != "kadar" && !isSizeVerb(it) }.takeIf { odd -> odd.size <= 2 && odd.none { it.length < 3 || notAmount.matches(it) } }.orEmpty()
    }

    /** 1 when no number of steps was said. */
    fun steps(t: List<String>): Int {
        if (t.any { notAmount.matches(it) }) return 1
        val first = t.indexOfFirst { it in counts }
        if (first < 0) return 1
        return t.drop(first).takeWhile { it in counts }.maxOf(counts::getValue)
    }

    /** [act] taken as many steps at once as were said. */
    fun counted(command: Command, action: Action): Action {
        val n = steps(command.tokens)
        return when {
            n <= 1 -> action
            action is Action.AdjustVolume && action.steps == 1 && action.change != tr.yasliasistan.core.decision.VolumeChange.SHOW -> action.copy(steps = n)
            action is Action.OpenSystemScreen && action.steps == 1 && action.raise != null && action.percent == null && !action.guide -> action.copy(steps = n)
            else -> action
        }
    }
}
