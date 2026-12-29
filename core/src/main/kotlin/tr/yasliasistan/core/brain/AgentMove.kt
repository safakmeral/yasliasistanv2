package tr.yasliasistan.core.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

enum class MoveKind(val wire: String) {
    TAP("dokun"), LONG_PRESS("uzun_bas"), TYPE("yaz"), ENTER("giris"), SCROLL("kaydir"), SET("ayarla"), BACK("geri"), HOME("ana_ekran"),
    OPEN_APP("uygulama_ac"), OPEN_SETTING("ayar_ac"), RESEARCH("arastir"), WAIT("bekle"), ASK("sor"), DONE("bitti"), GIVE_UP("olmadi"),
}

/** One thing the agent wants done; [text] may be personal and is never logged. */
data class AgentMove(val kind: MoveKind, val on: Int? = null, val text: String? = null) {
    override fun toString() = "AgentMove($kind, $on)"
}

/** The job thought over from the beginning: why it is stuck, the way on, what to look up, what only the user can tell. */
data class Advice(val why: String, val way: String?, val question: String?, val forUser: String?) {
    companion object {
        fun read(answer: JsonObject): Advice? {
            fun text(key: String) = (answer[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            return Advice(text("teshis") ?: return null, text("yol"), text("soru"), text("kullaniciya"))
        }
    }
}

data class AgentThought(val state: String, val moves: List<AgentMove>) {
    companion object {
        /** Null when the answer has no usable move. */
        fun read(answer: JsonObject): AgentThought? {
            val moves = (answer["eylemler"] as? JsonArray).orEmpty().mapNotNull { m ->
                val o = m as? JsonObject ?: return@mapNotNull null
                val kind = MoveKind.entries.firstOrNull { it.wire == text(o, "ne") } ?: return@mapNotNull null
                AgentMove(kind, (o["no"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull, text(o, "metin")?.takeIf(String::isNotBlank))
            }
            return if (moves.isEmpty()) null else AgentThought(text(answer, "durum").orEmpty(), moves.take(MAX_MOVES))
        }

        fun read(answer: String): AgentThought? = runCatching { read(Json.parseToJsonElement(answer) as JsonObject) }.getOrNull()

        private fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
        private const val MAX_MOVES = 8
    }
}
