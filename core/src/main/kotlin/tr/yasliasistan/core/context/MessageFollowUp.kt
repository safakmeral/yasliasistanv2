package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.clarify.Daily
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.MessageWords
import tr.yasliasistan.core.clarify.SpokenWords
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.MessageChannel

/**
 * Right after a message: "şunu da yaz: yarın geliyorum" goes to the same person in the same app, "aynısını
 * Ayşe'ye de gönder" sends the same words to somebody else. Like every message it is read back and waits for
 * a yes.
 */
internal object MessageFollowUp {

    fun of(command: Command, last: Action?): Decision? {
        val m = last as? Action.MessageContact ?: return null
        val words = SpokenWords.of(command.raw).words
        if (words.isEmpty() || namesSomebody(words)) return null
        val lead = LEADS.firstOrNull { l -> words.size >= l.size && l.indices.all { words[it].norm == l[it] } } ?: return null
        var rest = words.drop(lead.size)
        if (rest.isNotEmpty() && isWrite(rest.first().norm)) {
            rest = rest.drop(1).dropWhile { it.norm in setOf("ki", "lutfen", "misin", "ona") }
        } else {
            val at = rest.indexOfLast { isWrite(it.norm) }
            if (at < 0 || rest.drop(at + 1).any { it.norm !in setOf("misin", "misiniz", "lutfen", "ona") }) return null
            rest = rest.take(at)
        }
        rest = rest.dropWhile { it.norm == "ona" || it.norm == "mesaj" || it.norm == "sey" }.dropLastWhile { it.norm in setOf("diye", "ona", "mesaj") }
        if (rest.all { it.norm in setOf("bir", "sey", "daha", "mesaj", "de", "da") }) return Decision.Ask(DailyTexts.askMessageText(), { answer(it, m) }, 0)
        return message(m, rest.joinToString(" ") { it.raw })
    }

    /** "Aynısını Ayşe'ye de gönder" as a whole command; null = something else. */
    fun toAnother(command: Command, last: Action?): Command? {
        val m = last as? Action.MessageContact ?: return null
        val text = m.text ?: return null
        val words = SpokenWords.of(command.raw).words
        if (words.size > MAX_WORDS || words.none { it.norm in SAME } || words.none { isWrite(it.norm) } || !namesSomebody(words)) return null
        val person = words.filterNot { it.norm in SAME || isWrite(it.norm) || Daily.isPolite(it.norm) || CommandWords.isMessageNoun(it.norm) || it.norm == "seyi" }
        if (person.isEmpty() || person.size > 3) return null
        val how = if (m.channel is MessageChannel.WhatsApp) " WhatsApp'tan " else " "
        return Command(person.joinToString(" ") { it.raw } + how + text + " diye mesaj yaz")
    }

    private fun answer(answer: Command, m: Action.MessageContact): Decision? {
        if (answer.tokens.size <= 2 && Daily.rejected(answer)) return Daily.CANCELLED
        return MessageWords.answerText(answer.raw).takeIf(String::isNotEmpty)?.let { message(m, it) }
    }

    private fun message(m: Action.MessageContact, raw: String): Decision {
        val text = raw.trim().replaceFirstChar { if (it == 'i') 'İ' else it.uppercaseChar() }.take(MAX_TEXT)
        val app = (m.channel as? MessageChannel.WhatsApp)?.app?.label ?: "Mesajlar"
        return Decision.Act(m.copy(text = text), certain = true, readback = DailyTexts.confirmMessageText(m.contact.displayName, app, text), announcement = "Mesajı hazırlıyorum.")
    }

    /** "Ayşe'ye", "anneme": the message is for this person, not for the last one. */
    private fun namesSomebody(words: List<SpokenWords.Word>) = words.take(5).any { w ->
        (w.ending in setOf("e", "a", "ye", "ya", "ne", "na") && !CommandWords.isWhatsApp(w.norm)) || KIN.containsMatchIn(w.norm)
    }

    private fun isWrite(w: String) = CommandWords.isVerbOf(w, "yaz", "gonder", "yolla", "at", "ilet", "ekle", "soyle")

    private val LEADS = listOf(
        "sunu da", "bunu da", "sunuda", "bunuda", "bir de sunu", "bi de sunu", "bir de", "bi de", "birde", "bide", "ayrica sunu", "ayrica", "ustune", "arkasindan", "sonra da", "ona sunu da", "ona da", "bir mesaj daha", "bir sey daha",
    ).map { it.split(' ') }.sortedByDescending { it.size }
    private val SAME = setOf("aynisini", "ayni", "aynisindan", "bunu", "onu", "sunu")
    private val KIN = Regex("^(anne|baba|abla|abi|kardes|kiz|ogl|esi|hala|teyze|dayi|amca|torun|gelin|damad)\\w*(ma|me|na|ne|ya|ye)$")
    private const val MAX_WORDS = 7
    private const val MAX_TEXT = 500
}
