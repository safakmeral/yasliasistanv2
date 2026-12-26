package tr.yasliasistan.speech.whisper

import android.content.Context
import android.os.Handler
import android.os.Looper
import tr.yasliasistan.core.dialog.VoiceCommands
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.WakePhrase
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Waits for "Hey yardımcı" (B8, optional, off by default). The microphone stream is only measured for
 * loudness; a short spoken piece goes to the small on-device Whisper model and is wiped right after.
 * Nothing is stored, logged or sent. Main thread only; [onWake] comes on the main thread.
 */
class WakeListener(
    context: Context,
    /** During a lesson a lone "dur" counts too; true = it was used. Main thread. */
    private val onStop: () -> Boolean = { false },
    private val onWake: () -> Unit,
) {

    private val models = WhisperModelStore.forContext(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "wake-decode").apply { priority = Thread.MIN_PRIORITY + 1 } }
    private val transcriber = WhisperTranscriber()
    private val decoding = AtomicBoolean(false)
    private var recorder: MicRecorder? = null

    val modelReady: Boolean get() = WhisperNative.isAvailable && models.find(MODEL.fileName) != null

    val listening: Boolean get() = recorder != null

    fun start() {
        if (recorder != null) return
        val model = models.find(MODEL.fileName) ?: return
        val segments = WakeSegmenter()
        lateinit var own: MicRecorder
        own = MicRecorder(object : MicRecorder.Callbacks {
            override fun onStarted() = SafeLog.event(TAG, "waiting for the call")

            override fun onFrame(frame: ShortArray, length: Int) {
                val clip = segments.onFrame(frame, length) ?: return
                // One piece at a time: with a television on, the phone must not fall behind and heat up.
                if (!decoding.compareAndSet(false, true)) return clip.fill(0f)
                try {
                    worker.execute { decode(clip, own) }
                } catch (e: RejectedExecutionException) {
                    clip.fill(0f)
                    decoding.set(false)
                }
            }

            override fun onClosed(error: MicRecorder.MicError?) {
                segments.wipe()
                SafeLog.event(TAG, "microphone closed error=$error")
                main.post { if (recorder === own) recorder = null }
            }
        })
        recorder = own
        worker.execute { transcriber.load(model) }
        own.start()
    }

    fun stop() {
        recorder?.requestStop()
        recorder = null
    }

    fun release() {
        stop()
        transcriber.abort()
        worker.execute { transcriber.unload() }
        worker.shutdown()
    }

    private fun decode(clip: FloatArray, from: MicRecorder) {
        try {
            val result = hear(transcriber, clip, main) ?: return
            val called = WakePhrase.heardIn(result.text)
            SafeLog.event(TAG, "piece audio=${result.audioMs} ms decode=${result.decodeMs} ms called=$called")
            SafeLog.content(TAG) { "piece: ${result.text}" }
            val stop = !called && VoiceCommands.soundsLikeStop(result.text)
            if (called) main.post { if (recorder === from) onWake() }
            if (stop) main.post { if (recorder === from && onStop()) SafeLog.event(TAG, "stop heard during a lesson") }
        } finally {
            clip.fill(0f)
            decoding.set(false)
        }
    }

    companion object {
        /** The smallest model: this runs again and again while the screen is on. */
        val MODEL: WhisperModelSpec = WhisperModelCatalog.TINY
        private const val TAG = "WakeListener"
        // A clip is at most 2.8 s; the encoder does not need its full 30 s window.
        private val OPTIONS = WhisperOptions(modelFileName = WhisperModels.TINY, threads = 2, audioCtx = 512)

        /** The model now and then repeats one sentence for many seconds; a call never takes that long. */
        private const val MAX_DECODE_MS = 1_500L

        /** Recognizes one piece; null when it failed or took too long. Worker thread. */
        fun hear(transcriber: WhisperTranscriber, clip: FloatArray, timer: Handler): WhisperTranscriber.Result? {
            val tooLong = Runnable(transcriber::abort)
            timer.postDelayed(tooLong, MAX_DECODE_MS)
            return try {
                transcriber.transcribe(clip, OPTIONS)
            } finally {
                timer.removeCallbacks(tooLong)
            }
        }
    }
}
