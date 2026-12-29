package tr.yasliasistan.speech.ears

import android.os.Handler
import android.os.Looper
import tr.yasliasistan.speech.whisper.MicRecorder

/**
 * The microphone of the "sesimi tanıt" page. It stays open from word to word; only the seconds [WordWindow] was asked
 * for are handed over, the rest is gone at once. Main thread, results too.
 */
class SampleMic(private val onResult: (WordWindow.Result) -> Unit, private val onFailed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val window = WordWindow()

    /** Asked for and not begun yet; true = a sentence. */
    @Volatile private var asked: Boolean? = null
    @Volatile private var stopped = false

    private val recorder = MicRecorder(object : MicRecorder.Callbacks {
        override fun onStarted() = Unit

        override fun onFrame(frame: ShortArray, length: Int) {
            asked?.let { asked = null; window.ask(it) }
            val result = window.hear(frame, length) ?: return
            main.post { if (!stopped) onResult(result) }
        }

        override fun onClosed(error: MicRecorder.MicError?) {
            window.wipe()
            if (error != null) main.post { if (!stopped) onFailed() }
        }
    })

    fun start() = recorder.start()

    /** The next word is said from now on, or with [sentence] a longer text. */
    fun ask(sentence: Boolean) {
        asked = sentence
    }

    fun stop() {
        stopped = true
        recorder.requestStop()
    }
}
