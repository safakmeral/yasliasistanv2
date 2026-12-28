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

/**
 * What the assistant learned on this phone: ways that led to a goal, and what the user put right. Both only help
 * the model the next time; neither is ever followed blindly, so a page that changed costs nothing.
 */
class Lessons(private val load: (String) -> String?, private val save: (String, String) -> Unit) {
    private data class Way(val goal: String, val steps: List<String>)

    /** Ways of jobs that share most of their words with [goal]. */
    fun waysTo(goal: String): List<String> {
        val words = keys(goal)
        return ways().map { it to keys(it.goal).let { w -> if (w.isEmpty() || words.isEmpty()) 0.0 else w.intersect(words).size.toDouble() / minOf(w.size, words.size) } }
            .filter { it.second >= ALIKE }.sortedByDescending { it.second }.take(2)
            .map { (way, _) -> "\"${way.goal}\" için işe yarayan yol: " + way.steps.joinToString("; ") }
    }

    /** [goal] and [steps] have their private numbers hidden already. */
    @Synchronized
    fun worked(goal: String, steps: List<String>) {
        if (steps.isEmpty() || steps.size > LONGEST) return
        save(WAYS, buildJsonArray {
            (ways().filterNot { it.goal == goal } + Way(goal, steps)).takeLast(MOST_WAYS).forEach { w ->
                addJsonObject {
                    put("goal", w.goal)
                    putJsonArray("steps") { w.steps.forEach { add(it) } }
                }
            }
        }.toString())
    }

    @Synchronized
    fun remember(lesson: String) {
        val short = PrivateNumbers().hide(lesson).replace('\n', ' ').take(200)
        if (short.isNotBlank()) save(RULES, (rules().filterNot { it == short } + short).takeLast(MOST_RULES).joinToString("\n"))
    }

    /** For the talk's instructions; empty when nothing was learned. */
    fun told(): String = rules().let { if (it.isEmpty()) "" else "\n\nBU KULLANICI HAKKINDA ÖĞRENDİKLERİN\n" + it.joinToString("\n") { r -> "- $r" } }

    private fun rules() = load(RULES).orEmpty().lines().filter(String::isNotBlank)
    private fun ways(): List<Way> = load(WAYS)?.let { stored ->
        runCatching {
            Json.parseToJsonElement(stored).jsonArray.map { w ->
                Way(w.jsonObject.getValue("goal").jsonPrimitive.content, w.jsonObject.getValue("steps").jsonArray.map { it.jsonPrimitive.content })
            }
        }.getOrNull()
    }.orEmpty()

    /** Endings differ from time to time ("ayarını", "ayarı"): the beginnings of the words are compared. */
    private fun keys(text: String) = TurkishText.tokens(text).filter { it.length > 2 }.map { it.take(5) }.toSet()

    private companion object {
        // The prefix is the one the consent for remembering also erases.
        const val WAYS = "plan_notes_brain_ways"
        const val RULES = "plan_notes_brain_rules"
        const val ALIKE = 0.7
        const val LONGEST = 15
        const val MOST_WAYS = 60
        const val MOST_RULES = 30
    }
}
