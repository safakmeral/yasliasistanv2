package tr.yasliasistan.app.wake

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import tr.yasliasistan.core.wake.WakePhrase
import tr.yasliasistan.speech.whisper.WakeListener
import tr.yasliasistan.speech.whisper.WakeSegmenter
import tr.yasliasistan.speech.whisper.WavAudio
import tr.yasliasistan.speech.whisper.WhisperModelStore
import tr.yasliasistan.speech.whisper.WhisperTranscriber
import java.io.File
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import kotlin.random.Random

/**
 * DEBUG BUILDS ONLY: measures "Hey yardımcı" (B8) without a sound. The phone's own voice writes the
 * sentences to files (nothing is played), a little room noise is added, and they go through the same
 * segmenter, model and matcher as the microphone. Synthetic speech, no air in between: this is an
 * upper bound, not the acoustic measurement of the plan.
 *
 *   adb shell am start -n tr.yasliasistan.app/.wake.WakeProbeActivity ; adb logcat -s WakeProbe
 */
class WakeProbeActivity : Activity() {
    private val timer = Handler(Looper.getMainLooper())
    private lateinit var tts: TextToSpeech
    private var second = false
    private val written = LinkedBlockingQueue<Boolean>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WakeSettings.set(false)
        second = intent.getBooleanExtra("second", false) // tones the matcher was not tuned on
        tts = TextToSpeech(applicationContext) { Handler(Looper.getMainLooper()).post { Thread(::measure).start() } }
        finish()
    }

    private fun measure() {
        tts.language = Locale.forLanguageTag("tr-TR")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { written.put(true) }
            @Deprecated("old callback")
            override fun onError(id: String?) { written.put(false) }
        })
        val voices = tts.voices.orEmpty().filter { it.locale.language == "tr" && !it.isNetworkConnectionRequired }.sortedBy { it.name }
        Log.i(TAG, "voices=${voices.map { it.name }}")
        val whisper = WhisperTranscriber()
        whisper.load(checkNotNull(WhisperModelStore.forContext(this).find(WakeListener.MODEL.fileName)))
        val tones = if (second) listOf(0.9f to 1f, 1.1f to 1f, 0.9f to 0.9f, 1.1f to 1.1f, 1f to 0.9f) else listOf(1f to 1f, 0.8f to 1f, 1.25f to 1f, 1f to 0.8f, 1f to 1.25f)
        var hit = 0
        repeat(CALLS) { i ->
            voices.getOrNull(i % voices.size.coerceAtLeast(1))?.let(tts::setVoice)
            if (check(whisper, "Hey yardımcı", tones[(i / voices.size.coerceAtLeast(1)) % tones.size])) hit++
        }
        Log.i(TAG, "RESULT calls=$CALLS detected=$hit")
        var wrong = 0
        var ms = 0L
        OTHER.forEachIndexed { i, text ->
            voices.getOrNull(i % voices.size.coerceAtLeast(1))?.let(tts::setVoice)
            if (check(whisper, text, tones[i % tones.size]) { ms += it }) wrong++
        }
        Log.i(TAG, "RESULT other=${OTHER.size} sentences ${ms / 1000} s wrong=$wrong")
        whisper.unload()
        tts.shutdown()
    }

    private fun check(whisper: WhisperTranscriber, text: String, tone: Pair<Float, Float>, length: (Long) -> Unit = {}): Boolean {
        tts.setSpeechRate(tone.first)
        tts.setPitch(tone.second)
        val file = File(cacheDir, "wake-probe.wav")
        tts.synthesizeToFile(text, null, file, "p")
        if (!written.take()) return false
        val pcm = WavAudio.parse(file.readBytes())
        file.delete()
        length(pcm.durationMs)
        val samples = at16k(pcm)
        val segments = WakeSegmenter()
        val noise = Random(7)
        // Half a second of room before, one second after.
        val all = ShortArray(8_000) + samples + ShortArray(16_000)
        for (i in all.indices) all[i] = (all[i] * LEVEL + noise.nextInt(-NOISE, NOISE)).toInt().coerceIn(-32768, 32767).toShort()
        val frame = ShortArray(FRAME)
        var called = false
        for (start in 0..all.size - FRAME step FRAME) {
            all.copyInto(frame, 0, start, start + FRAME)
            val clip = segments.onFrame(frame, FRAME) ?: continue
            val t = SystemClock.elapsedRealtime()
            val heard = WakeListener.hear(whisper, clip, timer)?.text.orEmpty()
            val hit = WakePhrase.heardIn(heard)
            Log.i(TAG, "${if (hit) "CALL" else "no  "} rate=${tone.first} pitch=${tone.second} ${SystemClock.elapsedRealtime() - t} ms | $text | $heard")
            called = called || hit
        }
        return called
    }

    private fun at16k(pcm: WavAudio.Pcm): ShortArray {
        val step = pcm.sampleRate / 16_000.0
        return ShortArray((pcm.frames / step).toInt()) { i ->
            val x = i * step
            val a = x.toInt()
            val b = (a + 1).coerceAtMost(pcm.frames - 1)
            (pcm.samples[a * pcm.channels] * (1 - (x - a)) + pcm.samples[b * pcm.channels] * (x - a)).toInt().toShort()
        }
    }

    private companion object {
        const val TAG = "WakeProbe"
        const val CALLS = 20
        const val FRAME = 480
        const val LEVEL = 0.4
        const val NOISE = 60
        val OTHER = listOf(
            "Bugün hava çok güzel, biraz yürüyelim mi?", "Yardımcı olur musunuz, şu poşeti taşıyamıyorum.", "Müdür yardımcısı yarın gelecekmiş.",
            "Hey, nereye gidiyorsun?", "Çocuklar okuldan geldi mi?", "Akşama ne pişirelim?", "Haberlerde yağmur var dediler.", "Komşumuz çok yardımsever biri.",
            "Hey gidi günler hey.", "Bana yardım eder misin?", "Ev yardımcısı arıyoruz.", "Kahveni şekerli mi içersin?", "Dün doktora gittim, ilaç yazdı.",
            "Heybeyi arabaya koydum.", "Yarın mı geliyorsun, öbür gün mü?", "Televizyonun sesini kısar mısın?", "Hadi yavrum yemeğe gel.", "Torunum bu sene üniversiteye başladı.",
            "Hey yarın maç var.", "Otobüs yarım saat gecikti.", "Bu gömlek sana çok yakışmış.", "Pazardan domates aldım.", "Yardım kampanyası başlamış.", "Saat kaçta çıkıyoruz?",
        )
    }
}
