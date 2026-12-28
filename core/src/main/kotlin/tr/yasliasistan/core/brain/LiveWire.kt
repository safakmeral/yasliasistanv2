package tr.yasliasistan.core.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

/** What the live voice model sends, in the order it matters to us. */
sealed interface LiveEvent {
    data object Ready : LiveEvent

    /** A piece of the user's words as the model heard them. */
    data class Heard(val text: String) : LiveEvent
    data class Said(val text: String) : LiveEvent

    /** 16-bit sound, 24 kHz. */
    class Voice(val pcm: ByteArray) : LiveEvent
    data class Call(val id: String, val name: String, val args: Map<String, String>) : LiveEvent {
        override fun toString() = "Call($name)"
    }

    /** The user talked over the answer: what is still to be played is dropped. */
    data object Interrupted : LiveEvent
    data object TurnOver : LiveEvent

    /** The line closes soon; [handle] of the last [Resume] goes on where it was. */
    data object GoingAway : LiveEvent
    data class Resume(val handle: String) : LiveEvent
}

/** The messages of the live line as text (docs/olcum/yeni-beyin-2026-12-28.md); no Android, no network. */
object LiveWire {
    const val MODEL = "models/gemini-4-live"
    const val VOICE_RATE = 24_000

    /** A key in a tool's answer: the model takes note of it without a word. */
    const val QUIETLY = "sessiz"

    fun setup(system: String, tools: JsonArray, resume: String? = null): String = buildJsonObject {
        putJsonObject("setup") {
            put("model", MODEL)
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add("AUDIO") }
                putJsonObject("speechConfig") { putJsonObject("voiceConfig") { putJsonObject("prebuiltVoiceConfig") { put("voiceName", "Kore") } } }
            }
            putJsonObject("systemInstruction") { put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) }) }
            put("tools", tools)
            putJsonObject("realtimeInputConfig") { putJsonObject("automaticActivityDetection") { put("silenceDurationMs", SILENCE_MS) } }
            putJsonObject("inputAudioTranscription") {}
            putJsonObject("outputAudioTranscription") {}
            putJsonObject("contextWindowCompression") { putJsonObject("slidingWindow") {} }
            putJsonObject("sessionResumption") { resume?.let { put("handle", it) } }
        }
    }.toString()

    fun sound(pcm: ByteArray): String =
        """{"realtimeInput":{"audio":{"data":"${Base64.getEncoder().encodeToString(pcm)}","mimeType":"audio/pcm;rate=16000"}}}"""

    fun words(text: String): String = buildJsonObject { putJsonObject("realtimeInput") { put("text", text) } }.toString()

    fun answer(id: String, name: String, result: JsonObject): String = buildJsonObject {
        putJsonObject("toolResponse") {
            putJsonArray("functionResponses") {
                add(buildJsonObject {
                    put("id", id)
                    put("name", name)
                    put("response", JsonObject(result - QUIETLY))
                    if (QUIETLY in result) put("scheduling", "SILENT")
                })
            }
        }
    }.toString()

    fun read(message: String): List<LiveEvent> {
        val m = runCatching { Json.parseToJsonElement(message).jsonObject }.getOrNull() ?: return emptyList()
        return buildList {
            if ("setupComplete" in m) add(LiveEvent.Ready)
            (m["serverContent"] as? JsonObject)?.let { c ->
                (c["inputTranscription"] as? JsonObject)?.string("text")?.let { add(LiveEvent.Heard(it)) }
                (c["outputTranscription"] as? JsonObject)?.string("text")?.let { add(LiveEvent.Said(it)) }
                ((c["modelTurn"] as? JsonObject)?.get("parts") as? JsonArray)?.forEach { p ->
                    ((p as? JsonObject)?.get("inlineData") as? JsonObject)?.string("data")?.let { add(LiveEvent.Voice(Base64.getDecoder().decode(it))) }
                }
                if (c.yes("interrupted")) add(LiveEvent.Interrupted)
                if (c.yes("turnComplete")) add(LiveEvent.TurnOver)
            }
            ((m["toolCall"] as? JsonObject)?.get("functionCalls") as? JsonArray)?.forEach { f ->
                val o = f as? JsonObject ?: return@forEach
                val args = (o["args"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull ?: v.toString() }
                add(LiveEvent.Call(o.string("id").orEmpty(), o.string("name") ?: return@forEach, args))
            }
            (m["sessionResumptionUpdate"] as? JsonObject)?.let { r -> if (r.yes("resumable")) r.string("newHandle")?.let { add(LiveEvent.Resume(it)) } }
            if ("goAway" in m) add(LiveEvent.GoingAway)
        }
    }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.yes(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    /** A shorter pause cuts a sentence in two ("numaramı yaz ... 555"). */
    private const val SILENCE_MS = 600
}
