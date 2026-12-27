package tr.yasliasistan.app.listen

import tr.yasliasistan.core.dialog.EchoCheck
import tr.yasliasistan.core.dialog.VoiceCommand
import tr.yasliasistan.core.dialog.VoiceCommands
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.text.TurkishText
import tr.yasliasistan.speech.recognition.EngineAvailability
import tr.yasliasistan.speech.recognition.FailureReason
import tr.yasliasistan.speech.recognition.ListenConfig
import tr.yasliasistan.speech.recognition.SpeechEngine
import tr.yasliasistan.speech.recognition.SpeechListener
import tr.yasliasistan.speech.recognition.SpeechOutcome

/** What the dialog session needs from voice input (G-11). Main thread only. */
interface Microphone {
    /** Opens the microphone for one turn (after permission and offline-model checks). */
    fun startTurn()

    /** "I am done talking": ends a running turn early; false when no turn is running. */
    fun finishTurn(): Boolean

    /** Closes the microphone at once ("Dur", session over). */
    fun stop()

    /**
     * Barge-in (G-16, FG-14): listens while the assistant speaks a question, inside the running
     * session only. [spokenText] is what the assistant is saying (to tell its echo from the user).
     * False when not possible; then nothing happens and the dialog works as without barge-in.
     */
    fun startBargeInTurn(spokenText: () -> String): Boolean = false

    /**
     * G-17: listens only for fixed commands ("dur", "tekrar söyle", ...) while the assistant works or
     * says an information sentence, inside the running session only. A command comes back through
     * [VoiceInputUi.onHeard]; anything else (or silence) through [VoiceInputUi.onNothingHeard].
     * False when not possible; then only the "Dur" button works meanwhile.
     */
    fun startCommandTurn(spokenText: () -> String): Boolean = false

    /** A sentence of ours begins to sound: what is heard from now on may be its echo. */
    fun ourVoiceStarted() = Unit

    /** Closes a running [startCommandTurn] without an outcome (the assistant is about to speak). */
    fun stopCommandTurn() = Unit

    /**
     * G-26: listens once for the spoken answer to a "Sen yap" step question, after the question has
     * been said. The text comes back through [VoiceInputUi.onHeard], silence or any problem through
     * [VoiceInputUi.onNothingHeard]; never shows notices or setup screens. False when not possible
     * (then only the Evet/Hayır buttons answer).
     */
    fun startAnswerTurn(): Boolean = false

    /** Closes a running [startAnswerTurn] (the question was answered by a button or timed out). */
    fun stopAnswerTurn() = Unit
}

/**
 * Connects the dialog session to a [SpeechEngine] (G-07, G-11). The microphone opens only when the
 * dialog asks for it inside a bubble-started session (FG-02) and only after the permission and the
 * offline Turkish model are confirmed (NFG-16/17). G-12 can pass a Whisper engine instead of the
 * system one without changing this class. Main thread only.
 *
 * Barge-in (G-16): a turn opened by [startBargeInTurn] runs while the assistant speaks. Live text that
 * [EchoCheck] judges to be the user, or the engine's own user-voice signal, cuts the speech at once
 * ([VoiceInputUi.onUserInterrupted]); the turn then continues as the user's answer. If nobody spoke,
 * the next [startTurn] drops it and opens a fresh turn, so echo never mixes into the answer.
 * It never shows notices: when it fails, it stays off silently after [MAX_BARGE_IN_FAILURES] failures,
 * and the bubble tap and "Dur" still cut the speech.
 */
class VoiceInputCoordinator(
    private val engine: SpeechEngine,
    private val micPermissionGranted: () -> Boolean,
    private val ui: VoiceInputUi,
    /** Headphones: our own voice cannot reach the microphone, so any word is the user's. */
    private val headphones: () -> Boolean = { false },
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : Microphone {
    private var availability: EngineAvailability? = null
    private var waitingForCheck = false
    private var turnRunning = false

    // Outcomes of a dropped turn arrive with an old token and are ignored.
    private var turnToken = 0
    private var bargeIn: BargeInTurn? = null
    private var bargeInFailures = 0

    /** A turn that runs while the assistant speaks or works; [commandsOnly] for G-17 command turns. */
    private class BargeInTurn(
        var spokenText: () -> String,
        var commandsOnly: Boolean = false,
        val answerOnly: Boolean = false,
    ) {
        var interrupted = false

        /** Our sentence is over and the user was already talking: this turn is now an ordinary one. */
        var taken = false

        /** The user's words so far. */
        var words = ""

        /** Everything heard so far, our own voice too. */
        var raw = ""
        var openedAt: Long? = null

        /** When the first words of any kind were heard. */
        var wordsAt: Long? = null
    }

    /** Warm-up without the microphone, so the first tap starts listening at once (NFG-23). */
    fun prepare() {
        engine.checkAvailability { availability = it }
    }

    override fun startBargeInTurn(spokenText: () -> String): Boolean {
        val commands = bargeIn?.takeIf { turnRunning && it.commandsOnly && !it.taken }
        if (commands != null && commands.raw.isEmpty() && commands.openedAt != null) {
            // The microphone is open and nothing was said yet: it simply stays open for the answer.
            commands.commandsOnly = false
            commands.spokenText = spokenText
            commands.openedAt = clock()
            return true
        }
        if (bargeIn?.commandsOnly == true) dropBargeInTurn() // a question replaces the command turn
        if (turnRunning || waitingForCheck || bargeInFailures >= MAX_BARGE_IN_FAILURES) return false
        // Only when a normal turn would open at once: no checks, notices or setup screens here.
        if (!micPermissionGranted() || availability?.canListen != true) return false
        val turn = BargeInTurn(spokenText)
        bargeIn = turn
        openMicrophone(ALONGSIDE, turn)
        return true
    }

    override fun startCommandTurn(spokenText: () -> String): Boolean {
        if (turnRunning) return bargeIn?.commandsOnly == true // already listening for commands
        if (waitingForCheck || bargeInFailures >= MAX_BARGE_IN_FAILURES) return false
        if (!micPermissionGranted() || availability?.canListen != true) return false
        val turn = BargeInTurn(spokenText, commandsOnly = true)
        bargeIn = turn
        openMicrophone(ALONGSIDE, turn)
        return true
    }

    override fun ourVoiceStarted() {
        bargeIn?.let { if (it.openedAt != null && !it.taken) it.openedAt = clock() }
    }

    override fun stopCommandTurn() {
        if (bargeIn?.let { it.commandsOnly && !it.taken } == true) dropBargeInTurn()
    }

    override fun startAnswerTurn(): Boolean {
        if (bargeIn?.commandsOnly == true) dropBargeInTurn() // the step question replaces the command turn
        if (turnRunning) return bargeIn?.answerOnly == true
        if (waitingForCheck || bargeInFailures >= MAX_BARGE_IN_FAILURES) return false
        if (!micPermissionGranted() || availability?.canListen != true) return false
        val turn = BargeInTurn({ "" }, answerOnly = true)
        bargeIn = turn
        openMicrophone(ListenConfig(), turn)
        return true
    }

    override fun stopAnswerTurn() {
        if (bargeIn?.answerOnly == true) dropBargeInTurn()
    }

    override fun startTurn() {
        bargeIn?.let {
            when {
                it.interrupted || it.taken -> Unit
                // The user began before our sentence ended: their first words are not thrown away.
                it.words.isNotEmpty() && (isUser(it.words, it) || surely(it.words, it)) -> {
                    SafeLog.event(TAG, "the user is already talking; the turn goes on")
                    it.taken = true
                    ui.showMic(MicIndicator.OPEN)
                    ui.onPartialHeard(it.words)
                    engine.speechOver()
                }
                // An answer that begins with our last syllable must not fall between two turns.
                mayGoOn(it) && engine.speechOver() -> {
                    it.taken = true
                    ui.showMic(MicIndicator.OPEN)
                    if (it.raw.isNotEmpty()) ui.onPartialHeard(it.raw)
                }
                else -> dropBargeInTurn()
            }
        }
        when {
            turnRunning || waitingForCheck -> Unit
            !micPermissionGranted() -> needsSetup(VoiceNotice.NEEDS_MIC_PERMISSION)
            availability?.canListen == true -> openMicrophone()
            else -> recheckThenStart()
        }
    }

    /**
     * The turn may simply go on after our sentence. Not when our own voice was heard in it, and not after a
     * sentence with "evet" in it: its late echo must never be the yes (NFG-07); a fresh turn cannot hear it.
     */
    private fun mayGoOn(turn: BargeInTurn): Boolean = when {
        turn.answerOnly || turn.openedAt == null -> false
        headphones() -> true
        TurkishText.tokens(turn.spokenText()).any { it.startsWith("evet") } -> false
        else -> turn.raw.isEmpty() || noEcho(turn)
    }

    /** Our voice was in the air for a while before the first words came: they are the user's. */
    private fun noEcho(turn: BargeInTurn): Boolean {
        val opened = turn.openedAt ?: return false
        return (turn.wordsAt ?: return false) - opened >= NO_ECHO_AFTER_MS
    }

    /** The user's part of [text]; null = only our own voice. */
    private fun userPart(text: String, turn: BargeInTurn): String? = when {
        !turn.taken -> EchoCheck.userPart(text, turn.spokenText())
        headphones() -> text
        // One or two words of our question are an answer ("mesaj", "Ozan Site"), a whole piece of it is not.
        noEcho(turn) && TurkishText.tokens(text).size <= 2 -> text
        else -> EchoCheck.userPart(text, turn.spokenText())
    }

    override fun finishTurn(): Boolean {
        if (!turnRunning || bargeIn?.let { !it.interrupted && !it.taken } == true) return false
        engine.finishListening()
        return true
    }

    /** "Dur": closes the microphone at once, whatever the state. */
    override fun stop() {
        waitingForCheck = false
        if (turnRunning) engine.cancel() else ui.showMic(MicIndicator.CLOSED)
    }

    fun release() {
        waitingForCheck = false
        engine.release()
        turnRunning = false
        bargeIn = null
    }

    /** Nobody talked over the assistant: drop that turn (its audio held only echo). */
    private fun dropBargeInTurn() {
        bargeIn = null
        turnRunning = false
        turnToken++
        engine.cancel()
        ui.showMic(MicIndicator.CLOSED)
    }

    private fun recheckThenStart() {
        waitingForCheck = true
        ui.showMic(MicIndicator.OPENING)
        engine.checkAvailability { result ->
            availability = result
            if (!waitingForCheck) return@checkAvailability // "Dur" was pressed meanwhile
            waitingForCheck = false
            if (result.canListen) {
                openMicrophone()
            } else {
                ui.showMic(MicIndicator.CLOSED)
                needsSetup(noticeFor(result))
            }
        }
    }

    private fun openMicrophone(config: ListenConfig = ListenConfig(), barge: BargeInTurn? = null) {
        turnRunning = true
        val token = ++turnToken
        ui.showMic(MicIndicator.OPENING)
        engine.startListening(
            object : SpeechListener {
                private fun current() = token == turnToken

                override fun onListening() {
                    if (!current()) return
                    bargeInFailures = 0
                    barge?.openedAt = clock()
                    ui.showMic(MicIndicator.OPEN)
                }

                // Only the moment is passed on (end-of-speech timing for metrics), never the text.
                override fun onPartialText(text: String) {
                    if (!current()) return
                    if (barge != null && barge.answerOnly) return // the answer is judged only when complete
                    if (barge != null) {
                        barge.raw = text
                        if (barge.wordsAt == null) barge.wordsAt = clock()
                        barge.words = userPart(text, barge).orEmpty()
                    }
                    if (barge?.taken == true) {
                        if (barge.words.isNotEmpty()) ui.onPartialHeard(barge.words)
                        return
                    }
                    if (barge != null && barge.commandsOnly) {
                        stopAtOnce(barge, text)
                        return
                    }
                    if (barge != null && !barge.interrupted &&
                        isUser(text, barge)
                    ) {
                        interrupt(barge)
                    }
                    if (barge == null || barge.interrupted) ui.onPartialHeard(text)
                }

                override fun onUserVoice() {
                    // In a command turn only a recognized command counts, not any voice.
                    if (current() && barge != null && !barge.commandsOnly && !barge.answerOnly && !barge.taken && !barge.interrupted) interrupt(barge)
                }

                override fun onOutcome(outcome: SpeechOutcome) {
                    if (!current()) return
                    turnRunning = false
                    bargeIn = null
                    ui.showMic(MicIndicator.CLOSED)
                    when {
                        barge == null -> handle(outcome)
                        barge.taken -> handleTaken(barge, outcome)
                        barge.answerOnly -> handleAnswerTurn(outcome)
                        barge.commandsOnly -> handleCommandTurn(barge, outcome)
                        else -> handleBargeIn(barge, outcome)
                    }
                }
            },
            config,
        )
    }

    /** On the loudspeaker a misheard piece of our own voice must not count: only clear words do. */
    private fun isUser(text: String, turn: BargeInTurn): Boolean {
        val spoken = turn.spokenText()
        return EchoCheck.isSurelyUser(text, spoken) ||
            ((headphones() || spoken.isBlank()) && EchoCheck.classify(text, spoken) == EchoCheck.Verdict.USER)
    }

    /** The recognizer's other guesses go ahead of the text they belong to; our own voice is taken out of them too. */
    private fun offerGuesses(outcome: SpeechOutcome.Heard, turn: BargeInTurn?) {
        if (turn == null) return ui.onOtherGuesses(outcome.alternatives)
        // Words of our own sentence may be the user's too ("akşam 8 için kuruldu" ... "akşam 8 alarmını kapat"):
        // the whole sentence as it was heard is tried first, then the other guesses.
        val part = userPart(outcome.text, turn)
        val whole = listOfNotNull(outcome.text.takeIf { part != null && part != it })
        ui.onOtherGuesses(whole + outcome.alternatives.mapNotNull { EchoCheck.userPart(it, turn.spokenText()) })
    }

    /** Two or more words that are not in our own sentence, or nothing of ours was in the air. */
    private fun surely(text: String, turn: BargeInTurn): Boolean {
        val spoken = turn.spokenText()
        val words = TurkishText.tokens(text)
        if (words.size < 2) return false
        if (spoken.isBlank() || headphones()) return true
        val own = TurkishText.tokens(spoken)
        // On the loudspeaker our own words come back misheard ("ayalar" for "ayarlar"): a like beginning is enough to doubt.
        return words.count { w -> own.none { EchoCheck.sameWord(w, it) || (w.length >= 5 && it.length >= 5 && w.take(2) == it.take(2)) } } >= 2
    }

    private fun handleTaken(turn: BargeInTurn, outcome: SpeechOutcome) {
        if (outcome !is SpeechOutcome.Heard) return handle(outcome)
        offerGuesses(outcome, turn)
        val words = userPart(outcome.text, turn)
        if (words != null) ui.onHeard(words, outcome.partialOnly) else openMicrophone() // the user has not spoken yet
    }

    private fun interrupt(turn: BargeInTurn) {
        turn.interrupted = true
        SafeLog.event(TAG, "barge-in: user talked over the assistant")
        ui.onUserInterrupted()
    }

    /** "Dur" must act at once (FG-23): a live text that is "dur" ends the command turn now. */
    private fun stopAtOnce(turn: BargeInTurn, partial: String) {
        val spoken = turn.spokenText()
        val leftovers = spoken.isNotBlank() && EchoCheck.endsWithStop(partial, spoken)
        // The word itself, not just "dur": "iptal" right after an alarm was set means the alarm.
        val userText = if (leftovers) TurkishText.tokens(partial).last() else EchoCheck.userPart(partial, spoken) ?: return
        if (VoiceCommands.match(userText) != VoiceCommand.STOP) return
        SafeLog.event(TAG, "command turn: stop heard")
        turn.interrupted = true
        dropBargeInTurn()
        ui.onHeard(userText, partialOnly = true)
    }

    /** Outcome of a command turn: only a fixed command reaches the dialog; silent on every problem. */
    private fun handleCommandTurn(turn: BargeInTurn, outcome: SpeechOutcome) {
        when (outcome) {
            is SpeechOutcome.Heard -> {
                val userText = EchoCheck.userPart(outcome.text, turn.spokenText())
                offerGuesses(outcome, turn)
                if (userText != null && VoiceCommands.match(userText) != null) {
                    SafeLog.event(TAG, "command turn: command heard")
                    ui.onHeard(userText, outcome.partialOnly)
                } else if (userText != null && !outcome.partialOnly) {
                    ui.onOtherWords(userText, sure = surely(userText, turn)) // B4: maybe a new command; the session decides
                } else {
                    ui.onNothingHeard() // not a command (or own voice): the dialog listens again
                }
            }
            SpeechOutcome.NothingHeard -> ui.onNothingHeard()
            SpeechOutcome.Cancelled -> Unit
            is SpeechOutcome.Failed -> {
                bargeInFailures++
                if (outcome.reason == FailureReason.LANGUAGE_UNAVAILABLE || outcome.reason == FailureReason.ENGINE_UNAVAILABLE) {
                    availability = null
                }
                SafeLog.event(TAG, "command turn failed: ${outcome.reason} (count $bargeInFailures)", SafeLog.Level.WARN)
            }
        }
    }

    /** Outcome of a step-answer turn (G-26): the text goes to the question; silent on every problem. */
    private fun handleAnswerTurn(outcome: SpeechOutcome) {
        when (outcome) {
            is SpeechOutcome.Heard -> ui.onHeard(outcome.text, outcome.partialOnly)
            SpeechOutcome.NothingHeard -> ui.onNothingHeard()
            SpeechOutcome.Cancelled -> Unit
            is SpeechOutcome.Failed -> {
                bargeInFailures++
                if (outcome.reason == FailureReason.LANGUAGE_UNAVAILABLE || outcome.reason == FailureReason.ENGINE_UNAVAILABLE) {
                    availability = null
                }
                SafeLog.event(TAG, "answer turn failed: ${outcome.reason} (count $bargeInFailures)", SafeLog.Level.WARN)
                ui.onNothingHeard()
            }
        }
    }

    /** Outcome of a turn that ran while the assistant spoke; silent on every problem. */
    private fun handleBargeIn(turn: BargeInTurn, outcome: SpeechOutcome) {
        when (outcome) {
            is SpeechOutcome.Heard -> {
                // A short answer after our question was well under way is the user's, whatever its words.
                val userText = EchoCheck.userPart(outcome.text, turn.spokenText()) ?: outcome.text.takeIf { noEcho(turn) && TurkishText.tokens(it).size <= 2 }
                if (userText == null) {
                    SafeLog.event(TAG, "barge-in: own voice ignored")
                    if (turn.interrupted) ui.onNothingHeard()
                    return
                }
                if (!turn.interrupted) interrupt(turn)
                offerGuesses(outcome, turn)
                ui.onHeard(userText, outcome.partialOnly)
            }
            SpeechOutcome.NothingHeard -> if (turn.interrupted) ui.onNothingHeard()
            SpeechOutcome.Cancelled -> Unit
            is SpeechOutcome.Failed -> {
                bargeInFailures++
                if (outcome.reason == FailureReason.LANGUAGE_UNAVAILABLE || outcome.reason == FailureReason.ENGINE_UNAVAILABLE) {
                    availability = null
                }
                SafeLog.event(TAG, "barge-in failed: ${outcome.reason} (count $bargeInFailures)", SafeLog.Level.WARN)
                if (turn.interrupted) ui.onNothingHeard() // the dialog listens again normally
            }
        }
    }

    private fun handle(outcome: SpeechOutcome) {
        when (outcome) {
            is SpeechOutcome.Heard -> {
                offerGuesses(outcome, null)
                ui.onHeard(outcome.text, outcome.partialOnly)
            }
            SpeechOutcome.NothingHeard -> ui.onNothingHeard()
            SpeechOutcome.Cancelled -> Unit
            is SpeechOutcome.Failed -> {
                val notice = noticeForFailure(outcome.reason)
                when (outcome.reason) {
                    FailureReason.LANGUAGE_UNAVAILABLE, FailureReason.ENGINE_UNAVAILABLE -> {
                        availability = null // check again before the next turn
                        needsSetup(notice)
                    }
                    FailureReason.MIC_PERMISSION_MISSING -> needsSetup(notice)
                    FailureReason.BUSY, FailureReason.AUDIO, FailureReason.OTHER -> ui.showNotice(notice)
                }
            }
        }
    }

    private fun needsSetup(notice: VoiceNotice) {
        ui.showNotice(notice)
        ui.openVoiceSetup()
    }

    companion object {
        /** Consecutive barge-in failures after which it stays off until an ordinary turn works again; taps still work. */
        const val MAX_BARGE_IN_FAILURES = 2

        /** While we talk or work the user may be silent for long; the turn is not opened again and again. */
        private val ALONGSIDE = ListenConfig(duringSpeech = true, noSpeechMs = 30_000L)

        /** Our voice was in the air this long and nothing of it was recognized. */
        private const val NO_ECHO_AFTER_MS = 1_500L
        private const val TAG = "VoiceInput"

        fun noticeFor(availability: EngineAvailability): VoiceNotice = when (availability) {
            EngineAvailability.LANGUAGE_NOT_INSTALLED -> VoiceNotice.LANGUAGE_PACK_MISSING
            EngineAvailability.LANGUAGE_DOWNLOADING -> VoiceNotice.LANGUAGE_DOWNLOADING
            EngineAvailability.AVAILABLE, EngineAvailability.UNKNOWN -> VoiceNotice.FAILED
            EngineAvailability.ANDROID_TOO_OLD,
            EngineAvailability.NO_ON_DEVICE_RECOGNIZER,
            EngineAvailability.LANGUAGE_NOT_SUPPORTED -> VoiceNotice.OFFLINE_NOT_SUPPORTED
        }

        fun noticeForFailure(reason: FailureReason): VoiceNotice = when (reason) {
            FailureReason.MIC_PERMISSION_MISSING -> VoiceNotice.NEEDS_MIC_PERMISSION
            FailureReason.LANGUAGE_UNAVAILABLE -> VoiceNotice.LANGUAGE_PACK_MISSING
            FailureReason.ENGINE_UNAVAILABLE -> VoiceNotice.OFFLINE_NOT_SUPPORTED
            FailureReason.BUSY -> VoiceNotice.MIC_BUSY
            FailureReason.AUDIO -> VoiceNotice.MIC_BLOCKED
            FailureReason.OTHER -> VoiceNotice.FAILED
        }
    }
}

/** Results of voice input; the dialog session implements these (G-11). */
interface VoiceInputUi {
    fun showMic(state: MicIndicator)

    /** A partial result arrived; carries no text on purpose (G-18 timing only). */
    fun onPartialHeard(text: String) = Unit

    /**
     * Usable command text; may contain personal data, never log it outside SafeLog.content.
     * [partialOnly]: no final result, only the recognizer's last partial text (NFG-18).
     */
    fun onHeard(text: String, partialOnly: Boolean = false)

    /** Other guesses of the recognizer for the text the next [onHeard] or [onOtherWords] brings; same privacy rule. */
    fun onOtherGuesses(texts: List<String>) = Unit

    /** Silence or noise: no command (NFG-18). */
    fun onNothingHeard()

    /** B4: words that are no fixed command, heard while a job runs. [sure]: clearly the user's, no piece of our own voice. */
    fun onOtherWords(text: String, sure: Boolean) = onNothingHeard()

    /** G-16: the user talked while the assistant spoke; cut the speech now (FG-14). */
    fun onUserInterrupted() = Unit

    /** Listening is not possible; the user must hear and see why. */
    fun showNotice(notice: VoiceNotice)

    /** Opens the screen that explains and fixes permission / language pack problems. */
    fun openVoiceSetup()
}

enum class MicIndicator { OPENING, OPEN, CLOSED }

/** Short user messages; texts in strings.xml (voice_notice_*). */
enum class VoiceNotice {
    NEEDS_MIC_PERMISSION,
    LANGUAGE_PACK_MISSING,
    LANGUAGE_DOWNLOADING,
    OFFLINE_NOT_SUPPORTED,
    NOTHING_HEARD,
    MIC_BUSY,
    MIC_BLOCKED,
    FAILED,
}
