package tr.yasliasistan.speech.recognition

import android.annotation.TargetApi
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import tr.yasliasistan.core.dialog.UtteranceEnd
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.FarVoice
import tr.yasliasistan.speech.ears.Ears
import tr.yasliasistan.speech.ears.SmallEar
import tr.yasliasistan.speech.whisper.CallTail
import tr.yasliasistan.speech.whisper.EnergyVad
import tr.yasliasistan.speech.whisper.MicRecorder
import tr.yasliasistan.speech.whisper.WakeListener
import tr.yasliasistan.speech.whisper.WhisperModelStore
import tr.yasliasistan.speech.whisper.WhisperTranscriber

/**
 * Listening with our own microphone; the phone's OFFLINE recognizer gets the sound through a pipe
 * (Android 13+). Why (Galaxy A15, 26.12.2026):
 * - the microphone opens at once and nothing said before the recognizer is ready is lost;
 * - our voice stays audible while the microphone is open, so "dur" works while the assistant talks;
 * - a stuck recognizer is replaced by a new one that hears the same words again.
 *
 * The pipe goes only to the on-device recognizer; the sound stays in memory and is wiped (NFG-16/48/49).
 * Since 27.12.2026 two more recognizers hear the same sound ([Ears]): a small one inside the app and, only with
 * the user's separate consent, a large one on the internet.
 * Main thread only.
 */
@TargetApi(Build.VERSION_CODES.TIRAMISU)
internal class PipedListening(
    private val context: Context,
    private val handler: Handler,
    private val scheduler: TurnScheduler,
    private val intentFor: (ListenConfig) -> Intent,
) {
    private var session: Session? = null
    private var lastClosedAt = 0L

    /** Turns in a row in which a voice was heard but the recognizer said nothing. */
    private var deafTurns = 0

    /** The recognizer refuses our sound on this phone: the engine goes back to its own microphone. */
    var refused = false
        private set
    private var refusals = 0

    val running: Boolean get() = session != null

    fun start(listener: SpeechListener, config: ListenConfig) {
        cancel()
        session = Session(listener, config).also { it.begin() }
    }

    fun speechOver(): Boolean {
        val turn = session?.turn ?: return false
        session?.ordinary()
        turn.speechOver()
        return !turn.isFinished
    }

    fun finish() {
        session?.turn?.finishRequested()
    }

    fun cancel() {
        session?.cancel()
    }

    private inner class Session(private val listener: SpeechListener, private val config: ListenConfig) : MicRecorder.Callbacks {
        private val startedAt = SystemClock.elapsedRealtime()
        private val feed = AudioFeed(maxSamples = (((if (config.duringSpeech) 2 else 1) * config.maxMs + 5_000) * MicRecorder.RATE / 1000).toInt())
        private val recorder = MicRecorder(this, echoCancel = config.duringSpeech)
        private val vad = EnergyVad(if (config.duringSpeech) EnergyVad.Config.DURING_SPEECH else EnergyVad.Config(minSpeechDbfs = FAR_SPEECH_DBFS))
        private val farVoice = FarVoice()
        private var settled = false
        private val ears: Ears = Ears(handler, feed, phone = { turn.words }) { heard ->
            if (ordinary && !turn.isFinished) {
                settled = true
                turn.settle(heard)
                settled = false
            }
        }
        private var speaking = false
        private var quietFrames = 0

        /** Nothing of ours is in the air: the other recognizers may help. */
        @Volatile
        private var ordinary = !config.duringSpeech
        private var attempt: Attempt? = null
        private var replays = 0
        private var lastVoicePost = 0L
        private var carried: CallTail.Live? = null
        private var early: ShortArray? = null

        /** What is said between this turn and the next: the microphone stays open a moment longer and hands it over. */
        private val between = CallTail(BETWEEN_SECONDS)

        @Volatile
        private var after = false
        private var goesOn: CallTail.Live? = null

        private fun letGo() {
            if (after) return
            after = true
            val live = CallTail.Live(between, 0) { recorder.requestStop() }
            goesOn = live
            CallTail.offerLive(live, SystemClock.elapsedRealtime())
            handler.postDelayed({ if (!live.claimed) CallTail.withdraw(live) }, BETWEEN_MS)
            handler.postDelayed({ recorder.requestStop() }, BETWEEN_MS + OPENING_MS)
        }

        private fun giveUp() {
            goesOn?.let(CallTail::withdraw)
            goesOn = null
            recorder.requestStop()
        }

        @Volatile
        private var voiceFrames = 0

        val turn: PipedTurn = PipedTurn(
            config = config,
            scheduler = scheduler,
            endWaitMs = UtteranceEnd::waitMs,
            control = object : PipedTurn.Control {
                override fun endOfSound() {
                    SafeLog.event(TAG, "sound ended after ${elapsed()} ms")
                    letGo()
                    feed.end()
                }

                override fun close() {
                    letGo()
                    attempt?.close()
                    attempt = null
                    feed.end()
                }
            },
            listener = object : SpeechListener by listener {
                override fun onListening() {
                    SafeLog.event(TAG, "mic open after ${elapsed()} ms")
                    listener.onListening()
                }

                override fun onOutcome(outcome: SpeechOutcome) {
                    if (outcome is SpeechOutcome.Heard && !outcome.partialOnly) deafTurns = 0
                    val heard = outcome as? SpeechOutcome.Heard
                    val askOthers = ordinary && !settled && (heard != null || (outcome == SpeechOutcome.NothingHeard && voiceFrames >= MIN_VOICE_FRAMES))
                    if (askOthers) ears.decide(heard, ::deliver) else deliver(outcome)
                }

                private fun deliver(outcome: SpeechOutcome) {
                    if (session === this@Session) session = null
                    ears.close()
                    if (outcome !is SpeechOutcome.Heard) giveUp()
                    SafeLog.event(TAG, "turn over: ${outcome.kind()} after ${elapsed()} ms")
                    if (outcome is SpeechOutcome.Heard) SafeLog.content(TAG) { "heard: ${outcome.text}" }
                    listener.onOutcome(outcome)
                }
            },
        )

        /** Our own sentence is over, or there was none. */
        fun ordinary() {
            ordinary = true
            if (!turn.hasText) ears.allowLarge()
        }

        fun cancel() {
            if (!turn.isFinished) return turn.cancelRequested()
            // Over already, only the other recognizers were still being asked.
            session = null
            ears.close()
            giveUp()
            listener.onOutcome(SpeechOutcome.Cancelled)
        }

        fun begin() {
            SmallEar.warmUp()
            if (ordinary) ears.allowLarge()
            // "Liva feneri aç" in one breath: what was said right after the call goes ahead of the new sound.
            if (!config.duringSpeech) CallTail.take(SystemClock.elapsedRealtime())?.let {
                feed.append(it, it.size)
                voiceFrames = MIN_VOICE_FRAMES
                speaking = true
                ears.voice(0)
                SafeLog.event(TAG, "goes on after the call with ${it.size / (MicRecorder.RATE / 1000)} ms")
                it.fill(0)
            }
            carried = CallTail.takeLive(SystemClock.elapsedRealtime())
            // Two kinds of microphone at once: the A15 opens the second one only after a second. So the first one ends now.
            if (config.duringSpeech) early = carried?.take().also { carried = null }
            recorder.start()
            // Device finding: a recognizer opened right after the last one was closed can get stuck.
            val rest = lastClosedAt + REST_MS - SystemClock.elapsedRealtime()
            if (rest > 0) handler.postDelayed({ connect(0) }, rest) else connect(0)
        }

        private fun connect(from: Int) {
            if (turn.isFinished) return
            attempt = Attempt(this, from).also { it.open() }
        }

        private fun elapsed() = SystemClock.elapsedRealtime() - startedAt
        fun words(closed: Boolean) = SafeLog.event(TAG, "words after ${elapsed()} ms${if (closed) ", piece closed" else ""}")

        // --- recorder thread ---

        override fun onStarted() {
            (early ?: carried?.take())?.let { before ->
                carried = null
                early = null
                val piece = ShortArray(MicRecorder.FRAME)
                for (start in 0..before.size - piece.size step piece.size) {
                    before.copyInto(piece, 0, start, start + piece.size)
                    onFrame(piece, piece.size)
                }
                SafeLog.event(TAG, "the microphone before handed over ${before.size / (MicRecorder.RATE / 1000)} ms")
                before.fill(0)
            }
            handler.post { turn.onOpen() }
        }

        override fun onFrame(frame: ShortArray, length: Int) {
            if (after) return between.append(frame, length)
            val voice = vad.process(frame, length)
            // While we talk ourselves it would raise what is left of our own voice.
            if (ordinary) farVoice.raise(frame, length)
            feed.append(frame, length)
            // Of a sentence begun in one breath with the call, the detector only sees the end.
            if (speaking && !voice && quietFrames++ < QUIET_FRAMES) return
            if (voice) quietFrames = 0
            if (voice != speaking) {
                speaking = voice
                if (voice) ears.voice(feed.size - ONSET_SAMPLES) else ears.quiet(feed.size)
            }
            if (!voice) return
            voiceFrames++
            val now = SystemClock.elapsedRealtime()
            if (now - lastVoicePost < VOICE_POST_MS) return
            lastVoicePost = now
            handler.post { turn.onVoice() }
        }

        override fun onClosed(error: MicRecorder.MicError?) {
            between.wipe()
            if (error == null) return
            SafeLog.event(TAG, "microphone error: $error", SafeLog.Level.WARN)
            handler.post {
                turn.fail(if (error == MicRecorder.MicError.PERMISSION) FailureReason.MIC_PERMISSION_MISSING else FailureReason.AUDIO)
            }
        }

        // --- what became of one recognizer ---

        /** The recognizer ended without words or got stuck: a new one takes over, or the small model tries. */
        fun attemptOver(over: Attempt, stuck: Boolean, error: Int?) {
            if (turn.isFinished || attempt !== over) return
            val failure = error?.let(RecognizerErrors::failureFor)
            if (failure == FailureReason.LANGUAGE_UNAVAILABLE || failure == FailureReason.ENGINE_UNAVAILABLE) {
                turn.fail(failure)
                return
            }
            if (!over.wasReady && error != null && ++refusals >= MAX_REFUSALS) {
                refused = true
                SafeLog.event(TAG, "own sound refused; the recognizer's microphone is used", SafeLog.Level.WARN)
                turn.fail(FailureReason.OTHER)
                return
            }
            over.close()
            attempt = null
            if (turn.hasText) {
                turn.onResult(null)
                return
            }
            val voice = voiceFrames >= MIN_VOICE_FRAMES
            SafeLog.event(TAG, "recognizer over without words: error=$error stuck=$stuck voice=$voice replays=$replays")
            when {
                // Only silence so far: go on listening from here.
                !voice && !stuck -> handler.postDelayed({ connect(maxOf(0, feed.size - LEAD_SAMPLES)) }, REST_MS)
                replays++ < 1 -> handler.postDelayed({ connect(0) }, REST_MS)
                else -> {
                    deafTurns++
                    if (stuck || deafTurns >= 2) askSmallModel() else turn.nothingHeard()
                }
            }
        }

        private fun askSmallModel() {
            if (SmallEar.available) return turn.nothingHeard() // it is asked anyway
            val model = WhisperModelStore.forContext(context).find(WakeListener.MODEL.fileName)
            if (model == null) {
                turn.nothingHeard()
                return
            }
            recorder.requestStop()
            val clip = feed.samples(SMALL_MODEL_SAMPLES)
            Thread({
                val transcriber = WhisperTranscriber()
                val text = try {
                    if (transcriber.load(model)) WakeListener.hear(transcriber, clip, handler)?.text else null
                } finally {
                    clip.fill(0f)
                    transcriber.unload()
                }
                SafeLog.event(TAG, "small model asked: found=${!text.isNullOrBlank()}")
                handler.post { turn.onWeakText(text) }
            }, "whisper-help").start()
        }

        fun soundFeed() = feed
        fun recognizerIntent(input: ParcelFileDescriptor) = intentFor(config).apply {
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, input)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, MicRecorder.RATE)
        }

        fun settle() = ears.settle()

        fun accepted() {
            refusals = 0
        }
    }

    /** One recognizer fed with the turn's sound from sample [from] on. */
    private inner class Attempt(private val owner: Session, private val from: Int) : RecognitionListener {
        private var recognizer: SpeechRecognizer? = null
        private var input: ParcelFileDescriptor? = null

        @Volatile
        private var closed = false
        var wasReady = false
            private set

        fun open() {
            val pipe = ParcelFileDescriptor.createPipe()
            input = pipe[0]
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = rec
            rec.setRecognitionListener(this)
            rec.startListening(owner.recognizerIntent(pipe[0]))
            Thread({ feedPipe(pipe[1]) }, "mic-pipe").start()
        }

        fun close() {
            if (closed) return
            closed = true
            lastClosedAt = SystemClock.elapsedRealtime()
            recognizer?.run {
                cancel()
                destroy()
            }
            recognizer = null
            runCatching { input?.close() }
        }

        /** Never blocks for good: a full pipe that nobody empties means the recognizer is stuck. */
        private fun feedPipe(output: ParcelFileDescriptor) {
            val bytes = ByteArray(MicRecorder.FRAME * 2)
            var at = from
            var fullSince = 0L
            try {
                val fd = output.fileDescriptor
                Os.fcntlInt(fd, OsConstants.F_SETFL, OsConstants.O_NONBLOCK or OsConstants.O_WRONLY)
                while (!closed) {
                    val n = owner.soundFeed().read(at, bytes)
                    if (n < 0) break
                    var sent = 0
                    while (sent < n && !closed) {
                        try {
                            sent += Os.write(fd, bytes, sent, n - sent)
                            fullSince = 0
                        } catch (e: ErrnoException) {
                            if (e.errno != OsConstants.EAGAIN) throw e
                            val now = SystemClock.elapsedRealtime()
                            if (fullSince == 0L) fullSince = now
                            if (now - fullSince > STUCK_MS) {
                                handler.post { over(stuck = true) }
                                return
                            }
                            Thread.sleep(PIPE_WAIT_MS)
                        }
                    }
                    at += n / 2
                }
            } catch (e: ErrnoException) {
                // The recognizer closed its end; its own callback tells the rest.
                SafeLog.event(TAG, "pipe closed errno=${e.errno}")
            } finally {
                bytes.fill(0)
                runCatching { output.close() }
            }
        }

        private fun over(stuck: Boolean = false, error: Int? = null) {
            if (!closed) owner.attemptOver(this, stuck, error)
        }

        private fun guesses(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        private fun words(bundle: Bundle?) = guesses(bundle).firstOrNull()

        override fun onReadyForSpeech(params: Bundle?) {
            wasReady = true
            owner.accepted()
        }

        override fun onBeginningOfSpeech() {
            if (!closed) owner.turn.onPieceBegin()
        }

        override fun onEndOfSpeech() {
            if (!closed) owner.turn.onPieceEnd()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (closed) return
            val said = guesses(partialResults)
            said.firstOrNull()?.let {
                owner.words(it.startsWith(" "))
                owner.turn.onPartial(it, said.drop(1))
                owner.settle()
            }
        }

        override fun onResults(results: Bundle?) {
            if (closed) return
            val text = words(results)
            if (owner.turn.hasText || !text.isNullOrBlank()) owner.turn.onResult(text) else over()
        }

        override fun onError(error: Int) {
            if (closed) return
            SafeLog.event(TAG, "recognizer error=$error", SafeLog.Level.WARN)
            over(error = error)
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        const val TAG = "PipedSpeech"

        /** So long the microphone waits for the next turn; no turn follows a sentence that ends the talk. */
        const val BETWEEN_MS = 1_200L
        const val OPENING_MS = 1_500L
        const val BETWEEN_SECONDS = 3

        /** Quiet time between two recognizers. */
        const val REST_MS = 250L
        const val STUCK_MS = 2_000L
        const val PIPE_WAIT_MS = 20L
        const val VOICE_POST_MS = 300L
        const val MAX_REFUSALS = 3

        /** 300 ms of voice: less is a click, not a word. */
        const val MIN_VOICE_FRAMES = 10
        const val LEAD_SAMPLES = MicRecorder.RATE / 2

        /** The detector notices a voice a few frames late, and soft first sounds not at all. */
        const val ONSET_SAMPLES = MicRecorder.RATE * 4 / 10

        /** On top of the detector's own 300 ms: a gap between two words is no pause yet. */
        const val QUIET_FRAMES = 3

        /** Somebody across the room; what is softer than this is the room itself. */
        const val FAR_SPEECH_DBFS = -60.0
        const val SMALL_MODEL_SAMPLES = MicRecorder.RATE * 9
    }
}

internal fun SpeechOutcome.kind(): String = when (this) {
    is SpeechOutcome.Heard -> "heard"
    SpeechOutcome.NothingHeard -> "nothing"
    SpeechOutcome.Cancelled -> "cancelled"
    is SpeechOutcome.Failed -> "failed:$reason"
}
