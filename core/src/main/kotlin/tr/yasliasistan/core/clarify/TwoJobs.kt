package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.llm.InAppSearch
import tr.yasliasistan.core.text.TurkishText

/**
 * "Feneri aç ve saat kaç söyle", "YouTube'u aç sonra Tarkan ara": two jobs said in one breath.
 *
 * A sentence is only cut where both halves are commands the phone's own rules are sure of, so the words of a
 * message, a note or a song name are never torn apart. What is not surely two jobs stays one sentence.
 */
object TwoJobs {
    /** [then] is what comes after [first]; null = the sentence was one job said in two halves, [first] is that job. */
    data class Split(val first: String, val then: String?)

    /** [judge]: what the phone's own rules make of a sentence, null when they do not know it. */
    fun of(said: String, judge: (String) -> Decision?): Split? {
        val words = opened(said.substringBefore('\n').trim().split(Regex("\\s+")))
        if (words.size !in 4..MAX_WORDS) return null
        val whole = lazy { judge(said) }
        if (actionOf(whole.value).let { it !is DailyAction.LookUp && isFreeText(it) }) return null
        for (cut in cuts(words)) {
            val head = words.take(cut.at).joinToString(" ").trimEnd(',', ';', '.', '!', '?')
            val tail = words.drop(cut.at + cut.length).joinToString(" ")
            val heard = judge(head) ?: continue
            // "Haritayı aç ve ...": which app is meant is clear enough once a second job follows.
            val app = (actionOf(heard) as? Action.OpenApp)?.app
            val first = sure(heard) ?: heard.takeIf { cut.said && (app != null || (it is Decision.Ask && !writes(head))) } ?: continue
            val action = actionOf(first)
            if (action !is DailyAction.LookUp && isFreeText(action)) continue
            if (app != null) {
                // "Trendyol'u aç ve terlik ara": looking for something belongs to the app just named.
                val inside = "${app.label}'da $tail"
                if (looksFor(tail) && !callsPeople(app) && !isOwnJob(judge(tail)) && (sure(judge(inside)) != null || InAppSearch.parse(inside, listOf(app)) != null)) return Split(inside, null)
                // "WhatsApp'ı aç ve Ayşe'ye mesaj at": the app only says how the person is reached.
                val from = "${app.label}'dan $tail"
                if (callsPeople(app)) return if (reachesSomebody(judge(from))) Split(from, null) else continue
            }
            val then = judge(tail)
            val second = sure(then)
            // "Atatürk kimdir ve ne zaman doğdu" is one question for the one who answers it.
            if (action is DailyAction.LookUp && (second == null || actionOf(second) is DailyAction.LookUp)) continue
            if (second == null) {
                val goesOn = when {
                    then is Decision.Ask -> cut.said || app != null || (action != null && actionOf(whole.value) == action)
                    !cut.said || first is Decision.Ask -> false
                    of(tail, judge)?.then != null -> true
                    // The second half is the cloud's work; the first one is done here, where the cloud could not.
                    else -> then == null && action != null && app == null && action !is DailyAction.Play && action !is DailyAction.Search && isOrder(tail)
                }
                if (!goesOn) continue
            } else {
                // "Kamerayı açıp selfie çek": the same thing said twice is done once.
                if (second == first || (action != null && action == actionOf(second))) return if (whole.value == null) Split(tail, null) else null
                // The rules already know the whole sentence and nothing of it would be lost.
                val all = sure(whole.value)
                val lost = action != null && actionOf(all) == action
                // "Müziği aç sesini kıs", "... ara ilk videoyu aç": the whole was only taken for its second half.
                val firstLost = app == null && action != null && actionOf(all) == actionOf(second) || actionOf(second) is DailyAction.OpenNth
                if (all != null && !lost && !firstLost && (!cut.said || all is Decision.Say || (app != null && actionOf(all) == actionOf(second)))) return null
            }
            return Split(head, tail)
        }
        return null
    }

    private class Cut(val at: Int, val length: Int, /** A joining word was said, it is not only guessed from the verb. */ val said: Boolean)

    private fun cuts(words: List<String>): List<Cut> {
        val t = words.map(TurkishText::normalize)
        val said = ArrayList<Cut>()
        val guessed = ArrayList<Cut>()
        for (i in MIN_WORDS..words.size - MIN_WORDS) {
            val joiner = JOINERS.firstOrNull { j -> i + j.size <= t.size && t.subList(i, i + j.size) == j }
            when {
                joiner != null ->
                    // "On dakika sonra", "öğleden sonra" is a time, not a joint.
                    if ((t.size - i - joiner.size >= MIN_WORDS || t.last() == "oku") && !(joiner.first() == "sonra" && isTime(t[i - 1]))) said += Cut(i, joiner.size, true)
                words[i - 1].last() in ",;.!?" -> said += Cut(i, 0, true)
                t[i - 1] in ORDERS -> guessed += Cut(i, 0, false)
            }
        }
        return said + guessed
    }

    private fun isTime(w: String) = TIME.matches(w)

    /** "YouTube'u açıp Tarkan ara" is "YouTube'u aç ve Tarkan ara". */
    private fun opened(words: List<String>): List<String> = words.dropWhile { TurkishText.normalize(it).trimEnd(',') in FIRST }.flatMapIndexed { i, w ->
        val verb = if (i == 0) null else BY_DOING[TurkishText.normalize(w)]
        if (verb == null) listOf(w) else listOf(verb, "ve")
    }

    private fun sure(d: Decision?): Decision? = when (d) {
        is Decision.Say -> d
        is Decision.Act -> d.takeIf { it.certain && it.action !is DailyAction.Teach }
        else -> null
    }

    private fun actionOf(d: Decision?): Action? = (d as? Decision.Act)?.action

    /** The user's own words follow: whatever comes after "ve" may be a part of them. */
    private fun isFreeText(a: Action?) = a is Action.MessageContact || a is DailyAction.Note || a is DailyAction.WriteComment || a is DailyAction.AddEvent ||
        a is DailyAction.LookUp || (a as? DailyAction.StartTimer)?.label != null || (a as? DailyAction.SetAlarm)?.label != null

    /** A message still waiting for its receiver: its words may go on after "ve". */
    private fun writes(head: String) = TurkishText.tokens(head).any { CommandWords.isMessageNoun(it) || CommandWords.isVerbOf(it, "yaz", "gonder", "soyle", "ilet") }

    private fun callsPeople(app: InstalledApp) = app.packageName.startsWith("com.whatsapp")

    /** "İlk videoyu oynat" is about what is on the screen, not a name to look for. */
    private fun isOwnJob(d: Decision?) = actionOf(sure(d)).let { it != null && it !is DailyAction.Play && it !is DailyAction.Search }

    private fun reachesSomebody(d: Decision?) = d is Decision.Ask || actionOf(d).let { it is Action.MessageContact || it is Action.CallContact || it is Action.SendPhoto }

    private fun isOrder(tail: String) = CommandWords.isVerbOf(
        TurkishText.normalize(tail.trimEnd('.', '!', '?').substringAfterLast(' ')),
        "ac", "kapat", "gir", "bak", "git", "goster", "bul", "ara", "indir", "sil", "ekle", "degistir", "ayarla", "oku", "begen", "yap", "cevir", "kaydet",
    )

    private fun looksFor(tail: String): Boolean {
        val last = TurkishText.normalize(tail.trimEnd('.', '!', '?').substringAfterLast(' '))
        return CommandWords.isVerbOf(last, "ara", "bul", "arat", "cal", "oynat", "ac", "izle", "dinle")
    }

    private val FIRST = setOf("once", "ilk once", "oncelikle")
    private val JOINERS = listOf(
        "ve sonra da", "ve ondan sonra", "ondan sonra da", "ve daha sonra", "ve ardindan", "ve bir de", "ve sonra", "ondan sonra", "bundan sonra", "daha sonra", "ardindan da",
        "sonra da", "bir de", "hem de", "ve", "sonra", "ardindan", "arkasindan", "ayrica", "birde",
    ).map { it.split(' ') }
    private val ORDERS = setOf("ac", "kapat", "goster", "cal", "kis", "yukselt", "cek", "soyle", "yak", "sondur", "baslat", "durdur", "don", "gir", "ara", "arat", "artir", "azalt", "parlat", "buyut", "kucult", "karart")
    private val BY_DOING = mapOf(
        "acip" to "aç", "girip" to "gir", "kapatip" to "kapat", "kisip" to "kıs", "donup" to "dön", "durdurup" to "durdur", "yukseltip" to "yükselt", "azaltip" to "azalt", "artirip" to "artır",
        "yakip" to "yak", "sondurup" to "söndür", "cekip" to "çek",
    )
    private val TIME = Regex("^(saniye|dakika|dk|saat|gun|hafta|ay|yil|sene|ogleden|yemekten|isten|okuldan|namazdan|kahvaltidan|bucuk|ceyrek|biraz|az)$")
    private const val MIN_WORDS = 2
    private const val MAX_WORDS = 24
}
