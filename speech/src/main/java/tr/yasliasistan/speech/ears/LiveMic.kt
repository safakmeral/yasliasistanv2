package tr.yasliasistan.speech.ears

import android.os.SystemClock
import tr.yasliasistan.speech.whisper.CallTail
import tr.yasliasistan.speech.whisper.MicRecorder

/**
 * The microphone of a live talk: 16 kHz frames of 30 ms as long as it is open, beginning with what was said right
 * after "Liva" while it was still opening. Echo-cancelled, since the assistant is talked to while it talks.
 */
class LiveMic(private val onSound: (ShortArray) -> Unit, private val onFailed: () -> Unit) {
    private val carried = CallTail.takeLive(SystemClock.elapsedRealtime())
    private val said = if (carried == null) CallTail.take(SystemClock.elapsedRealtime()) else null

    private val recorder = MicRecorder(object : MicRecorder.Callbacks {
        override fun onStarted() {
            (carried?.take() ?: said)?.takeIf { it.isNotEmpty() }?.let(onSound)
        }

        override fun onFrame(frame: ShortArray, length: Int) = onSound(frame.copyOf(length))
        override fun onClosed(error: MicRecorder.MicError?) {
            if (error != null) onFailed()
        }
    }, echoCancel = true)

    fun start() = recorder.start()
    fun stop() = recorder.requestStop()
}
