package tr.yasliasistan.app.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import tr.yasliasistan.speech.ears.LiveHearing
import tr.yasliasistan.speech.net.LiveGateway
import tr.yasliasistan.speech.net.LiveLine
import tr.yasliasistan.speech.net.LiveLineListener
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * DEBUG BUILDS ONLY: measures the live voice model with recorded sentences. Reads `files/live/<s>.json`
 * (setup, steps, tool answers), sends the sound at the speed of a microphone and writes what comes back, with
 * times, to `files/live/<s>.out`. Nothing is played; the answers are not acted on.
 */
class LiveLineProbe : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val dir = File(context.filesDir, "live")
        intent.getStringExtra("s").orEmpty().split(',').filter { it.isNotBlank() }.forEach { name ->
            Thread({ runCatching { Run(dir, name).go() }.onFailure { Log.i(TAG, "$name failed ${it.javaClass.simpleName}") } }, "live-probe").start()
        }
    }

    private class Run(private val dir: File, private val name: String) : LiveLineListener {
        private val script = JSONObject(File(dir, "$name.json").readText())
        private val out = File(dir, "$name.out").also { it.delete() }
        private val start = SystemClock.elapsedRealtime()
        private val ready = CountDownLatch(1)
        private val used = HashMap<String, Int>()
        private lateinit var line: LiveLine
        @Volatile private var gone = false
        @Volatile private var turns = 0
        @Volatile private var lastEvent = 0L
        @Volatile private var speaking = false

        @Synchronized private fun note(kind: String, more: JSONObject = JSONObject()) =
            out.appendText(more.put("t", SystemClock.elapsedRealtime() - start).put("e", kind).toString() + "\n")

        fun go() {
            val access = LiveHearing.access() ?: return note("no-access")
            line = LiveGateway().open(access.url, access.bearer, this)
            if (!ready.await(12, TimeUnit.SECONDS)) { note("not-ready"); line.close(); return }
            val steps = script.getJSONArray("steps")
            for (i in 0 until steps.length()) if (!gone) step(steps.getJSONObject(i))
            note("end")
            line.close()
            Log.i(TAG, "$name done")
        }

        private fun step(s: JSONObject) {
            val before = turns
            if (s.has("text")) {
                line.send(JSONObject().put("realtimeInput", JSONObject().put("text", s.getString("text"))).toString())
                note("sent-text")
            }
            val sound = if (s.has("pcm")) File(dir, s.getString("pcm")).readBytes() else ByteArray(0)
            if (sound.isNotEmpty()) note("speech-begin", JSONObject().put("pcm", s.getString("pcm")))
            var at = 0
            var ended = sound.isEmpty()
            val limit = SystemClock.elapsedRealtime() + sound.size / 32 + s.optLong("max", 9_000)
            var next = SystemClock.elapsedRealtime()
            while (!gone && SystemClock.elapsedRealtime() < limit) {
                val piece = ByteArray(FRAME)
                if (at < sound.size) sound.copyInto(piece, 0, at, minOf(at + FRAME, sound.size))
                at += FRAME
                val audio = JSONObject().put("data", Base64.encodeToString(piece, Base64.NO_WRAP)).put("mimeType", "audio/pcm;rate=16000")
                line.send(JSONObject().put("realtimeInput", JSONObject().put("audio", audio)).toString())
                next += FRAME / 32
                Thread.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                if (!ended && at >= sound.size) { ended = true; note("speech-end") }
                if (ended && turns >= before + s.optInt("turns", 1) && SystemClock.elapsedRealtime() - lastEvent > s.optLong("quiet", 700)) return
            }
            note("step-limit")
        }

        override fun onOpen(model: String) {
            note("open")
            line.send(JSONObject().put("setup", script.getJSONObject("setup")).toString())
        }

        override fun onGone(quota: Boolean) {
            if (!gone) note("gone", JSONObject().put("quota", quota))
            gone = true
            ready.countDown()
        }

        override fun onMessage(text: String) {
            lastEvent = SystemClock.elapsedRealtime()
            val m = JSONObject(text)
            if (m.has("setupComplete")) { note("ready"); ready.countDown() }
            m.optJSONObject("usageMetadata")?.let { note("usage", JSONObject().put("total", it.optInt("totalTokenCount"))) }
            m.optJSONObject("toolCall")?.let { call ->
                val asked = call.getJSONArray("functionCalls")
                val answers = JSONArray()
                for (i in 0 until asked.length()) {
                    val f = asked.getJSONObject(i)
                    note("tool", JSONObject().put("name", f.getString("name")).put("args", f.optJSONObject("args") ?: JSONObject()))
                    val known = script.optJSONObject("tools")?.optJSONArray(f.getString("name"))
                    val turn = used.merge(f.getString("name"), 1, Int::plus)!! - 1
                    val answer = known?.optJSONObject(minOf(turn, known.length() - 1)) ?: JSONObject().put("sonuc", "tamam")
                    answers.put(JSONObject().put("id", f.optString("id")).put("name", f.getString("name")).put("response", answer))
                }
                Thread.sleep(script.optLong("toolMs", 300))
                line.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", answers)).toString())
            }
            val c = m.optJSONObject("serverContent") ?: return
            c.optJSONObject("inputTranscription")?.let { note("heard", JSONObject().put("x", it.optString("text"))) }
            c.optJSONObject("outputTranscription")?.let { note("said", JSONObject().put("x", it.optString("text"))) }
            val parts = c.optJSONObject("modelTurn")?.optJSONArray("parts")
            for (i in 0 until (parts?.length() ?: 0)) {
                val data = parts!!.getJSONObject(i).optJSONObject("inlineData")?.optString("data") ?: continue
                if (!speaking) { speaking = true; note("voice", JSONObject().put("bytes", data.length * 3 / 4)) }
            }
            if (c.optBoolean("interrupted")) { speaking = false; note("interrupted") }
            if (c.optBoolean("turnComplete")) { speaking = false; turns++; note("turn-complete", JSONObject().put("status", c.optString("interactionStatus"))) }
        }
    }

    private companion object {
        const val TAG = "LiveProbe"
        const val FRAME = 3_200 // 100 ms
    }
}
