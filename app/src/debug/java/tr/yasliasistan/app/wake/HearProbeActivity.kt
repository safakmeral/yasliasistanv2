package tr.yasliasistan.app.wake

import android.app.Activity
import android.content.Intent
import android.media.AudioFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import tr.yasliasistan.speech.whisper.WakeListener
import tr.yasliasistan.speech.whisper.WavAudio
import tr.yasliasistan.speech.whisper.WhisperModelStore
import tr.yasliasistan.speech.whisper.WhisperTranscriber
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * DEBUG BUILDS ONLY: gives written sentences ("a|b|c", base64) to the system's offline recognizer and to
 * the small Whisper model as audio, without playing or recording a sound (the phone's voice writes files).
 *
 *   adb shell am start -n tr.yasliasistan.app/.wake.HearProbeActivity --es b64 <base64> ; adb logcat -s HearProbe
 */
@android.annotation.TargetApi(31) // a measuring tool, run by hand on a newer phone only
class HearProbeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var tts: TextToSpeech
    private val written = LinkedBlockingQueue<Boolean>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texts = String(Base64.decode(intent.getStringExtra("b64").orEmpty(), Base64.DEFAULT), Charsets.UTF_8).split('|')
        bias = intent.getStringExtra("bias")?.let { String(Base64.decode(it, Base64.DEFAULT), Charsets.UTF_8).split('|') }.orEmpty()
        pace = intent.getIntExtra("pace", 29).toLong()
        val loud = intent.getBooleanExtra("mute", false)
        tts = TextToSpeech(applicationContext) { main.post { Thread { if (loud) mute() else run(texts) }.start() } }
        finish()
    }

    private var bias = emptyList<String>()
    private var pace = 29L

    /** Is our own voice still let through while a microphone is open? (volumes are 0; the system's mute flags are read) */
    @android.annotation.SuppressLint("MissingPermission")
    private fun mute() {
        val audio = getSystemService(android.media.AudioManager::class.java)
        tts.language = Locale.forLanguageTag("tr-TR")
        tts.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        fun state(what: String) = Log.i(TAG, "$what mode=${audio.mode} tts=${audio.activePlaybackConfigurations.filter { "ASSISTANT" in it.toString() }}")
        fun talk() { tts.speak("Bu uzun bir cümle, konuşurken mikrofon açılınca sesin kesilip kesilmediğine bakıyoruz, biraz daha sürsün diye uzatıyorum.", TextToSpeech.QUEUE_FLUSH, null, "p") }
        talk(); Thread.sleep(2_000); state("alone")
        for (source in listOf(6, 7)) {
            val rec = android.media.AudioRecord(source, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 16_000)
            rec.startRecording(); talk(); Thread.sleep(2_500); state("own mic source=$source"); rec.stop(); rec.release()
        }
        talk(); Thread { system(FloatArray(48_000)) }.start(); Thread.sleep(2_500); state("recognizer, own audio"); Thread.sleep(4_000)
        var rec: SpeechRecognizer? = null
        talk()
        main.post {
            rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(applicationContext).also {
                it.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(v: Float) = Unit
                    override fun onBufferReceived(b: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onError(e: Int) = Unit
                    override fun onResults(b: Bundle?) = Unit
                    override fun onPartialResults(b: Bundle?) = Unit
                    override fun onEvent(t: Int, b: Bundle?) = Unit
                })
                it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR"))
            }
        }
        Thread.sleep(2_500); state("recognizer, its own mic")
        main.post { rec?.destroy() }
        tts.shutdown(); Log.i(TAG, "END")
    }

    /** "a~1200~b": a, 1200 ms of quiet, b. */
    private fun voice(text: String): FloatArray {
        var all = FloatArray(0)
        text.split('~').forEachIndexed { i, part ->
            if (i % 2 == 1) { all += FloatArray(part.toInt() * 16); return@forEachIndexed }
            val file = File(cacheDir, "hear-probe.wav")
            tts.synthesizeToFile(part, null, file, "p")
            if (written.take()) all += WavAudio.toWhisperInput(WavAudio.parse(file.readBytes()))
            file.delete()
        }
        return all
    }

    private fun run(texts: List<String>) {
        tts.language = Locale.forLanguageTag("tr-TR")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { written.put(true) }
            @Deprecated("old callback")
            override fun onError(id: String?) { written.put(false) }
        })
        val whisper = WhisperTranscriber()
        WhisperModelStore.forContext(this).find(WakeListener.MODEL.fileName)?.let { whisper.load(it) }
        for (text in texts) {
            val samples = voice(text)
            val t = SystemClock.elapsedRealtime()
            val padded = FloatArray(maxOf(samples.size + 3_200, 20_000)).also { samples.copyInto(it, 1_600) }
            val small = WakeListener.hear(whisper, padded, main)?.text
            val t2 = SystemClock.elapsedRealtime()
            val system = system(samples)
            Log.i(TAG, "| $text | whisper ${t2 - t} ms: $small | system ${SystemClock.elapsedRealtime() - t2} ms: $system")
        }
        whisper.unload()
        tts.shutdown()
        Log.i(TAG, "END")
    }

    private fun system(samples: FloatArray): String {
        val pcm = ByteArray((samples.size + LEAD + TAIL) * 2)
        for (i in samples.indices) {
            val s = (samples[i] * 32767 * 0.6f).toInt()
            pcm[(i + LEAD) * 2] = s.toByte()
            pcm[(i + LEAD) * 2 + 1] = (s shr 8).toByte()
        }
        val pipe = ParcelFileDescriptor.createPipe()
        val over = CountDownLatch(1)
        var result = "-"
        lateinit var rec: SpeechRecognizer
        main.post {
            rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(applicationContext)
            rec.setRecognitionListener(object : RecognitionListener {
                fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.joinToString(" // ")
                override fun onReadyForSpeech(p: Bundle?) { Log.i(TAG, "ready") }
                override fun onBeginningOfSpeech() { Log.i(TAG, "speech") }
                override fun onRmsChanged(v: Float) = Unit
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() { Log.i(TAG, "end of speech") }
                override fun onError(e: Int) { result = "error $e"; over.countDown() }
                override fun onResults(b: Bundle?) { result = "FINAL ${text(b)}"; over.countDown() }
                override fun onPartialResults(b: Bundle?) { Log.i(TAG, "partial ${text(b)}") }
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
            rec.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias))
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16_000),
            )
        }
        Thread {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                    var at = 0
                    while (at < pcm.size) { // as fast as a microphone would give it
                        val n = minOf(960, pcm.size - at)
                        out.write(pcm, at, n)
                        at += n
                        if (pace > 0) Thread.sleep(pace)
                    }
                }
            }.onFailure { Log.i(TAG, "pipe ${it.javaClass.simpleName}") }
        }.start()
        if (!over.await(12, TimeUnit.SECONDS)) result = "TIMEOUT"
        main.post { rec.destroy(); pipe[0].close() }
        return result
    }

    private companion object {
        const val TAG = "HearProbe"
        const val LEAD = 4_800
        const val TAIL = 24_000
    }
}
