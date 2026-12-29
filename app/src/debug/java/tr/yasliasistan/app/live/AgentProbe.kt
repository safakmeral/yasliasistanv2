package tr.yasliasistan.app.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.speech.net.HttpGateway
import java.io.File

/**
 * DEBUG BUILDS ONLY: asks the agent models about written, made-up screens. Reads `files/live/<s>.json`
 * (`gap` ms between requests, `door`: agent or research, `ask`: the request bodies) and writes each answer with its time to `<s>.out`.
 * No screen of the phone is read and nothing is touched.
 */
class AgentProbe : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val dir = File(context.filesDir, "live")
        val cloud = AppCloud.settings.current() ?: return
        intent.getStringExtra("s").orEmpty().split(',').filter { it.isNotBlank() }.forEach { name ->
            Thread({
                val out = File(dir, "$name.out").also { it.delete() }
                val script = JSONObject(File(dir, "$name.json").readText())
                val asks: JSONArray = script.getJSONArray("ask")
                for (i in 0 until asks.length()) {
                    val begin = SystemClock.elapsedRealtime()
                    val line = runCatching {
                        HttpGateway().postJson("https://${cloud.address.host}/v1/${script.optString("door", "agent")}", cloud.accessCode.value, asks.getJSONObject(i).toString().toByteArray(), 5_000, 20_000)
                            .let { JSONObject().put("code", it.code).put("body", it.body) }
                    }.getOrElse { JSONObject().put("code", 0).put("body", it.javaClass.simpleName) }
                    val took = SystemClock.elapsedRealtime() - begin
                    out.appendText(line.put("i", i).put("ms", took).toString() + "\n")
                    Thread.sleep((script.optLong("gap", 0) - took).coerceAtLeast(0))
                }
                Log.i("LiveProbe", "$name done")
            }, "agent-probe").start()
        }
    }
}
