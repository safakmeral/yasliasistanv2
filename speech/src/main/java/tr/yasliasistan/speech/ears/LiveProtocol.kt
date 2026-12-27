package tr.yasliasistan.speech.ears

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Messages of the live transcription service (Gemini Live API, checked 27.12.2026). Pure. */
internal object LiveProtocol {

    /** We say where the user's words begin and end ourselves; nothing else is sent. */
    fun setup(model: String, words: List<String>): String = buildJsonObject {
        putJsonObject("setup") {
            put("model", model)
            putJsonObject("generationConfig") { put("responseModalities", JsonArray(listOf(JsonPrimitive("TEXT")))) }
            putJsonObject("inputAudioTranscription") {
                put("languageCodes", JsonArray(listOf(JsonPrimitive("tr-TR"))))
                if (words.isNotEmpty()) put("customVocabulary", JsonArray(words.take(MAX_WORDS).map(::JsonPrimitive)))
            }
            putJsonObject("realtimeInputConfig") { putJsonObject("automaticActivityDetection") { put("disabled", true) } }
        }
    }.toString()

    const val BEGIN = """{"realtimeInput":{"activityStart":{}}}"""
    const val END = """{"realtimeInput":{"activityEnd":{}}}"""

    fun sound(pcm: ByteArray, length: Int): String {
        val data = Base64.getEncoder().encodeToString(if (length == pcm.size) pcm else pcm.copyOf(length))
        return """{"realtimeInput":{"audio":{"data":"$data","mimeType":"audio/pcm;rate=16000"}}}"""
    }

    /** [words]: a finished piece; [over]: the answer to one [END] is complete. */
    class Answer(val ready: Boolean = false, val words: String? = null, val over: Boolean = false)

    fun read(message: String): Answer {
        val root = try {
            Json.parseToJsonElement(message).jsonObject
        } catch (_: RuntimeException) {
            return Answer()
        }
        if ("setupComplete" in root) return Answer(ready = true)
        val content = root["serverContent"] as? JsonObject ?: return Answer()
        val words = (content["inputTranscription"] as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
        val over = content["generationComplete"]?.jsonPrimitive?.booleanOrNull == true
        return Answer(words = words, over = over)
    }

    private const val MAX_WORDS = 200
}
