package tr.yasliasistan.core.dialog

import tr.yasliasistan.core.Defaults
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.WakePhrase
import tr.yasliasistan.core.dialog.ConfirmationParser.Answer

/** Wait lengths used by the machine; defaults come from [Defaults]. */
data class DialogTimings(
    val confirmTimeoutMs: Long = Defaults.CONFIRM_TIMEOUT_MS,
    val progressAfterMs: Long = Defaults.PROGRESS_NOTICE_AFTER_MS,
    val progressRepeatMs: Long = Defaults.PROGRESS_REPEAT_MS,
    /** B4: wait for the next command after an answer; 0 = off. */
    val followUpMs: Long = 0,
    val followUpSpeakingMs: Long = Defaults.FOLLOW_UP_SPEAKING_MS,
    /** A job done at once is not announced first; only one still running after this time is. 0 = always said. */
    val announceAfterMs: Long = 0,
)

/**
 * Dialog state machine (PLAN G-09; FG-07, FG-11, FG-16, FG-17, NFG-05, NFG-07, TK-16).
 *
 * Pure and single-threaded: [handle] maps one event to a list of effects. Time is not read here;
 * timers are requested as effects and come back as [DialogEvent.TimerFired] with a token, so tests can
 * drive time explicitly. Use [DialogSession] for scheduling and thread safety.
 *
 * Guarantees: an action is executed only after an explicit "yes" to the readback question, except
 * a certain Low-risk action the decision engine reports with [DialogEvent.Proceeding] (FG-71: tell and do);
 * silence until the confirmation timeout means "no" (paused while the typing screen is open);
 * a partial-only transcript never acts or confirms without a question (NFG-18); Stop returns to Idle from every state;
 * results, speech completions and timers that belong to an older step are ignored.
 */
class DialogMachine(private val timings: DialogTimings = DialogTimings()) {

    var state: DialogState = DialogState.Idle
        private set

    private var lastId = 0
    private var activeTimer = 0

    // The typing screen is open: typing is not silence, so no confirmation timeout runs (UD-1 Ö-4).
    private var typing = false

    // G-17 memory of this session, for "tekrar söyle" / "baştan anlat" / "neden".
    private var lastQuestion: Utterance? = null
    private var lastQuestionRequest = 0
    private var lastInfo: Utterance? = null

    /** What the running job is, said only if it takes a while. */
    private var announcement: Utterance? = null
    private var explainToken = 0

    /** The yes/no question whose answer is being understood ([DialogEffect.Decide.question]). */
    private var confirming: Confirming? = null
    private class Confirming(val requestId: Int, val unclearAnswers: Int, val lowRisk: Boolean, val fallback: Answer)

    /** Said after a "yes" when the job takes a while. */
    private var afterYes: Utterance? = null

    /** Said during the running job, to be done right after it. */
    private var next: String? = null

    /** The next command came in the same sentence as this one, so this one's result is told at the end. */
    private var sameBreath = false

    /** Results of the first jobs of a sentence, waiting for the last one's. */
    private var toTell: String? = null

    /** The command came while waiting for more, not from a call: silence is a fitting answer to words not meant for us. */
    private var fromFollowUp = false

    /** The last words heard were not for us. */
    private var ignored = false

    // B4: only a session spoken from its start continues listening; "tekrar söyle" then says the answer again.
    private var spoken = false
    private var lastClosing: Utterance? = null

    fun handle(event: DialogEvent): List<DialogEffect> {
        val out = mutableListOf<DialogEffect>()
        val before = state
        when (event) {
            DialogEvent.StopPressed -> stop(out)
            DialogEvent.BubbleTapped -> onTap(out)
            DialogEvent.TypingStarted -> onTypingStarted(out)
            is DialogEvent.TimerFired -> if (event.token != 0 && event.token == activeTimer) onTimer(out)
            is DialogEvent.TextEntered -> onTyped(if (event.command) DialogEvent.NewCommand(event.text) else DialogEvent.Heard(event.text), out)
            is DialogEvent.CannotListen -> onCannotListen(event.reason, out)
            is DialogEvent.HandledOnDevice -> onCannotListen(event.sentence, out)
            DialogEvent.UserInterrupted -> onUserInterrupted(out)
            is DialogEvent.Explained -> onExplained(event, out)
            else -> onInput(event, out)
        }
        if (state::class != before::class) {
            SafeLog.event(TAG, "${before::class.simpleName} -> ${state::class.simpleName}")
        }
        return out
    }

    private fun onTap(out: MutableList<DialogEffect>) {
        when (state) {
            DialogState.Idle -> startListening(out)
            is DialogState.Done -> {
                out += DialogEffect.CancelSpeech
                startListening(out)
            }
            else -> Unit // A tap during an active session changes nothing; "Dur" is the way out.
        }
    }

    private fun onTypingStarted(out: MutableList<DialogEffect>) {
        if (!state.sessionOpen) return
        typing = true
        if (state is DialogState.AwaitingConfirmation || state == DialogState.FollowUp) cancelTimer(out)
    }

    /** FG-04: typed text is a command (or an answer) without the microphone. */
    private fun onTyped(said: DialogEvent, out: MutableList<DialogEffect>) {
        typing = false
        spoken = false
        when (state) {
            DialogState.Idle, is DialogState.Done -> {
                if (state is DialogState.Done) out += DialogEffect.CancelSpeech
                out += DialogEffect.SessionStarted
                forgetSession()
                state = DialogState.Listening
                onInput(said, out)
            }
            else -> onInput(said, out)
        }
    }

    private fun onCannotListen(reason: String, out: MutableList<DialogEffect>) {
        if (state == DialogState.FollowUp) return endSilently(out)
        if (state != DialogState.Listening && state !is DialogState.AwaitingConfirmation) return
        out += DialogEffect.StopListening
        finish(out, Utterance.Text(reason)) // no action: the safe side (NFG-07)
    }

    /** "Liva" inside an open session is only a call: what follows it counts. */
    private fun onInput(event: DialogEvent, out: MutableList<DialogEffect>) {
        val rest = when (event) {
            is DialogEvent.Heard -> WakePhrase.after(event.text)
            is DialogEvent.NewCommand -> WakePhrase.after(event.text)
            else -> null
        }
        when {
            rest == null -> onWords(event, out)
            rest.isBlank() -> onCalled(out)
            event is DialogEvent.Heard -> onWords(event.copy(text = rest), out)
            else -> onWords(DialogEvent.NewCommand(rest), out)
        }
    }

    /** Called again and nothing else said: go on listening, or ask the open question again. */
    private fun onCalled(out: MutableList<DialogEffect>) {
        when (val s = state) {
            DialogState.Idle -> Unit
            DialogState.Listening -> out += DialogEffect.StartListening
            DialogState.FollowUp -> {
                out += DialogEffect.StartListening
                scheduleTimer(out, timings.followUpMs)
            }
            is DialogState.Done -> if (s.followUp) {
                out += DialogEffect.CancelSpeech
                out += DialogEffect.StopListening
                startFollowUp(out)
            }
            is DialogState.Processing, is DialogState.Working -> listenForCommands(out)
            is DialogState.Replying, is DialogState.ReadingBack, is DialogState.AwaitingConfirmation -> sayAgain(out, restart = false)
        }
    }

    private fun onWords(event: DialogEvent, out: MutableList<DialogEffect>) {
        // G-17: fixed commands come first, in every session state, on the device (no rules, no cloud).
        if (event is DialogEvent.Heard && state.sessionOpen) {
            val command = VoiceCommands.match(event.text)
            if (command != null && onVoiceCommand(command, out)) return
        }
        // "Yazıyı büyüt... dur": the user took the command back in the same breath.
        if (event is DialogEvent.Heard && VoiceCommands.takenBack(event.text) &&
            (state == DialogState.FollowUp || (state == DialogState.Listening && lastQuestion == null))
        ) {
            return stop(out)
        }
        when (val s = state) {
            DialogState.Idle -> Unit
            DialogState.Listening -> onListening(event, out)
            is DialogState.Processing -> onProcessing(s, event, out)
            is DialogState.Replying -> onReplying(s, event, out)
            is DialogState.ReadingBack -> onReadingBack(s, event, out)
            is DialogState.AwaitingConfirmation -> onAwaiting(s, event, out)
            is DialogState.Working -> onWorking(s, event, out)
            is DialogState.Done -> onDone(s, event, out)
            DialogState.FollowUp -> onFollowUp(event, out)
        }
    }

    /** The last sentence is being said; the user may already stop it or go on with the next command. */
    private fun onDone(s: DialogState.Done, event: DialogEvent, out: MutableList<DialogEffect>) {
        when {
            event is DialogEvent.SpeechFinished && event.utteranceId == s.utteranceId ->
                if (s.followUp) startFollowUp(out) else state = DialogState.Idle
            !s.followUp && event !is DialogEvent.NewCommand -> Unit
            event is DialogEvent.Heard && VoiceCommands.match(event.text) == VoiceCommand.STOP -> {
                // "Dur": quiet at once, and no "Durdum" on top of it.
                out += DialogEffect.CancelSpeech
                endSilently(out)
            }
            event is DialogEvent.NewCommand -> {
                out += DialogEffect.CancelSpeech
                out += DialogEffect.SessionStarted
                fromFollowUp = s.followUp
                onCommand(event.text, out)
            }
            event is DialogEvent.Heard || event == DialogEvent.ListenFailed -> listenForCommands(out)
        }
    }

    /** B4: the answer was said; the microphone opens again for the next command. */
    private fun startFollowUp(out: MutableList<DialogEffect>) {
        out += DialogEffect.SessionStarted
        out += DialogEffect.StartListening
        state = DialogState.FollowUp
        scheduleTimer(out, timings.followUpMs)
    }

    private fun onFollowUp(event: DialogEvent, out: MutableList<DialogEffect>) {
        when (event) {
            is DialogEvent.Heard -> when {
                VoiceCommands.isFarewell(event.text) -> stop(out, Phrase.CLOSING)
                // Half-heard words after the job are no command: keep waiting.
                event.partialOnly || event.text.isBlank() -> out += DialogEffect.StartListening
                else -> {
                    cancelTimer(out)
                    fromFollowUp = true
                    onCommand(event.text, out)
                }
            }
            is DialogEvent.NewCommand -> {
                cancelTimer(out)
                onCommand(event.text, out)
            }
            // The recognizer's own silence limit is shorter; the timer decides.
            DialogEvent.ListenFailed -> out += DialogEffect.StartListening
            DialogEvent.UserSpeaking -> scheduleTimer(out, timings.followUpSpeakingMs)
            else -> Unit
        }
    }

    /** Nothing more was wanted: the session closes without a word. */
    private fun endSilently(out: MutableList<DialogEffect>) {
        cancelTimer(out)
        forgetSession()
        out += DialogEffect.StopListening
        out += DialogEffect.SessionEnded
        state = DialogState.Idle
    }

    private fun onListening(event: DialogEvent, out: MutableList<DialogEffect>) {
        when (event) {
            is DialogEvent.Heard ->
                if (!event.partialOnly && (VoiceCommands.closesAnyway(event.text) || (lastQuestion == null && VoiceCommands.isGoodbye(event.text)))) stop(out, Phrase.CLOSING) else onCommand(event.text, out, event.partialOnly)
            // Known to be a command, although alone it would be a word for the assistant ("durdur" while a song plays).
            is DialogEvent.NewCommand -> onCommand(event.text, out)
            DialogEvent.ListenFailed -> finish(out, Utterance.Template(Phrase.NOT_HEARD))
            else -> Unit
        }
    }

    private fun onCommand(text: String, out: MutableList<DialogEffect>, partialOnly: Boolean = false) {
        out += DialogEffect.StopListening
        if (text.isBlank()) {
            finish(out, Utterance.Template(Phrase.NOT_HEARD))
            return
        }
        confirming = null
        next = null
        sameBreath = false
        val id = nextId()
        out += DialogEffect.Decide(id, text, partialOnly)
        state = DialogState.Processing(id)
        lastInfo = null
        announcement = null
        scheduleTimer(out, timings.progressAfterMs)
        listenForCommands(out)
    }

    private fun onProcessing(s: DialogState.Processing, event: DialogEvent, out: MutableList<DialogEffect>) {
        when {
            event is DialogEvent.Understood && event.requestId == s.requestId -> {
                cancelTimer(out)
                confirming = null
                more(event.more)
                afterYes = event.announcement?.takeIf { timings.announceAfterMs > 0 }?.let(Utterance::Text)
                readBack(out, s.requestId, Utterance.Text(event.readback), unclearAnswers = 0, lowRisk = event.lowRisk)
            }
            event is DialogEvent.AnswerRead && event.requestId == s.requestId -> {
                cancelTimer(out)
                val asked = confirming ?: return finish(out, Utterance.Template(Phrase.FAILED), followUp = true)
                confirming = null
                when {
                    event.yes == true -> startWork(out, asked.requestId)
                    event.yes == false || asked.fallback == Answer.NO || asked.unclearAnswers > 0 -> finish(out, Utterance.Template(Phrase.CANCELLED), followUp = true)
                    else -> readBack(out, asked.requestId, Utterance.Template(Phrase.CONFIRM_AGAIN), unclearAnswers = 1, lowRisk = asked.lowRisk)
                }
            }
            event is DialogEvent.NotForMe && event.requestId == s.requestId -> {
                cancelTimer(out)
                if (fromFollowUp && spoken && timings.followUpMs > 0) {
                    // Once more, then it is quiet: a whole song must not keep the microphone open.
                    if (ignored) return endSilently(out)
                    ignored = true
                    startFollowUp(out)
                } else {
                    finish(out, Utterance.Text(event.otherwise), followUp = true)
                }
            }
            event is DialogEvent.Proceeding && event.requestId == s.requestId -> {
                cancelTimer(out)
                more(event.more)
                val line = Utterance.Text(event.announcement)
                if (timings.announceAfterMs <= 0) speakInfo(out, line) else announcement = line
                startWork(out, s.requestId)
            }
            // Still thinking: the user corrected themselves; the new words count.
            event is DialogEvent.NewCommand -> {
                toTell = null
                cancelTimer(out)
                out += DialogEffect.CancelSpeech
                out += DialogEffect.CancelWork(s.requestId)
                onCommand(event.text, out)
            }
            event is DialogEvent.Heard || event == DialogEvent.ListenFailed -> listenForCommands(out)
            event is DialogEvent.Replied && event.requestId == s.requestId -> {
                cancelTimer(out)
                val reply = Utterance.Text(event.text)
                if (event.expectsAnswer) {
                    lastQuestionRequest = s.requestId
                    state = DialogState.Replying(s.requestId, speakQuestion(out, reply, first = told()))
                } else {
                    finish(out, reply, followUp = event.followUp)
                }
            }
        }
    }

    private fun onReplying(s: DialogState.Replying, event: DialogEvent, out: MutableList<DialogEffect>) {
        when {
            event is DialogEvent.SpeechFinished && event.utteranceId == s.utteranceId -> {
                out += DialogEffect.StartListening
                state = DialogState.Listening
            }
            event is DialogEvent.Heard -> { // Answer while the question is still being spoken.
                out += DialogEffect.CancelSpeech
                onCommand(event.text, out, event.partialOnly)
            }
        }
    }

    private fun onReadingBack(s: DialogState.ReadingBack, event: DialogEvent, out: MutableList<DialogEffect>) {
        when {
            event is DialogEvent.SpeechFinished && event.utteranceId == s.utteranceId -> {
                state = DialogState.AwaitingConfirmation(s.requestId, s.unclearAnswers, s.lowRisk)
                if (!typing) { // While typing, the answer comes as text and no timeout runs (Ö-4).
                    out += DialogEffect.StartListening
                    scheduleTimer(out, timings.confirmTimeoutMs)
                }
            }
            event is DialogEvent.Heard || event is DialogEvent.ConfirmTapped -> { // Answer during the readback.
                out += DialogEffect.CancelSpeech
                answer(out, s.requestId, s.unclearAnswers, s.lowRisk, event)
            }
        }
    }

    private fun onAwaiting(s: DialogState.AwaitingConfirmation, event: DialogEvent, out: MutableList<DialogEffect>) {
        when (event) {
            is DialogEvent.Heard, is DialogEvent.ConfirmTapped -> answer(out, s.requestId, s.unclearAnswers, s.lowRisk, event)
            // The recognizer ended on its own silence limit; keep listening until the confirm timeout.
            DialogEvent.ListenFailed -> out += DialogEffect.StartListening
            else -> Unit
        }
    }

    private fun answer(
        out: MutableList<DialogEffect>,
        requestId: Int,
        unclearAnswers: Int,
        lowRisk: Boolean,
        event: DialogEvent,
    ) {
        val result = when (event) {
            is DialogEvent.ConfirmTapped -> if (event.yes) Answer.YES else Answer.NO
            is DialogEvent.Heard -> spokenAnswer(event)
            else -> return
        }
        out += DialogEffect.StopListening
        cancelTimer(out)
        explainToken = 0
        val words = (event as? DialogEvent.Heard)?.takeUnless { it.partialOnly || it.text.isBlank() }?.text
        val question = (lastQuestion as? Utterance.Text)?.text
        when {
            result == Answer.YES -> startWork(out, requestId)
            // Neither yes nor no, or a "no" with a new wish after it: the words themselves are looked at first.
            words != null && question != null && (result == Answer.UNCLEAR || ConfirmationParser.insteadOf(words) != null) -> {
                val id = nextId()
                confirming = Confirming(requestId, unclearAnswers, lowRisk, result)
                out += DialogEffect.Decide(id, words, question = question)
                state = DialogState.Processing(id)
                scheduleTimer(out, timings.progressAfterMs)
                listenForCommands(out)
            }
            result == Answer.UNCLEAR && unclearAnswers == 0 ->
                readBack(out, requestId, Utterance.Template(Phrase.CONFIRM_AGAIN), unclearAnswers = 1, lowRisk = lowRisk)
            // "No", or a second unclear answer: do nothing (NFG-07, the safe side).
            else -> finish(out, Utterance.Template(Phrase.CANCELLED), followUp = true)
        }
    }

    /**
     * A spoken yes counts only from a final transcript (NFG-18; UD-1 Ö-1). Every natural assent is one
     * ("olur", "tamam", the question's own verb: "Açayım mı?" "aç"; user's decision, 27.12.2026).
     */
    private fun spokenAnswer(heard: DialogEvent.Heard): Answer =
        when (val parsed = ConfirmationParser.parse(heard.text, (lastQuestion as? Utterance.Text)?.text)) {
            Answer.NO, Answer.UNCLEAR -> parsed
            Answer.YES, Answer.SOFT_YES -> if (heard.partialOnly) Answer.UNCLEAR else Answer.YES
        }

    private fun startWork(out: MutableList<DialogEffect>, requestId: Int) {
        out += DialogEffect.Execute(requestId)
        ignored = false
        if (announcement == null) announcement = afterYes
        afterYes = null
        state = DialogState.Working(requestId)
        scheduleTimer(out, if (announcement != null) timings.announceAfterMs else timings.progressAfterMs)
        listenForCommands(out)
    }

    private fun onWorking(s: DialogState.Working, event: DialogEvent, out: MutableList<DialogEffect>) {
        when {
            // The user already said what comes next: no sentence in between.
            (event is DialogEvent.ExecutionSucceeded && event.requestId == s.requestId) && next != null -> {
                val text = next.orEmpty()
                cancelTimer(out)
                out += DialogEffect.CancelSpeech
                tell((event as DialogEvent.ExecutionSucceeded).doneText.takeIf { sameBreath })
                onCommand(text, out)
            }
            // The first of two jobs did not work out: the other one was asked for all the same.
            event is DialogEvent.ExecutionFailed && event.requestId == s.requestId && sameBreath && event.reasonText != null && next != null -> {
                val text = next.orEmpty()
                cancelTimer(out)
                out += DialogEffect.CancelSpeech
                tell(event.reasonText)
                onCommand(text, out)
            }
            event is DialogEvent.NextCommand -> {
                next = event.text
                sameBreath = false
                listenForCommands(out)
            }
            event is DialogEvent.ExecutionSucceeded && event.requestId == s.requestId ->
                finish(out, event.doneText?.let(Utterance::Text) ?: Utterance.Template(Phrase.DONE), event.followUp)
            event is DialogEvent.ExecutionFailed && event.requestId == s.requestId ->
                finish(out, event.reasonText?.let(Utterance::Text) ?: Utterance.Template(Phrase.FAILED), followUp = true)
            event is DialogEvent.NewCommand -> {
                toTell = null
                cancelTimer(out)
                out += DialogEffect.CancelSpeech
                out += DialogEffect.CancelWork(s.requestId)
                onCommand(event.text, out)
            }
            // A command turn ended without a command: keep listening while the work runs (G-17).
            event is DialogEvent.Heard || event == DialogEvent.ListenFailed -> listenForCommands(out)
        }
    }

    private fun onTimer(out: MutableList<DialogEffect>) {
        activeTimer = 0
        when (state) {
            is DialogState.Processing, is DialogState.Working -> {
                val line = announcement?.takeIf { state is DialogState.Working }
                announcement = null
                speakInfo(out, line ?: Utterance.Template(Phrase.PROGRESS))
                scheduleTimer(out, timings.progressRepeatMs) // one short sentence is enough for a while
            }
            DialogState.FollowUp -> endSilently(out)
            is DialogState.AwaitingConfirmation -> { // Silence means "no".
                out += DialogEffect.StopListening
                finish(out, Utterance.Template(Phrase.CANCELLED))
            }
            else -> Unit
        }
    }

    private fun stop(out: MutableList<DialogEffect>, closing: Phrase = Phrase.STOPPED) {
        typing = false
        forgetSession()
        val s = state
        if (s == DialogState.Idle) return
        out += DialogEffect.CancelSpeech
        state = DialogState.Idle
        if (s is DialogState.Done && s.followUp) out += DialogEffect.StopListening
        if (!s.sessionOpen) return
        out += DialogEffect.StopListening
        cancelTimer(out)
        when (s) {
            is DialogState.Processing -> out += DialogEffect.CancelWork(s.requestId)
            is DialogState.Working -> out += DialogEffect.CancelWork(s.requestId)
            else -> Unit
        }
        out += DialogEffect.SessionEnded
        speak(out, Utterance.Template(closing))
    }

    private fun startListening(out: MutableList<DialogEffect>) {
        forgetSession()
        ignored = false
        spoken = true
        out += DialogEffect.SessionStarted
        out += DialogEffect.StartListening
        state = DialogState.Listening
    }

    private fun readBack(
        out: MutableList<DialogEffect>,
        requestId: Int,
        utterance: Utterance,
        unclearAnswers: Int,
        lowRisk: Boolean,
    ) {
        lastQuestionRequest = requestId
        state = DialogState.ReadingBack(requestId, speakQuestion(out, utterance, first = told()), unclearAnswers, lowRisk)
    }

    /** A question the user may answer before it ends: listen during it (G-16), unless typing. */
    private fun speakQuestion(out: MutableList<DialogEffect>, utterance: Utterance, first: String? = null): Int {
        // "Evet mi, hayır mı?" is not worth repeating: "tekrar söyle" reads the real question again.
        if (utterance != Utterance.Template(Phrase.CONFIRM_AGAIN)) lastQuestion = utterance
        val id = speak(out, if (first != null && utterance is Utterance.Text) Utterance.Text("$first ${utterance.text}") else utterance)
        if (!typing) out += DialogEffect.ListenWhileSpeaking(id)
        return id
    }

    // --- G-17 fixed commands (FG-12, FG-13, FG-23, V-12) ---

    /**
     * Handles a fixed command; false lets the text take the normal path:
     * "dur"/"vazgeç" during a yes/no question is the "no" answer (same result: nothing is done),
     * and "neden" while listening or replying goes to the decision rules (G-39, on the device).
     */
    private fun onVoiceCommand(command: VoiceCommand, out: MutableList<DialogEffect>): Boolean {
        val confirming = state is DialogState.ReadingBack || state is DialogState.AwaitingConfirmation
        return when (command) {
            VoiceCommand.STOP -> if (confirming) false else true.also { stop(out, if (state == DialogState.FollowUp) Phrase.CLOSING else Phrase.STOPPED) }
            VoiceCommand.REMEMBERED -> true.also { stop(out, Phrase.CLOSING) }
            VoiceCommand.REPEAT, VoiceCommand.RESTART -> sayAgain(out, restart = command == VoiceCommand.RESTART)
            VoiceCommand.SLOWER -> {
                out += DialogEffect.SlowDown
                sayAgain(out, restart = false)
            }
            VoiceCommand.WHY -> askWhy(out)
        }
    }

    /** "Tekrar söyle" / "baştan anlat": the question again, or the last information sentence. */
    private fun sayAgain(out: MutableList<DialogEffect>, restart: Boolean): Boolean {
        when (val s = state) {
            is DialogState.ReadingBack -> {
                out += DialogEffect.CancelSpeech
                askAgain(out, s.requestId, s.unclearAnswers, s.lowRisk)
            }
            is DialogState.AwaitingConfirmation -> {
                out += DialogEffect.StopListening
                cancelTimer(out)
                askAgain(out, s.requestId, s.unclearAnswers, s.lowRisk)
            }
            is DialogState.Replying -> {
                out += DialogEffect.CancelSpeech
                state = DialogState.Replying(s.requestId, speakQuestion(out, lastQuestion ?: return false))
            }
            DialogState.Listening -> {
                val question = lastQuestion
                if (question == null) {
                    out += DialogEffect.StartListening // nothing said yet: just keep listening
                } else {
                    out += DialogEffect.StopListening
                    state = DialogState.Replying(lastQuestionRequest, speakQuestion(out, question))
                }
            }
            is DialogState.Processing, is DialogState.Working -> {
                if (restart && s is DialogState.Working) out += DialogEffect.RestartFromFirstStep(s.requestId)
                out += DialogEffect.CancelSpeech
                speakInfo(out, lastInfo ?: Utterance.Template(Phrase.PROGRESS))
                listenForCommands(out)
            }
            DialogState.FollowUp -> {
                out += DialogEffect.StopListening
                finish(out, lastClosing ?: return false, followUp = true)
            }
            DialogState.Idle, is DialogState.Done -> return false
        }
        return true
    }

    private fun askAgain(out: MutableList<DialogEffect>, requestId: Int, unclearAnswers: Int, lowRisk: Boolean) {
        val question = lastQuestion ?: Utterance.Template(Phrase.CONFIRM_AGAIN)
        readBack(out, requestId, question, unclearAnswers, lowRisk)
    }

    /** "Neden" during a yes/no question or while working: the G-39 explanation, then the same step. */
    private fun askWhy(out: MutableList<DialogEffect>): Boolean {
        when (val s = state) {
            is DialogState.ReadingBack, is DialogState.AwaitingConfirmation -> {
                out += DialogEffect.CancelSpeech
                out += DialogEffect.StopListening
                cancelTimer(out) // no "silence = no" while the explanation is fetched and said
                val (id, unclear, low) = when (s) {
                    is DialogState.ReadingBack -> Triple(s.requestId, s.unclearAnswers, s.lowRisk)
                    is DialogState.AwaitingConfirmation -> Triple(s.requestId, s.unclearAnswers, s.lowRisk)
                    else -> return false
                }
                state = DialogState.AwaitingConfirmation(id, unclear, low)
                requestExplanation(out)
            }
            is DialogState.Working -> {
                requestExplanation(out)
                listenForCommands(out)
            }
            // Still deciding: nothing to explain yet; say that it is working.
            is DialogState.Processing -> return sayAgain(out, restart = false)
            else -> return false
        }
        return true
    }

    private fun requestExplanation(out: MutableList<DialogEffect>) {
        explainToken = nextId()
        out += DialogEffect.Explain(explainToken)
    }

    private fun onExplained(event: DialogEvent.Explained, out: MutableList<DialogEffect>) {
        if (event.token == 0 || event.token != explainToken) return
        explainToken = 0
        when (val s = state) {
            is DialogState.AwaitingConfirmation -> {
                event.text?.let { speak(out, Utterance.Text(it)) }
                askAgain(out, s.requestId, s.unclearAnswers, s.lowRisk) // the question comes back
            }
            is DialogState.Working -> event.text?.let { speakInfo(out, Utterance.Text(it)) }
            else -> Unit
        }
    }

    /** An information sentence said while processing or working ("tekrar söyle" repeats it). */
    private fun speakInfo(out: MutableList<DialogEffect>, utterance: Utterance) {
        lastInfo = utterance
        speak(out, utterance)
    }

    private fun listenForCommands(out: MutableList<DialogEffect>) {
        if (!typing) out += DialogEffect.ListenForCommands
    }

    private fun forgetSession() {
        lastQuestion = null
        lastQuestionRequest = 0
        lastInfo = null
        announcement = null
        explainToken = 0
        confirming = null
        afterYes = null
        next = null
        sameBreath = false
        toTell = null
        fromFollowUp = false
    }

    private fun more(m: DialogEvent.More) {
        tell(m.answered)
        if (m.then == null) return
        next = m.then
        sameBreath = true
    }

    /** What the first jobs gave is said before the question of the next one, once. */
    private fun told(): String? = toTell.also { toTell = null }

    private fun tell(text: String?) {
        if (text != null) toTell = listOfNotNull(toTell, text).joinToString(" ")
    }

    /** Barge-in (FG-14): only a question being spoken is cut; the answer arrives as Heard. */
    private fun onUserInterrupted(out: MutableList<DialogEffect>) {
        if (state is DialogState.ReadingBack || state is DialogState.Replying) out += DialogEffect.CancelSpeech
    }

    /** Ends the session and speaks the closing sentence (FG-16). */
    private fun finish(out: MutableList<DialogEffect>, utterance: Utterance, followUp: Boolean = false) {
        typing = false
        val before = toTell
        val closing = if (before != null && utterance is Utterance.Text && !utterance.text.startsWith(before)) Utterance.Text("$before ${utterance.text}") else utterance
        lastClosing = closing
        forgetSession()
        cancelTimer(out)
        out += DialogEffect.SessionEnded
        val goesOn = followUp && spoken && timings.followUpMs > 0
        state = DialogState.Done(speak(out, closing), followUp = goesOn)
        if (goesOn) listenForCommands(out)
    }

    private fun speak(out: MutableList<DialogEffect>, utterance: Utterance): Int {
        val id = nextId()
        out += DialogEffect.Speak(id, utterance)
        return id
    }

    private fun scheduleTimer(out: MutableList<DialogEffect>, delayMs: Long) {
        activeTimer = nextId()
        out += DialogEffect.ScheduleTimer(activeTimer, delayMs)
    }

    private fun cancelTimer(out: MutableList<DialogEffect>) {
        if (activeTimer == 0) return
        activeTimer = 0
        out += DialogEffect.CancelTimer
    }

    private fun nextId(): Int {
        lastId = if (lastId == Int.MAX_VALUE) 1 else lastId + 1
        return lastId
    }

    private companion object {
        const val TAG = "Dialog"
    }
}
