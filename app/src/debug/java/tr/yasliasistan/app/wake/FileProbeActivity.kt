package tr.yasliasistan.app.wake

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import kotlin.random.Random
import tr.yasliasistan.speech.recognition.ListenConfig
import tr.yasliasistan.speech.recognition.SelectedSpeechEngine
import tr.yasliasistan.speech.recognition.SpeechListener
import tr.yasliasistan.speech.recognition.SpeechOutcome
import tr.yasliasistan.speech.whisper.MicSource
import tr.yasliasistan.speech.whisper.WavAudio

/**
 * DEBUG BUILDS ONLY: recordings (16 kHz WAV in external files/probe) go through the app's own listening, one
 * turn each, in place of the microphone. Prints what was heard and how long after the last sample it was there.
 */
class FileProbeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())

    /** The user's own "Liva" switch comes back when the probe is over. */
    private var before = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        before = WakeSettings.on.value
        WakeSettings.set(false)
        val files = getExternalFilesDir("probe")!!.listFiles().orEmpty().filter { it.extension == "wav" }.sortedBy(File::getName)
        if (intent.getBooleanExtra("spot", false)) return finish().also { Thread { spot(files) }.start() }
        val engine = SelectedSpeechEngine(applicationContext)
        engine.checkAvailability { next(engine, files, 0) }
        finish()
    }

    /** Every file through the "Liva" spotter as fast as it goes: the best score and the time one 80 ms step takes. */
    private fun spot(files: List<File>) {
        for (file in files) {
            val s = LivaSpotter.open(applicationContext) ?: return run { Log.i(TAG, "no spotter") }
            val voice = WavAudio.toWhisperInput(WavAudio.parse(file.readBytes()))
            val frame = ShortArray(480)
            var best = 0f
            var at = 0
            val began = android.os.SystemClock.elapsedRealtimeNanos()
            for (i in 0..voice.size - 480 step 480) {
                for (k in 0 until 480) frame[k] = (voice[i + k] * 32768).toInt().coerceIn(-32768, 32767).toShort()
                val p = s.hear(frame, 480)
                if (p > best) { best = p; at = i }
            }
            val steps = voice.size / 1280
            Log.i(TAG, "SPOT ${file.name} best=%.3f at=%.2f step=%.1f ms".format(java.util.Locale.ROOT, best, at / 16000f, (android.os.SystemClock.elapsedRealtimeNanos() - began) / 1e6 / steps))
            s.close()
        }
        ended()
    }

    private fun ended() {
        WakeSettings.set(before)
        Log.i(TAG, "END")
    }

    private fun next(engine: SelectedSpeechEngine, files: List<File>, i: Int) {
        val file = files.getOrNull(i) ?: return run { MicSource.replacement = null; engine.release(); ended() }
        val voice = WavAudio.toWhisperInput(WavAudio.parse(file.readBytes()))
        val end = LEAD + voice.size
        var at = 0
        var begin = 0L
        MicSource.replacement = { frame ->
            if (begin == 0L) begin = SystemClock.elapsedRealtime()
            for (k in frame.indices) frame[k] = ((voice.getOrElse(at + k - LEAD) { 0f } * 32767).toInt() + Random.nextInt(-20, 20)).coerceIn(-32768, 32767).toShort()
            at += frame.size
        }
        engine.startListening(
            object : SpeechListener {
                override fun onListening() = Unit
                override fun onPartialText(text: String) = Unit
                override fun onOutcome(outcome: SpeechOutcome) {
                    val late = SystemClock.elapsedRealtime() - begin - end * 1000L / 16_000
                    val h = outcome as? SpeechOutcome.Heard
                    Log.i(TAG, "| ${file.name} | $late | ${h?.text} | ${h?.partialOnly} | ${h?.alternatives?.joinToString(" // ")}")
                    main.postDelayed({ next(engine, files, i + 1) }, 300)
                }
            },
            ListenConfig(noSpeechMs = 4_000),
        )
    }

    private companion object {
        const val TAG = "FileProbe"
        const val LEAD = 8_000
    }
}
