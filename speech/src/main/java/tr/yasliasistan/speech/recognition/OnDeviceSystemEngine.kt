package tr.yasliasistan.speech.recognition

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import tr.yasliasistan.core.log.SafeLog

/**
 * Android's built-in OFFLINE recognizer (SpeechRecognizer.createOnDeviceSpeechRecognizer, API 31+).
 *
 * NFG-16/17/48: only the on-device recognizer is ever created. This class never uses
 * the default (possibly online) recognizer service; on API 29-30 or when Turkish is missing it
 * reports "unavailable" instead of falling back. Audio stays inside the recognition service's
 * memory and is never written to a file by us (NFG-49).
 */
class OnDeviceSystemEngine(context: Context) : SpeechEngine, LanguagePackInstaller {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scheduler = TurnScheduler { delayMs, action ->
        val runnable = Runnable(action)
        handler.postDelayed(runnable, delayMs)
        Cancellable { handler.removeCallbacks(runnable) }
    }

    private var recognizer: SpeechRecognizer? = null
    private var turn: RecognitionTurn? = null
    private val support = OnDeviceSupport(appContext, handler)

    override fun checkAvailability(onResult: (EngineAvailability) -> Unit) {
        support.check(ListenConfig.TURKISH) { availability ->
            SafeLog.event(TAG, "availability=$availability")
            onResult(availability)
        }
    }

    private val piped: PipedListening? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null else PipedListening(appContext, handler, scheduler, ::recognizerIntent)
    }

    /** We record; the recognizer only gets the sound ([PipedListening]). */
    val ownMicrophone: Boolean get() = piped?.refused == false

    override fun startListening(listener: SpeechListener, config: ListenConfig) {
        val own = piped?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !it.refused }
        if (own != null) own.start(listener, config) else listen(listener, config, mayRetry = true)
    }

    /**
     * Device finding: a turn opened right after the last one was cancelled fails at once with "client" or
     * "busy" (the service is still closing). Before the microphone ever opened that is not the user's problem:
     * a new recognizer tries once more.
     */
    private fun listen(listener: SpeechListener, config: ListenConfig, mayRetry: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            listener.onOutcome(SpeechOutcome.Failed(FailureReason.ENGINE_UNAVAILABLE))
            return
        }
        turn?.cancelRequested()
        val rec = recognizer ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            .also { recognizer = it }
        val startedAt = SystemClock.elapsedRealtime()
        var opened = false
        lateinit var self: RecognitionTurn
        val newTurn = RecognitionTurn(
            config = config,
            scheduler = scheduler,
            mic = object : RecognitionTurn.MicControl {
                override fun stop() = rec.stopListening()
                override fun abort() = rec.cancel()
            },
            listener = object : SpeechListener by listener {
                override fun onListening() {
                    opened = true
                    SafeLog.event(TAG, "mic open after ${SystemClock.elapsedRealtime() - startedAt} ms")
                    listener.onListening()
                }

                override fun onOutcome(outcome: SpeechOutcome) {
                    val early = outcome is SpeechOutcome.Failed && !opened &&
                        (outcome.reason == FailureReason.OTHER || outcome.reason == FailureReason.BUSY)
                    if (early && mayRetry) {
                        SafeLog.event(TAG, "not open yet, trying once more")
                        handler.postDelayed({
                            if (turn !== self) return@postDelayed // another turn has begun, or this one was given up
                            recognizer?.destroy()
                            recognizer = null
                            listen(listener, config, mayRetry = false)
                        }, RETRY_MS)
                        return
                    }
                    SafeLog.event(TAG, "turn over: ${outcome.kind()} after ${SystemClock.elapsedRealtime() - startedAt} ms")
                    if (outcome is SpeechOutcome.Heard) SafeLog.content(TAG) { "heard: ${outcome.text}" }
                    listener.onOutcome(outcome)
                }
            },
        )
        self = newTurn
        turn = newTurn
        rec.setRecognitionListener(PlatformListener(newTurn))
        rec.startListening(recognizerIntent(config))
    }

    override fun speechOver(): Boolean = piped?.speechOver() == true

    override fun finishListening() {
        piped?.finish()
        turn?.finishRequested()
    }

    override fun cancel() {
        piped?.cancel()
        turn?.cancelRequested()
        turn = null // a waiting second try is given up too
    }

    override fun release() {
        piped?.cancel()
        turn?.cancelRequested()
        turn = null
        recognizer?.destroy()
        recognizer = null
        support.release()
    }

    override fun requestLanguageDownload(onResult: (DownloadRequest) -> Unit) {
        support.requestDownload(recognizerIntent(ListenConfig())) { result ->
            SafeLog.event(TAG, "download request=$result")
            onResult(result)
        }
    }

    private fun recognizerIntent(config: ListenConfig) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.languageTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_GUESSES)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        // Hints only; many recognizers ignore them, so RecognitionTurn enforces the timing itself.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, config.silenceMs)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, config.silenceMs)
    }

    /** Recreate the recognizer before the next turn (after client/busy/disconnect errors). */
    private fun dropRecognizerLater() {
        handler.post {
            if (turn?.isFinished != false) {
                recognizer?.destroy()
                recognizer = null
            }
        }
    }

    private inner class PlatformListener(private val turn: RecognitionTurn) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = turn.onReady()
        override fun onBeginningOfSpeech() = turn.onSpeechActivity()
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit // raw audio is never kept
        override fun onEndOfSpeech() = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            firstText(partialResults)?.let(turn::onPartialText)
        }

        override fun onResults(results: Bundle?) = turn.onFinalText(firstText(results))

        override fun onError(error: Int) {
            SafeLog.event(TAG, "recognizer error=$error", SafeLog.Level.WARN)
            turn.onError(error)
            if (RecognizerErrors.needsFreshRecognizer(error)) dropRecognizerLater()
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        private fun firstText(bundle: Bundle?): String? =
            bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
    }

    private companion object {
        const val TAG = "OnDeviceSpeech"
        const val RETRY_MS = 350L

        /** The right words are often the second guess; the decision rules choose ([SpeechOutcome.Heard.alternatives]). */
        const val MAX_GUESSES = 5
    }
}
