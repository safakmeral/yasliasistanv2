package tr.yasliasistan.speech.ears

import android.os.Handler
import android.os.Looper
import tr.yasliasistan.speech.whisper.MicRecorder

/**
 * The microphone of the "sesimi tanıt" page. It stays open from word to word; only what [SampleCutter] cuts out is
 * handed over, the rest is gone at once. Main thread, results too.
 */
class SampleMic(private val onResult: (SampleCutter.Result) -> Unit, private val onFailed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val cutter = SampleCutter()

    /** Only while a word is asked for is anything listened to. */
    @Volatile private var asked: Boolean? = null
    @Volatile private var stopped = false

    private val recorder = MicRecorder(object : MicRecorder.Callbacks {
        private var current: Any? = null

        override fun onStarted() = Unit

        override fun onFrame(frame: ShortArray, length: Int) {
            val sentence = asked ?: return
            if (current !== sentence) cutter.ask(sentence)
            current = sentence
            val result = cutter.hear(frame, length) ?: return
            asked = null
            current = null
            main.post { if (!stopped) onResult(result) }
        }

        override fun onClosed(error: MicRecorder.MicError?) {
            cutter.wipe()
            if (error != null) main.post { if (!stopped) onFailed() }
        }
    })

    fun start() = recorder.start()

    /** The next word, or with [sentence] a longer text. */
    fun ask(sentence: Boolean) {
        asked = sentence
    }

    fun stop() {
        stopped = true
        recorder.requestStop()
    }
}
