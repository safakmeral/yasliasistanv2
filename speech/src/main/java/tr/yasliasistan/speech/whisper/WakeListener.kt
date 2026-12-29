package tr.yasliasistan.speech.whisper

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import tr.yasliasistan.core.dialog.VoiceCommands
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.CallGate
import tr.yasliasistan.core.wake.WakePhrase
import tr.yasliasistan.core.wake.WordLevel
import tr.yasliasistan.speech.ears.SmallEar
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Waits for "Liva" (B8, optional, off by default). A model that knows only this word hears it in the running sound
 * ([CallSpotter]), also from far away and through noise. Beside it a short spoken piece goes to the Turkish model
 * inside the app ([SmallEar]; where that cannot run, the small Whisper model) and is wiped right after.
 * Nothing is logged or sent, and nothing stored unless the user turned [CallSounds] on. Main thread only; [onWake] comes on the main thread.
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

    /** Closing, but its last sound is still wanted by the turn the call opens. */
    private var handingOver: MicRecorder? = null
    private val gate = CallGate()

    /** Loading the models takes a moment in which a call would be missed; between two uses they wait here. */
    private val spare = AtomicReference<CallSpotter?>(null)

    @Volatile
    private var released = false

    val modelReady: Boolean get() = SmallEar.available || (WhisperNative.isAvailable && models.find(MODEL.fileName) != null)

    val listening: Boolean get() = recorder != null

    fun start() {
        if (recorder != null) return
        val model = if (SmallEar.available) null else models.find(MODEL.fileName) ?: return
        val segments = WakeSegmenter()
        val tail = CallTail()
        var began = 0L
        var spotter: CallSpotter? = null
        var called = false
        gate.reset()
        // A talk has just ended: its microphone goes on until this one is open, and what it heard is listened to first.
        val before = CallTail.takeLive(SystemClock.elapsedRealtime())
        lateinit var own: MicRecorder
        own = MicRecorder(object : MicRecorder.Callbacks {
            override fun onStarted() {
                spotter = spare.getAndSet(null) ?: CallSpotters.create?.invoke()
                val said = before?.take()
                SafeLog.event(TAG, "waiting for the call, spotter=${spotter != null}, carried ${(said?.size ?: 0) / (MicRecorder.RATE / 1000)} ms")
                said ?: return
                for (at in said.indices step MicRecorder.FRAME) said.copyOfRange(at, minOf(at + MicRecorder.FRAME, said.size)).let { onFrame(it, it.size) }
                said.fill(0)
            }

            override fun onFrame(frame: ShortArray, length: Int) {
                val before = segments.speaking
                tail.append(frame, length)
                if (called) return // only the sound for the turn that opens now
                val score = spotter?.hear(frame, length) ?: -1f
                val sound = if (score >= 0 && gate.isCall(score, SystemClock.elapsedRealtime())) tail.since(tail.heard - KEPT) else null
                val above = sound?.let(WordLevel::above)
                if (sound != null) SafeLog.event(TAG, "called, score=${(score * 100).toInt()} above the room=${above?.toInt()}")
                if (sound != null && (above == null || above >= WordLevel.LEAST)) {
                    called = true
                    CallSounds.keep?.invoke("model", (score * 100).toInt(), sound)
                    val from = tail.heard - AFTER_WORD
                    main.post { if (recorder === own) woken(own, tail, from) }
                    return
                }
                val clip = segments.onFrame(frame, length)
                // The detector notices speech a few frames late.
                if (!before && segments.speaking) began = tail.heard - LEAD
                clip ?: return
                val from = began
                // One piece at a time: with a television on, the phone must not fall behind and heat up.
                if (!decoding.compareAndSet(false, true)) return clip.fill(0f)
                try {
                    worker.execute { decode(clip, own, { tail.since(from, from + KEPT) }) { more -> if (more || segments.speaking) tail.since(from) else null } }
                } catch (e: RejectedExecutionException) {
                    clip.fill(0f)
                    decoding.set(false)
                }
            }

            override fun onClosed(error: MicRecorder.MicError?) {
                before?.drop()
                segments.wipe()
                tail.wipe()
                spotter?.let(::putBack)
                spotter = null
                SafeLog.event(TAG, "microphone closed error=$error")
                main.post {
                    if (recorder === own) recorder = null
                    if (handingOver === own) handingOver = null
                }
            }
        })
        recorder = own
        if (model != null) worker.execute { transcriber.load(model) }
        SmallEar.keep = model == null
        SmallEar.warmUp()
        own.start()
    }

    fun stop() {
        recorder?.takeIf { it !== handingOver }?.requestStop()
        recorder = null
        SmallEar.keep = false
    }

    /** Whether somebody went on after the last call; when nobody did, the next one has to be clearer for a while. */
    fun wasCall(real: Boolean) = if (real) gate.wasCall() else gate.wasNoCall(SystemClock.elapsedRealtime())

    private fun woken(own: MicRecorder, tail: CallTail, from: Long) {
        handingOver = own
        val live = CallTail.Live(tail, from) { own.requestStop() }
        CallTail.offerLive(live, SystemClock.elapsedRealtime())
        // Nobody took it (another recognizer with its own microphone): it must not stay open beside that one.
        main.postDelayed({ if (!live.claimed) own.requestStop() }, HAND_OVER_MS)
        // A cold microphone took 900 ms to open; the words said meanwhile are only here.
        main.postDelayed({ own.requestStop() }, CLAIMED_MS)
        onWake()
    }

    private fun putBack(s: CallSpotter) {
        s.reset()
        if (released || !spare.compareAndSet(null, s)) return s.close()
        if (released) spare.getAndSet(null)?.close()
    }

    fun release() {
        released = true
        stop()
        spare.getAndSet(null)?.close()
        transcriber.abort()
        worker.execute { transcriber.unload() }
        worker.shutdown()
    }

    /** [sound]: the piece itself; [rest]: the sound since the call began, when something was said after it (true = the clip itself holds more words). */
    private fun decode(clip: FloatArray, from: MicRecorder, sound: () -> ShortArray, rest: (Boolean) -> ShortArray?) {
        try {
            val text = (if (SmallEar.available) SmallEar.hearNow(clip) else hear(transcriber, clip, main)?.text) ?: return
            val called = WakePhrase.heardIn(text)
            SafeLog.event(TAG, "piece called=$called")
            SafeLog.content(TAG) { "piece: $text" }
            val stop = !called && VoiceCommands.soundsLikeStop(text)
            if (called) main.post {
                if (recorder === from) {
                    CallSounds.keep?.invoke("kulak", 0, sound())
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

        /** The word is over a moment before it is recognized; what follows it belongs to the command. */
        private const val AFTER_WORD = MicRecorder.RATE * 15L / 100
        /** What [CallSounds] gets: as much as the spotter judges by. */
        private const val KEPT = MicRecorder.RATE * 21L / 10
        private const val HAND_OVER_MS = 700L
        private const val CLAIMED_MS = 4_000L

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
