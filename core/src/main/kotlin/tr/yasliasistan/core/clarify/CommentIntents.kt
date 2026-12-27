package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.text.TurkishText

/** "Bu videoya yorum yaz: çok güzel olmuş", "videoya maşallah diye yorum yap", "yorumlara harika yaz". */
internal object CommentIntents {
    private val nouns = setOf("yorum", "yorumu", "yoruma", "yorumlara", "yorumuna", "yorumlarina")
    private fun isWrite(w: String) = CommandWords.isVerbOf(w, "yaz", "yap", "at", "ekle", "birak", "gonder", "yolla", "paylas") || w in setOf("yazmak", "yapmak", "yazar", "yapar", "atar", "yazalim", "yazayim", "yapalim")

    /** After the verb these belong to the asking, not to the text. */
    private val tail = setOf("misin", "misiniz", "musun", "musunuz", "istiyorum", "isterim", "lutfen", "olur", "mu", "mi", "hadi", "bana", "benim", "yerime", "icin", "su", "sunu", "soyle", "bir")

    fun decide(command: Command): Decision? {
        val words = SpokenWords.of(command.raw).words
        val at = words.indexOfFirst { it.norm in nouns }
        if (at < 0 || command.tokens.any { CommandWords.isWhatsApp(it) || CommandWords.isMessageNoun(it) || it.startsWith("nasil") }) return null
        val verb = (at + 1 until words.size).firstOrNull { isWrite(words[it].norm) } ?: return null
        val between = words.subList(at + 1, verb)
        if (between.isNotEmpty() && between.first().norm != "olarak" && words[at].norm in setOf("yorum", "yorumu")) return null
        val said = between.filterIndexed { i, w -> !(i == 0 && w.norm == "olarak") }.dropLastWhile { it.norm == "diye" }
        val after = words.drop(verb + 1).dropWhile { it.norm in tail }
        val before = words.take(at).dropLastWhile { it.norm in setOf("bir", "su", "soyle") }
        val text = when {
            said.isNotEmpty() -> said
            after.isNotEmpty() -> after
            before.lastOrNull()?.norm == "diye" -> before.dropLast(1).drop(targetEnd(before))
            else -> emptyList()
        }
        return if (text.isEmpty()) Decision.Ask(DailyTexts.askComment(), ::answer, 0) else act(ownWords(command.raw, text))
    }

    /** Where "bu videoya", "YouTube'da videonun altına" ends. */
    private fun targetEnd(words: List<SpokenWords.Word>): Int {
        val lead = setOf("bu", "su", "bana", "lutfen", "hadi", "liva", "levi", "benim", "yerime", "izledigim", "acik", "olan")
        return words.indexOfLast { w -> targets.matches(w.norm) }.takeIf { it in 0..4 }?.plus(1) ?: words.takeWhile { it.norm in lead }.size
    }

    private val targets = Regex("^(video(ya|yu|nun|suna|sunun)|klibe|klibin|sarkiya|sarkinin|gonderiye|gonderinin|altina|youtube?( da|da| ta| a)?)$")

    /** The user's own spelling with its commas and full stops, from the first to the last word of the text. */
    private fun ownWords(raw: String, text: List<SpokenWords.Word>): String {
        val from = raw.indexOf(text.first().raw)
        val joined = text.joinToString(" ") { it.raw }
        val last = text.last().raw
        val end = raw.indexOf(last, maxOf(from, 0) + (joined.length - last.length).coerceAtLeast(0))
        return if (from >= 0 && end >= from) raw.substring(from, end + last.length) else joined
    }

    private fun answer(answer: Command): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val text = MessageWords.answerText(answer.raw)
        return if (TurkishText.tokens(text).isEmpty()) null else act(text)
    }

    private fun act(text: String): Decision {
        val c = DailyAction.WriteComment(text.trim().replaceFirstChar { if (it == 'i') 'İ' else it.uppercaseChar() }.take(MAX))
        return Daily.act(c, DailyTexts.commenting(), DailyTexts.confirmComment(c))
    }

    private const val MAX = 400
}
