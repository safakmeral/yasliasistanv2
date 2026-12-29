package tr.yasliasistan.app.wake

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import tr.yasliasistan.speech.whisper.MicSource
import tr.yasliasistan.speech.whisper.WavAudio
import java.io.File
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue

/**
 * DEBUG BUILDS ONLY: a whole spoken conversation without a sound in the room. The written sentences are
 * synthesized to memory and given to the app in place of the microphone, at the given seconds:
 * "0:hey yardımcı|3.5:feneri aç|9:dur" (base64); "peak" makes them quieter. The microphone itself stays closed meanwhile.
 */
class TalkProbeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val written = LinkedBlockingQueue<Boolean>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lines = String(Base64.decode(intent.getStringExtra("b64").orEmpty(), Base64.DEFAULT), Charsets.UTF_8).split('|')
        val total = intent.getIntExtra("secs", 25)
        val context = applicationContext
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(context) {
            Thread {
                tts.language = Locale.forLanguageTag("tr-TR")
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) { written.put(true) }
                    @Deprecated("old callback")
                    override fun onError(id: String?) { written.put(false) }
                })
                val sound = ShortArray(total * RATE)
                for (i in sound.indices) sound[i] = kotlin.random.Random.nextInt(-20, 20).toShort() // a quiet room, not digital silence
                for (line in lines) {
                    val at = (line.substringBefore(':').toFloat() * RATE).toInt()
                    val file = File(context.cacheDir, "talk-probe.wav")
                    tts.synthesizeToFile(line.substringAfter(':'), null, file, "p")
                    if (written.take()) {
                        val voice = WavAudio.toWhisperInput(WavAudio.parse(file.readBytes()))
                        val peak = voice.maxOf { kotlin.math.abs(it) }.coerceAtLeast(0.001f)
                        Log.i(TAG, "line at ${at / RATE} s: ${voice.size * 1000 / RATE} ms, peak $peak")
                        for (i in voice.indices) if (at + i < sound.size) sound[at + i] = (voice[i] / peak * intent.getIntExtra("peak", 16_000)).toInt().toShort()
                    }
                    file.delete()
                }
                tts.shutdown()
                val begin = SystemClock.elapsedRealtime()
                // For a moment two microphones are open (the hand-over after a call): each goes on where it was.
                val places = java.util.concurrent.ConcurrentHashMap<Long, Long>()
                MicSource.replacement = { frame ->
                    // Two readers one after another go on where the clock is, as with a real microphone.
                    val now = (SystemClock.elapsedRealtime() - begin) * RATE / 1000
                    val me = Thread.currentThread().id
                    val read = places[me]?.takeIf { kotlin.math.abs(now - it) <= RATE / 5 } ?: now
                    for (i in frame.indices) frame[i] = sound.getOrElse((read + i).toInt()) { 0 }
                    places[me] = read + frame.size
                }
                tr.yasliasistan.app.brain.LiveTalk.trace = { Log.i("Iz", it) }
                val sent = File(context.filesDir, "live").apply { mkdirs() }.resolve("sent.pcm").apply { delete() }
                tr.yasliasistan.app.brain.LiveTalk.traceSound = { sent.appendBytes(it) }
                // "offline": as if the live line could not be had, so the old session answers; the phone's internet stays on.
                val access = tr.yasliasistan.speech.ears.LiveHearing.access
                if (intent.getBooleanExtra("offline", false)) tr.yasliasistan.speech.ears.LiveHearing.access = { null }
                Log.i(TAG, "BEGIN")
                main.postDelayed({ tr.yasliasistan.speech.ears.LiveHearing.access = access; MicSource.replacement = null; tr.yasliasistan.app.brain.LiveTalk.trace = null; tr.yasliasistan.app.brain.LiveTalk.traceSound = null; Log.i(TAG, "END") }, total * 1000L)
            }.start()
        }
        finish()
    }

    private companion object {
        const val TAG = "TalkProbe"
        const val RATE = 16_000
    }
}
