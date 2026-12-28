package tr.yasliasistan.speech.ears

import android.os.SystemClock
import tr.yasliasistan.speech.whisper.CallTail
import tr.yasliasistan.speech.whisper.MicRecorder

/**
 * The microphone of a live talk: 16 kHz frames of 30 ms as long as it is open, beginning with what was said right
 * after "Liva" while it was still opening.
 *
 * It opens like the "Liva" microphone: changing to the echo-cancelling one stops the sound of the phone for about
 * 0.6 s (measured 2026-12-28), and the first words were lost in it. [cancelEcho] changes over when the assistant
 * begins to speak for the first time; then nobody else is speaking.
 */
class LiveMic(private val onSound: (ShortArray) -> Unit, private val onFailed: () -> Unit) {
    private val carried = CallTail.takeLive(SystemClock.elapsedRealtime())
    private val said = if (carried == null) CallTail.take(SystemClock.elapsedRealtime()) else null

    /** The one whose sound counts. */
    @Volatile private var current: MicRecorder? = null
    @Volatile private var stopped = false
    private var cancelling = false

    fun start() = open(echoCancel = false) { (carried?.take() ?: said)?.takeIf { it.isNotEmpty() }?.let(onSound) }

    /** Main thread; only the first call does something. */
    fun cancelEcho() {
        if (cancelling || stopped) return
        cancelling = true
        val before = current
        open(echoCancel = true) { before?.requestStop() }
    }

    fun stop() {
        stopped = true
        current?.requestStop()
    }

    private fun open(echoCancel: Boolean, opened: () -> Unit) {
        lateinit var own: MicRecorder
        own = MicRecorder(object : MicRecorder.Callbacks {
            override fun onStarted() {
                opened()
                current = own
                if (stopped) own.requestStop()
            }

            override fun onFrame(frame: ShortArray, length: Int) {
                if (current === own && !stopped) onSound(frame.copyOf(length))
            }

            // The second one failing to open changes nothing: the first goes on.
            override fun onClosed(error: MicRecorder.MicError?) {
                if (error != null && !stopped && (current == null || current === own)) onFailed()
            }
        }, echoCancel)
        own.start()
    }
}
