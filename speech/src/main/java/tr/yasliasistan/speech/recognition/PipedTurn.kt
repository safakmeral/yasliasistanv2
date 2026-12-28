package tr.yasliasistan.speech.recognition

/**
 * One listening turn whose sound is recorded by us and given to the recognizer. The recognizer cuts the
 * sound into pieces at every pause; the pieces are put together here, and the turn ends when the user is
 * done, not at the first breath ([endWaitMs] judges the words). Exactly one outcome is delivered.
 * Pure logic with a fake clock in tests; main thread only.
 */
class PipedTurn(
    private val config: ListenConfig,
    private val scheduler: TurnScheduler,
    private val endWaitMs: (String) -> Long,
    private val control: Control,
    private val listener: SpeechListener,
) {
    interface Control {
        /** No more sound: the recognizer gets the end of the stream and says its last words. */
        fun endOfSound()

        /** Everything is closed and forgotten. */
        fun close()
    }

    var isFinished = false
        private set

    private var open = false
    private var ending = false
    private val pieces = mutableListOf<String>()
    private var piece = ""

    /** Other guesses for each kept piece, and for the current one. */
    private val otherPieces = mutableListOf<List<String>>()
    private var otherPiece = emptyList<String>()

    /** The recognizer closed the current piece: its words will not change any more. */
    private var pieceClosed = false
    private var shown = ""

    private var noSpeechMs = config.noSpeechMs
    private var noSpeechTimer: Cancellable? = null
    private var quietTimer: Cancellable? = null
    private var maxTimer: Cancellable? = null
    private var graceTimer: Cancellable? = null

    val hasText: Boolean get() = TranscriptFilter.usableText(text()) != null

    private fun text() = (pieces + piece).filter { it.isNotBlank() }.joinToString(" ")

    fun onOpen() {
        if (isFinished || open) return
        open = true
        listener.onListening()
        waitForSpeech()
        maxTimer = scheduler.schedule(config.maxMs) { requestEnd() }
    }

    /** The assistant stopped talking: from now on this is an ordinary turn. */
    fun speechOver() {
        noSpeechMs = ListenConfig.NO_SPEECH_MS
        ordinary = true
        if (isFinished || ending || !open) return
        if (!hasText) waitForSpeech()
        maxTimer?.cancel()
        maxTimer = scheduler.schedule(config.maxMs) { requestEnd() }
    }

    private fun waitForSpeech() {
        noSpeechTimer?.cancel()
        noSpeechTimer = scheduler.schedule(noSpeechMs) { if (!hasText) finish(SpeechOutcome.NothingHeard) }
    }

    /** The user can be heard (loudness only): the turn is not given up while they talk. */
    fun onVoice() {
        lastVoice()
        if (isFinished || ending || hasText || noSpeechTimer == null) return
        waitForSpeech()
    }

    private var early: Cancellable? = null

    /** Our own voice is not in the air (any more). */
    private var ordinary = !config.duringSpeech

    /**
     * The recognizer closes a piece only about a second after the last word. A sentence that is clearly whole
     * ("feneri aç") does not wait for that: once nothing more is heard for a moment, the sound is ended and the
     * final words come at once. Any new voice or word puts it off.
     */
    private fun lastVoice() {
        early?.cancel()
        early = null
        if (isFinished || ending || !open || pieceClosed || !hasText || !ordinary || endWaitMs(text()) > EARLY_ONLY_UP_TO) return
        early = scheduler.schedule(EARLY_MS) { requestEnd() }
    }

    /** A new piece begins; the last one is kept. */
    fun onPieceBegin() {
        if (isFinished || !pieceClosed) return
        keepPiece()
    }

    private fun keepPiece() {
        if (piece.isNotBlank()) {
            pieces += piece
            otherPieces += otherPiece
        }
        piece = ""
        otherPiece = emptyList()
        // pieceClosed stays: until new words come the user is still silent.
    }

    /** The whole sentence with one piece heard differently, best guesses first. */
    private fun alternatives(): List<String> {
        val said = pieces + piece
        val others = otherPieces + listOf(otherPiece)
        return said.indices.reversed().flatMap { i ->
            others[i].map { guess -> said.mapIndexed { k, w -> if (k == i) guess else w }.filter(String::isNotBlank).joinToString(" ") }
        }.filter { it != text() }.distinct().take(MAX_ALTERNATIVES)
    }

    /** [others]: the recognizer's next guesses for the same piece. */
    fun onPartial(raw: String, others: List<String> = emptyList()) {
        if (isFinished) return
        val words = raw.trim()
        if (words.isEmpty()) return
        // The recognizer marks the closed form of a piece with a leading space.
        val closed = raw.startsWith(" ")
        if (words != piece) {
            if (piece.isEmpty() && pieces.isNotEmpty() && !closed) pieceClosed = false
            piece = words
            otherPiece = emptyList()
        }
        if (closed) {
            pieceClosed = true
            otherPiece = others.map(String::trim).filter { it.isNotEmpty() && it != words }
        }
        noSpeechTimer?.cancel()
        noSpeechTimer = null
        val all = text()
        if (all != shown) {
            shown = all
            listener.onPartialText(all)
        }
        waitForEnd()
        lastVoice()
    }

    fun onPieceEnd() {
        if (isFinished) return
        pieceClosed = true
        waitForEnd()
    }

    private fun waitForEnd() {
        if (isFinished || ending || !hasText) return
        quietTimer?.cancel()
        quietTimer = if (pieceClosed) {
            scheduler.schedule(endWaitMs(text())) { finishWithText() }
        } else {
            scheduler.schedule(config.silenceMs) { requestEnd() }
        }
    }

    /** The recognizer is done with the whole sound. */
    fun onResult(raw: String?) {
        if (isFinished) return
        val words = raw?.trim().orEmpty()
        if (words.isNotEmpty() && piece.isBlank()) piece = words
        pieceClosed = true
        finishWithText()
    }

    fun fail(reason: FailureReason) = finish(SpeechOutcome.Failed(reason))

    fun nothingHeard() = finish(SpeechOutcome.NothingHeard)

    /** Words from the second, weaker recognizer: always asked back before anything is done. */
    fun onWeakText(raw: String?) {
        finish(TranscriptFilter.usableText(raw)?.let { SpeechOutcome.Heard(it, partialOnly = true) } ?: SpeechOutcome.NothingHeard)
    }

    val words: String get() = text()

    /** The other recognizers are sure of the whole sentence already. */
    fun settle(heard: SpeechOutcome.Heard) {
        if (open && !ending) finish(heard)
    }

    fun finishRequested() = requestEnd()

    fun cancelRequested() = finish(SpeechOutcome.Cancelled)

    private fun requestEnd() {
        if (isFinished || ending) return
        ending = true
        stopTimers()
        control.endOfSound()
        graceTimer = scheduler.schedule(config.finalResultGraceMs) { finishWithText() }
    }

    private fun finishWithText() {
        val usable = TranscriptFilter.usableText(text())
        finish(if (usable == null) SpeechOutcome.NothingHeard else SpeechOutcome.Heard(usable, partialOnly = !pieceClosed, alternatives = alternatives()))
    }

    private fun finish(outcome: SpeechOutcome) {
        if (isFinished) return
        isFinished = true
        stopTimers()
        graceTimer?.cancel()
        graceTimer = null
        control.close()
        listener.onOutcome(outcome)
    }

    private companion object {
        const val MAX_ALTERNATIVES = 6

        /** Quiet after a whole sentence; the loudness is reported every 300 ms while somebody talks. */
        const val EARLY_MS = 550L
        const val EARLY_ONLY_UP_TO = 250L
    }

    private fun stopTimers() {
        listOf(noSpeechTimer, quietTimer, maxTimer, early).forEach { it?.cancel() }
        noSpeechTimer = null
        quietTimer = null
        maxTimer = null
    }
}
