package tr.yasliasistan.core.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import tr.yasliasistan.core.text.TurkishText

/** What is known about a job before it begins: for the model to read, and the steps of [ways] that led to this very goal. */
class Notes(val lines: List<String> = emptyList(), private val ways: List<List<String>> = emptyList()) {
    /** The button that came next, when all of [done] was the beginning of a known way. */
    fun after(done: List<String>): AgentMove? = ways.firstOrNull { it.size > done.size && it.subList(0, done.size) == done }
        ?.get(done.size)?.takeIf { it.startsWith(TAP) }?.let { AgentMove(MoveKind.TAP, text = it.removePrefix(TAP)) }

    fun with(line: String) = Notes(lines + line, ways)

    private companion object {
        val TAP = MoveKind.TAP.wire + " "
    }
}

/**
 * What the assistant learned on this phone: ways that led to a goal, and what the user put right. Both only help
 * the model the next time; neither is ever followed blindly. A way that led nowhere is forgotten, and what the
 * user says later takes the place of what they said before.
 */
class Lessons(private val load: (String) -> String?, private val save: (String, String) -> Unit) {
    private data class Way(val goal: String, val steps: List<String>)

    /** What helps with [goal]: ways of jobs that share most of their words, and the user's own corrections about it. */
    fun notesFor(goal: String): Notes {
        val words = keys(goal)
        val ways = ways().map { it to alike(keys(it.goal), words) }.filter { it.second >= ALIKE }.sortedByDescending { it.second }.take(2).map { it.first }
        return Notes(ways.map { "\"${it.goal}\" için bu telefonda işe yarayan yol: " + it.steps.joinToString("; ") } + rules().filter { r -> keys(r).count { it in words } >= 2 }.takeLast(3).map { "Kullanıcının söylediği: $it" }, ways.filter { exactly(it.goal, goal) }.map { it.steps })
    }

    /** [goal] and [steps] hold nothing personal any more ([Personal]). The way before to the same goal gives way. */
    @Synchronized
    fun worked(goal: String, steps: List<String>) {
        if (!usable(steps) || steps.size > LONGEST) return
        store(ways().filterNot { same(it.goal, goal) } + Way(goal, steps))
    }

    /** The way to [goal] did not lead there, or the user wants it done differently. */
    @Synchronized
    fun wrong(goal: String) {
        val all = ways()
        val left = all.filterNot { same(it.goal, goal) }
        if (left.size < all.size) store(left)
    }

    fun same(a: String, b: String): Boolean {
        val x = keys(a)
        val y = keys(b)
        return a == b || x.isNotEmpty() && x.intersect(y).size >= ALIKE * x.union(y).size
    }

    /** Every word counts, the short ones too: "abone ol" is not "abonelikten çık". Only then a way is followed without asking. */
    private fun exactly(a: String, b: String): Boolean {
        fun all(text: String) = TurkishText.tokens(text).map { it.take(5) }.toSet()
        return all(a) == all(b)
    }

    /** [instead]: what is no longer true, as it was told; empty = nothing. */
    @Synchronized
    fun remember(lesson: String, instead: String = "") {
        val short = PrivateNumbers().hide(lesson).replace('\n', ' ').take(200)
        val left = rules().filterNot { it == short || instead.isNotBlank() && same(it, instead) }
        save(RULES, (if (short.isBlank()) left else left + short).takeLast(MOST_RULES).joinToString("\n"))
    }

    /** The user has said how this app is wanted: then it opens on its first page, not where it was left. */
    fun about(app: String): Boolean = keys(app).let { name -> name.isNotEmpty() && rules().any { keys(it).containsAll(name) } }

    /** For the talk's instructions; empty when nothing was learned. */
    fun told(): String = rules().let { if (it.isEmpty()) "" else "\n\nBU KULLANICI HAKKINDA ÖĞRENDİKLERİN\n" + it.joinToString("\n") { r -> "- $r" } }

    private fun rules() = load(RULES).orEmpty().lines().filter(String::isNotBlank)
    private fun ways(): List<Way> = load(WAYS)?.let { stored ->
        runCatching {
            Json.parseToJsonElement(stored).jsonArray.map { w ->
                Way(w.jsonObject.getValue("goal").jsonPrimitive.content, w.jsonObject.getValue("steps").jsonArray.map { it.jsonPrimitive.content })
            }.filter { usable(it.steps) }
        }.getOrNull()
    }.orEmpty()

    /**
     * A way that begins on whatever was in front leads nowhere from another page. Until 28.12.2026 steps were kept
     * with line numbers and contents ("dokun 15 ..."): of no use, and personal. In the settings a step without a name tells nothing.
     */
    private fun usable(steps: List<String>) = OPENS.any { steps.firstOrNull().orEmpty().startsWith(it) } && steps.none(NUMBERED::containsMatchIn) &&
        (steps.first().startsWith(MoveKind.OPEN_APP.wire) || steps.none { it.endsWith(NAMELESS) })

    private fun store(ways: List<Way>) = save(WAYS, buildJsonArray {
        ways.takeLast(MOST_WAYS).forEach { w ->
            addJsonObject {
                put("goal", w.goal)
                putJsonArray("steps") { w.steps.forEach { add(it) } }
            }
        }
    }.toString())

    /** One shared word is enough only when there is no other. */
    private fun alike(a: Set<String>, b: Set<String>): Double {
        val both = a.intersect(b).size
        // "Hesap makinesini aç" is not the job "hesap makinesinde uzunluk birimi dönüştür".
        return if (both == 0 || both == 1 && a.size + b.size > 2 || both * 2 < maxOf(a.size, b.size)) 0.0 else both.toDouble() / minOf(a.size, b.size)
    }

    /** Endings differ from time to time ("ayarını", "ayarı"): the beginnings of the words are compared. */
    private fun keys(text: String) = SettingPages.words(text).map { it.take(4) }.toSet()

    private companion object {
        // The prefix is the one the consent for remembering also erases.
        const val WAYS = "plan_notes_brain_ways"
        const val RULES = "plan_notes_brain_rules"
        val OPENS = listOf(MoveKind.OPEN_APP.wire, MoveKind.OPEN_SETTING.wire)
        val NUMBERED = Regex("^[a-z_]+ \\d")
        const val NAMELESS = "(uygun olan)"
        const val ALIKE = 0.7
        const val LONGEST = 15
        const val MOST_WAYS = 60
        const val MOST_RULES = 30
    }
}
