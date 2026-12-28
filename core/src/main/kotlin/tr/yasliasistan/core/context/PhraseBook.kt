package tr.yasliasistan.core.context

import tr.yasliasistan.core.text.TurkishText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.llm.NoteStore
import tr.yasliasistan.core.llm.PlanNotes

/** What a phrase the rules did not know turned out to mean. */
sealed interface Meaning {
    /** It points at the last job, whatever that was. */
    data class Related(val relation: Relation) : Meaning

    /** It is another way to say a command the phone knows. */
    data class Same(val command: String) : Meaning {
        override fun toString() = "Same"
    }
}

/**
 * The user's own ways of saying things, learned from the cloud's answers and used on the phone from then on,
 * without the internet. Kept in general terms, never as "this sentence did that": "bi gıdım daha büyüt" teaches
 * that "gıdım" is a word of amount, so "bi gıdım daha kıs" is understood in YouTube too.
 *
 * Only phrases in which nothing had to be hidden (no names, numbers, message texts) are written down, and only
 * after the job they led to was started. "Yanlış anladın" takes the last one out again ([forgetLast]).
 */
class PhraseBook(private val store: NoteStore, private val clock: () -> Long = System::currentTimeMillis) {

    private class Entry(val words: List<String>, val meaning: Meaning, val usedAt: Long)
    private class Book(val soft: List<String>, val entries: List<Entry>, val answers: Map<String, Boolean> = emptyMap())

    private var last: Pair<List<String>, List<String>>? = null

    /** Words learned as words of amount. */
    @Synchronized
    fun softWords(): Set<String> = read().soft.toSet()

    @Synchronized
    fun find(command: Command): Meaning? = lookUp(command)?.takeUnless { it is Meaning.Same && (losesThePage(command, it.command) || isLookedUp(it.command, command)) }

    /** A question whose answer the model knows by itself must not go through the internet for good because it did once. */
    private fun isLookedUp(meant: String, said: Command) = tr.yasliasistan.core.llm.Asking.aboutTheWorld(said.raw) ||
        // "İnternet neden yavaş" became a search once; nobody asked for a search.
        (SEARCHED.containsMatchIn(TurkishText.normalize(meant)) && said.tokens.none { it in SEARCH_VERBS })

    private val SEARCHED = Regex("^internet\\w* bak|^(internet|google)\\w* .+ ara$")
    private val SEARCH_VERBS = setOf("ara", "arat", "arastir", "bul", "bak", "goster", "aratir", "arar", "googlela")

    /** Learned by an earlier version: "klavye ayarlarının olduğu sayfayı aç" as "ayarları aç". */
    private fun losesThePage(said: Command, meant: String): Boolean =
        TurkishText.tokens(meant).all { it.startsWith("ayar") || it.startsWith("uygulama") || tr.yasliasistan.core.decision.rules.OpenAppRule.isOpenVerb(it) } &&
            tr.yasliasistan.core.llm.PlanNotes.opensOnly(said.raw, "Ayarlar")

    private fun lookUp(command: Command): Meaning? {
        val said = FollowUpCommands.content(command.tokens)
        if (said.isEmpty()) return null
        return read().entries.firstOrNull { same(it.words, said) }?.meaning
    }

    /** What this odd answer to a yes/no question turned out to mean before ("he ya": yes); null when never heard. */
    @Synchronized
    fun answer(command: Command): Boolean? = answerKey(command)?.let(read().answers::get)

    /**
     * An answer the cloud had to explain. Only short ones without a wish of their own are kept: "kapalı kalsın" is a
     * no to one question and a yes to another. Understood differently from last time, it is dropped again.
     */
    @Synchronized
    fun learnAnswer(command: Command, yes: Boolean): Boolean {
        val key = answerKey(command) ?: return false
        val book = read()
        val before = book.answers[key]
        val rest = book.answers - key
        write(Book(book.soft, book.entries, if (before != null && before != yes) rest else (rest + (key to yes)).entries.toList().takeLast(MAX_ANSWERS).associate { it.key to it.value }))
        return before == null || before == yes
    }

    private fun answerKey(command: Command): String? {
        val t = command.tokens
        if (t.isEmpty() || t.size > MAX_ANSWER_WORDS || t.any { w -> w.any(Char::isDigit) || w in NEVER || w in POINTING || STATE.containsMatchIn(w) }) return null
        if (FollowUpCommands.hasDirectionOrMore(t) || FollowUpCommands.namesAnAct(t)) return null
        return t.joinToString(" ")
    }

    /** Writes down what [command] meant; false when it is nothing to learn from. */
    @Synchronized
    fun learn(command: Command, meaning: Meaning): Boolean {
        val said = FollowUpCommands.content(command.tokens)
        if (said.isEmpty() || said.size > MAX_WORDS || command.tokens.any { it.any(Char::isDigit) || it in NEVER }) return false
        val book = read()
        if (meaning is Meaning.Same && isLookedUp(meaning.command, command)) return false
        if (meaning is Meaning.Same && command.tokens.any { it in POINTING }) return false // true only today
        val unknown = FollowUpCommands.strangers(command.tokens, book.soft.toSet())
        if (meaning == Meaning.Related(Relation.AGAIN) && unknown.size in 1..MAX_SOFT && FollowUpCommands.hasDirectionOrMore(command.tokens)) {
            last = unknown to emptyList()
            write(Book((unknown + book.soft).distinct().take(MAX_SOFT_WORDS), book.entries, book.answers))
            return true
        }
        last = emptyList<String>() to said
        write(Book(book.soft, (listOf(Entry(said, meaning, clock())) + book.entries.filterNot { same(it.words, said) }).take(MAX_ENTRIES), book.answers))
        return true
    }

    /** The user said it was wrong: what was learned last is forgotten. */
    @Synchronized
    fun forgetLast(): Boolean {
        val (soft, words) = last ?: return false
        last = null
        val book = read()
        write(Book(book.soft - soft.toSet(), book.entries.filterNot { words.isNotEmpty() && same(it.words, words) }, book.answers))
        return true
    }

    /** The order of Turkish words is free, and endings may differ. */
    private fun same(a: List<String>, b: List<String>): Boolean {
        if (a.size != b.size) return false
        val left = b.toMutableList()
        for (w in a) {
            val i = left.indexOfFirst { PlanNotes.sameWord(it, w) }
            if (i < 0) return false
            left.removeAt(i)
        }
        return true
    }

    private fun read(): Book = try {
        val root = store.load()?.let { Json.parseToJsonElement(it).jsonObject }
        if (root == null || root["v"]?.jsonPrimitive?.longOrNull != VERSION) {
            Book(emptyList(), emptyList())
        } else {
            Book(
                root["soft"]!!.jsonArray.map { it.jsonPrimitive.content },
                root["said"]!!.jsonArray.mapNotNull { e ->
                    val o = e.jsonObject
                    val meaning = Relation.ofWire(o["r"]?.jsonPrimitive?.contentOrNull)?.let(Meaning::Related) ?: o["c"]?.jsonPrimitive?.contentOrNull?.let(Meaning::Same)
                    meaning?.let { Entry(o["w"]!!.jsonArray.map { w -> w.jsonPrimitive.content }, it, o["at"]?.jsonPrimitive?.longOrNull ?: 0) }
                },
                root["answers"]?.jsonObject?.mapNotNull { (k, v) -> v.jsonPrimitive.booleanOrNull?.let { k to it } }?.toMap().orEmpty(),
            )
        }
    } catch (_: RuntimeException) {
        Book(emptyList(), emptyList())
    }

    private fun write(b: Book) = store.save(
        buildJsonObject {
            put("v", VERSION)
            put("soft", JsonArray(b.soft.map(::JsonPrimitive)))
            put("answers", buildJsonObject { b.answers.forEach { (k, v) -> put(k, v) } })
            put(
                "said",
                JsonArray(
                    b.entries.map { e ->
                        buildJsonObject {
                            put("w", JsonArray(e.words.map(::JsonPrimitive)))
                            when (val m = e.meaning) {
                                is Meaning.Related -> put("r", m.relation.wire)
                                is Meaning.Same -> put("c", m.command)
                            }
                            put("at", e.usedAt)
                        }
                    },
                ),
            )
        }.toString(),
    )

    private companion object {
        /** Raised when what earlier versions learned must not be used any more (2: "Subway Surf indir" as "Play Store'u aç"). */
        const val VERSION = 2L
        const val MAX_ENTRIES = 80
        const val MAX_SOFT_WORDS = 40
        const val MAX_SOFT = 2
        const val MAX_WORDS = 7
        const val MAX_ANSWERS = 40
        const val MAX_ANSWER_WORDS = 3

        /** Says how something should be, not yes or no. */
        val STATE = Regex("^(acik|kapal|kals|dursun|sess|obur|diger|baska|ilk|ikinci|sonra)")

        /** Answers and stop words keep their one meaning for good. */
        val NEVER = setOf("evet", "hayir", "dur", "sus", "yeter", "tamam", "olur", "imdat", "yardim", "acil", "peki")

        /** "Onu da büyüt" is about something seen or done a moment ago. */
        val POINTING = setOf("o", "onu", "ona", "bunu", "buna", "sunu", "suna", "bu", "su", "daha", "tik", "tekrar", "yine", "gene", "ayni", "aynisini", "aynisindan", "da", "de", "sonuncu", "sonuncuyu", "oteki", "digeri", "baska")
    }
}
