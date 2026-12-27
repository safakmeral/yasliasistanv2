package tr.yasliasistan.speech.whisper

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import tr.yasliasistan.core.dialog.VoiceCommands
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.WakePhrase
import tr.yasliasistan.speech.ears.SmallEar
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Waits for "Liva" (B8, optional, off by default). The microphone stream is only measured for
 * loudness; a short spoken piece goes to the Turkish model inside the app ([SmallEar]; where that cannot run,
 * the small Whisper model) and is wiped right after.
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

    val modelReady: Boolean get() = SmallEar.available || (WhisperNative.isAvailable && models.find(MODEL.fileName) != null)

    val listening: Boolean get() = recorder != null

    fun start() {
        if (recorder != null) return
        val model = if (SmallEar.available) null else models.find(MODEL.fileName) ?: return
        val segments = WakeSegmenter()
        val tail = CallTail()
        var began = 0L
        lateinit var own: MicRecorder
        own = MicRecorder(object : MicRecorder.Callbacks {
            override fun onStarted() = SafeLog.event(TAG, "waiting for the call")

            override fun onFrame(frame: ShortArray, length: Int) {
                val before = segments.speaking
                tail.append(frame, length)
                val clip = segments.onFrame(frame, length)
                // The detector notices speech a few frames late.
                if (!before && segments.speaking) began = tail.heard - LEAD
                clip ?: return
                val from = began
                // One piece at a time: with a television on, the phone must not fall behind and heat up.
                if (!decoding.compareAndSet(false, true)) return clip.fill(0f)
                try {
                    worker.execute { decode(clip, own) { more -> if (more || segments.speaking) tail.since(from) else null } }
                } catch (e: RejectedExecutionException) {
                    clip.fill(0f)
                    decoding.set(false)
                }
            }

            override fun onClosed(error: MicRecorder.MicError?) {
                segments.wipe()
                tail.wipe()
                SafeLog.event(TAG, "microphone closed error=$error")
                main.post { if (recorder === own) recorder = null }
            }
        })
        recorder = own
        if (model != null) worker.execute { transcriber.load(model) }
        SmallEar.keep = model == null
        SmallEar.warmUp()
        own.start()
    }

    fun stop() {
        recorder?.requestStop()
        recorder = null
        SmallEar.keep = false
    }

    fun release() {
        stop()
        transcriber.abort()
        worker.execute { transcriber.unload() }
        worker.shutdown()
    }

    /** [rest]: the sound since the call began, when something was said after it (true = the clip itself holds more words). */
    private fun decode(clip: FloatArray, from: MicRecorder, rest: (Boolean) -> ShortArray?) {
        try {
            val text = (if (SmallEar.available) SmallEar.hearNow(clip) else hear(transcriber, clip, main)?.text) ?: return
            val called = WakePhrase.heardIn(text)
            SafeLog.event(TAG, "piece called=$called")
            SafeLog.content(TAG) { "piece: $text" }
            val stop = !called && VoiceCommands.soundsLikeStop(text)
            if (called) main.post {
                if (recorder === from) {
                    rest(!WakePhrase.after(text).isNullOrBlank())?.let { CallTail.offer(it, SystemClock.elapsedRealtime()) }
                    onWake()
                }
            }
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

        /** 300 ms before the detector noticed the voice. */
        private const val LEAD = MicRecorder.RATE * 3L / 10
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
