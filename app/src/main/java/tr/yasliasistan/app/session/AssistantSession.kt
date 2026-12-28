package tr.yasliasistan.app.session

import tr.yasliasistan.app.listen.MicIndicator
import tr.yasliasistan.app.listen.Microphone
import tr.yasliasistan.app.listen.VoiceInputUi
import tr.yasliasistan.app.listen.VoiceNotice
import tr.yasliasistan.app.overlay.OverlayState
import tr.yasliasistan.app.overlay.Phase
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.DecisionCoordinator
import tr.yasliasistan.core.decision.DecisionSource
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.dialog.DialogEffect
import tr.yasliasistan.core.dialog.DialogEvent
import tr.yasliasistan.core.dialog.DialogMachine
import tr.yasliasistan.core.dialog.DialogSession
import tr.yasliasistan.core.dialog.DialogState
import tr.yasliasistan.core.dialog.DialogTimings
import tr.yasliasistan.core.dialog.Scheduler
import tr.yasliasistan.core.dialog.Utterance
import tr.yasliasistan.core.dialog.Phrase
import tr.yasliasistan.core.metrics.ErrorCode
import tr.yasliasistan.core.metrics.MetricsSink
import tr.yasliasistan.core.metrics.ScreenMetrics
import tr.yasliasistan.core.metrics.SessionMetrics
import tr.yasliasistan.core.dialog.VoiceCommand
import tr.yasliasistan.core.dialog.VoiceCommands
import tr.yasliasistan.core.risk.ConfirmSignal
import tr.yasliasistan.core.wake.WakePhrase
import tr.yasliasistan.speech.tts.Speaker

/**
 * End-to-end wiring of one assistant (PLAN G-11): bubble -> speech input -> dialog -> decision ->
 * spoken answer -> action. It owns the [DialogSession] and performs its effects; it holds no
 * dialog rules itself. Main thread only (results from [Background] arrive on the main thread).
 *
 * Privacy: transcripts and typed text go only to the dialog/decision code; nothing here logs them.
 * Metrics (G-18): the delays users feel and the dialog outcomes go to [metrics] as numbers and codes
 * only (V-06, NFG-23, NFG-27, FG-90).
 */
class AssistantSession(
    private val scheduler: Scheduler,
    private val decisions: DecisionCoordinator,
    private val background: Background,
    private val speaker: Speaker,
    private val texts: SessionTexts,
    private val ports: SessionPorts,
    microphoneFactory: (VoiceInputUi) -> Microphone,
    clock: () -> Long,
    metricsSink: MetricsSink = MetricsSink.NONE,
    private val devices: DeviceActions = DeviceActions.NONE,
    /** G-17 "neden": the G-39 layered explanation of the last answer (on the device); null = none. */
    private val explain: () -> String? = { null },
    /** B4: wait for the next command after an answer (0 = off). */
    followUpMs: Long = 0,
    /** B4: a sentence is being said; null = not known, then nothing is listened for while a job runs. */
    private val voiceBusy: (() -> Boolean)? = null,
    /** The microphone may stay open while we talk (own recording; see [LISTEN_WHILE_SPEAKING]). */
    private val alongside: () -> Boolean = { LISTEN_WHILE_SPEAKING },
    /** A job done at once is not announced; 0 = always announced. */
    announceAfterMs: Long = 0,
    /** Everything being said now, also the app's own sentences. */
    private val sayingNow: () -> String? = { null },
) {
    private val metrics = SessionMetrics(metricsSink, clock)

    /** G-19: content-free hook for the screen reader / element lookup (DEG-20). */
    val screenMetrics: ScreenMetrics get() = metrics

    /**
     * G-19 / NFG-53: true only while a session (task) is open; the screen reader reads nothing
     * otherwise. Updated on the main thread, readable from the worker thread.
     */
    @Volatile
    var taskActive: Boolean = false
        private set
    private val dialog = DialogSession(DialogMachine(DialogTimings(followUpMs = followUpMs, announceAfterMs = announceAfterMs)), scheduler, ::perform).also { it.observer = metrics }
    private val voice = VoiceEvents()
    private val microphone: Microphone = microphoneFactory(voice)

    private val speech = SpeechTracker()
    private var micOpen = false
    private var cloudBusy = false
    private var typing = false
    private var closed = false

    // G-17: command listening starts a moment later, so an instant action never flashes the microphone.
    private var commandListen: Scheduler.Cancellable? = null

    /** G-26: an open "Sen yap" step question; while set, the microphone's text answers it, not the dialog. */
    private var stepAnswer: ((ConfirmSignal) -> Boolean)? = null
    private var stepAnswerReopens = 0

    /** G-26: a step question is shown; "Bakıyorum…" is not said over it or into its answer time. */
    private var stepQuestionOpen = false

    init {
        speaker.setListener(SpeechEvents())
        render()
    }

    // --- Inputs from the overlay and the typing screen ---

    fun onBubbleTapped() {
        // G-16 sure fallback: a tap during a spoken question always cuts it, with or without barge-in.
        if (dialog.state.speaksQuestion()) {
            send(DialogEvent.UserInterrupted)
            return
        }
        if (microphone.finishTurn()) return // second tap while listening: "I am done talking"
        metrics.tapped()
        send(DialogEvent.BubbleTapped)
    }

    fun onStopPressed() {
        // B6: with the session already over, "Dur" on the panel just closes the last answer.
        if (!dialog.state.sessionOpen) answerOver = true
        send(DialogEvent.StopPressed)
    }

    /** B5: the job behind this session failed unexpectedly: it ends as with "Dur". Main thread. */
    fun abort() {
        if (dialog.state.sessionOpen) send(DialogEvent.StopPressed)
    }

    /**
     * "Yazarak söyle" (FG-04): close the microphone and open the typing screen. The dialog pauses the
     * yes/no timeout while the user types (UD-1 Ö-4).
     */
    fun onTypePressed() {
        typing = true
        microphone.stop()
        ports.openTyping()
        send(DialogEvent.TypingStarted)
    }

    /** "Evet" / "Hayır" buttons of the confirmation question (FG-07; UD-1 Ö-3). */
    fun onConfirmTapped(yes: Boolean) = send(DialogEvent.ConfirmTapped(yes))

    /** G-34 (NFG-58): a cloud request started/finished; the bubble shows it. Main thread. */
    fun onCloudBusy(busy: Boolean) {
        if (closed || cloudBusy == busy) return
        cloudBusy = busy
        render()
    }

    /** Asked while the user still has the word: the sentence is known and harmless. Any thread. */
    fun knowsWhole(text: String): Boolean =
        !closed && dialog.state.let { it == DialogState.Listening || it == DialogState.FollowUp } && 
            decisions.isWholeAndHarmless(tr.yasliasistan.core.wake.WakePhrase.after(text)?.takeIf { it.isNotBlank() } ?: text)

    fun onTyped(text: String) {
        typing = false
        if (text.isBlank()) {
            onTypingCancelled()
            return
        }
        metrics.commandReceived(spoken = false)
        guesses = emptyList()
        val state = dialog.state
        // Written while a job runs: the same as said meanwhile, so it is not lost.
        if (state is DialogState.Processing || state is DialogState.Working) {
            return if (VoiceCommands.match(text) == VoiceCommand.STOP) onStopPressed() else voice.onOtherWords(text.trim(), sure = true)
        }
        heard = text.trim()
        val free = state == DialogState.Idle || state == DialogState.Listening || state == DialogState.FollowUp || state is DialogState.Done
        val ofThePhone = free && (decisions.stopsSound(WakePhrase.after(text) ?: text) || (state != DialogState.Idle && state != DialogState.Listening && decisions.takesBack(text)))
        send(DialogEvent.TextEntered(text, command = ofThePhone))
    }

    /** The typing screen closed without text: same as "Dur" when a session is running. */
    fun onTypingCancelled() {
        typing = false
        if (dialog.state.sessionOpen) send(DialogEvent.StopPressed) else render()
    }

    /**
     * G-26 (FG-72/73, NFG-07): the step question has been said; the microphone listens once for the
     * spoken "evet"/"hayır" and passes it to [answer] ([tr.yasliasistan.core.risk.BlockingStepConfirmer.submit]).
     * The text is judged only there ([tr.yasliasistan.core.risk.StepConfirmFlow]): a partial transcript or an
     * unclear answer never confirms, and silence leaves the confirmer's own timeout to say "no".
     * False when the microphone cannot open now (the buttons still answer). Main thread.
     */
    fun listenForStepAnswer(answer: (ConfirmSignal) -> Boolean): Boolean {
        if (closed || typing) return false
        cancelCommandListening()
        stepAnswer = answer
        stepAnswerReopens = 0
        if (microphone.startAnswerTurn()) return true
        stepAnswer = null
        return false
    }

    /** G-26: a step question is being shown and said. Main thread. */
    fun onStepQuestionShown() {
        stepQuestionOpen = true
    }

    /** G-26: the step question is over (button, timeout, "Dur"): the answer microphone closes. Main thread. */
    fun onStepQuestionClosed() {
        stepQuestionOpen = false
        if (stepAnswer == null) return
        stepAnswer = null
        microphone.stopAnswerTurn()
    }

    fun close() {
        closed = true
        stepAnswer = null
        stepQuestionOpen = false
        taskActive = false
        cancelCommandListening()
        microphone.stop()
        speaker.setListener(null)
        speaker.stop()
    }

    // --- Dialog effects ---

    private fun perform(effect: DialogEffect) {
        if (closed) return
        when (effect) {
            DialogEffect.SessionStarted -> {
                said = null
                answerOver = false
                decisions.reset()
                ports.prefetchApps()
            }
            DialogEffect.SessionEnded -> {
                ports.stopScreenActions() // FG-23: a spoken "dur" stops running steps too
                speech.sessionEnded()
                // The microphone stays open over the result, so that no "dur" or next command falls into a gap.
                if (!typing && dialog.state.listensForCommands()) return
                cancelCommandListening()
                microphone.stop()
            }
            DialogEffect.StartListening -> {
                cancelCommandListening()
                if (!typing) {
                    heard = null // a new turn: its own words follow
                    microphone.startTurn()
                }
            }
            DialogEffect.StopListening -> {
                cancelCommandListening()
                microphone.stop()
            }
            DialogEffect.ListenForCommands -> if (typing) Unit else if (alongside()) listenForCommandsSoon() else listenInSilenceSoon()
            is DialogEffect.Explain -> background.run(work = { runCatching(explain).getOrNull() }, deliver = { send(DialogEvent.Explained(effect.token, it)) })
            DialogEffect.SlowDown -> ports.slowDown()
            // G-22: "Sen yap" steps done so far are told again from the first one.
            is DialogEffect.RestartFromFirstStep -> ports.retellSteps()
            // G-16: the microphone opens when the question's sound starts (see SpeechEvents).
            is DialogEffect.ListenWhileSpeaking -> if (!typing && alongside()) speech.listenWhenStarted(effect.utteranceId)
            is DialogEffect.Speak -> {
                if (dialog.state is DialogState.Working && (stepQuestionOpen || (effect.utterance == Utterance.Template(Phrase.PROGRESS) && ports.waitsForUser()))) {
                    // G-26: the user is answering a step question; what the job is or that it goes on is skipped as if said.
                    scheduler.schedule(0) { send(DialogEvent.SpeechFinished(effect.utteranceId)) }
                    return
                }
                val text = textOf(effect.utterance)
                speech.queued(effect.utteranceId, text)
                if (effect.utterance != Utterance.Template(Phrase.PROGRESS)) {
                    said = text
                    answerOver = false
                    closePanel?.cancel()
                }
                speaker.speak(effect.utteranceId, text)
            }
            // A question cut short but still open keeps its caption next to the Evet/Hayır buttons.
            DialogEffect.CancelSpeech -> if (dialog.state.asksYesNo() || dialog.state.speaksQuestion()) speaker.stopKeepingText() else speaker.stop()
            is DialogEffect.Decide -> decide(effect)
            is DialogEffect.Execute -> execute(effect.requestId)
            // Results of a cancelled request are ignored by the dialog (request ids); running steps stop.
            is DialogEffect.CancelWork -> ports.stopScreenActions()
            // Handled inside DialogSession; never forwarded.
            is DialogEffect.ScheduleTimer, DialogEffect.CancelTimer -> Unit
        }
    }

    /** The recognizer's other guesses for the words just heard; used for that one decision (memory only). */
    private var guesses: List<String> = emptyList()

    private fun decide(effect: DialogEffect.Decide) {
        val others = guesses
        guesses = emptyList()
        background.run(
            work = {
                try {
                    val question = effect.question
                    if (question != null) decisions.decideAnswer(effect.requestId, effect.transcript, question, others)
                    else decisions.decideTraced(effect.requestId, effect.transcript, effect.partialOnly, others)
                } catch (e: RuntimeException) {
                    // B5: one plain sentence instead of an endless "Bakıyorum…".
                    SafeLog.event("Session", "decision failed: ${e.javaClass.simpleName}", SafeLog.Level.ERROR)
                    DecisionCoordinator.Traced(
                        DialogEvent.Replied(effect.requestId, texts.phrase(Phrase.FAILED), expectsAnswer = false, followUp = false),
                        DecisionSource.NONE,
                    )
                }
            },
            deliver = { traced ->
                if (!closed && dialog.state == DialogState.Processing(effect.requestId)) {
                    metrics.decided(traced.source, traced.event) // only results the dialog still waits for
                    if (traced.unnecessaryQuestion) metrics.unnecessaryQuestion() // FG-102
                }
                send((traced.event as? DialogEvent.Understood)?.copy(announcement = traced.announcement) ?: traced.event)
            },
        )
    }

    /** Where the user was before a job went to another page, until they are brought back. */
    private var origin: String? = null
    private var returning: Scheduler.Cancellable? = null

    /** The page of the finished job stays a moment, then the user is where they were. */
    private fun bringBackSoon(app: String?) {
        origin = app ?: return
        returning = scheduler.schedule(RETURN_AFTER_MS) {
            returning = null
            if (!closed) ports.bringBack(app)
        }
    }

    private fun execute(requestId: Int) {
        metrics.executionStarted()
        var error: ErrorCode? = null
        val taken = decisions.takeAction(requestId)
        // The next job began before the user was brought back: it still counts where they were at first.
        val from = if (returning != null) origin else ports.frontApp()
        returning?.cancel()
        returning = null
        if (taken != null && taken !is Action.OpenApp) {
            // Device work (B2, G-37, G-38, U-4): one system call or several "Sen yap" screen steps; the
            // result comes on the main thread, at once or later.
            val finish = { outcome: DeviceResult ->
                val ok = outcome is DeviceResult.Done
                if (outcome is DeviceResult.Done && outcome.back) bringBackSoon(from)
                decisions.finished((outcome as? DeviceResult.Done)?.text ?: (outcome as? DeviceResult.Failed)?.text)
                metrics.executionFinished(success = ok, error = if (ok) null else ErrorCode.DEVICE_ACTION_FAILED)
                send(
                    when (outcome) {
                        is DeviceResult.Done -> DialogEvent.ExecutionSucceeded(requestId, outcome.text, followUp = FollowUps.after(taken))
                        is DeviceResult.Failed -> DialogEvent.ExecutionFailed(requestId, outcome.text)
                    },
                )
            }
            // The phone's own way failed: the cloud is asked for another one before the user is told "yapamadım".
            val orAnotherWay = { outcome: DeviceResult ->
                if (outcome is DeviceResult.Failed && !outcome.final && dialog.state == DialogState.Working(requestId)) {
                    background.run(work = { runCatching { decisions.rescue(taken) }.getOrNull() }, deliver = { other ->
                        when {
                            dialog.state != DialogState.Working(requestId) -> finish(outcome)
                            other == null -> finish(outcome)
                            else -> devices.runAsync(other, finish)
                        }
                    })
                } else {
                    finish(outcome)
                }
            }
            try {
                devices.runAsync(taken, orAnotherWay)
            } catch (e: RuntimeException) {
                SafeLog.event("Session", "action failed: ${e.javaClass.simpleName}", SafeLog.Level.ERROR)
                finish(DeviceResult.Failed(null))
            }
            return
        }
        val action = taken as? Action.OpenApp
        val result = when {
            action != null ->
                if (ports.launch(action.app)) {
                    decisions.finished(texts.appOpened(action.spokenName))
                    DialogEvent.ExecutionSucceeded(requestId, texts.appOpened(action.spokenName), followUp = FollowUps.after(action))
                } else {
                    error = ErrorCode.APP_LAUNCH_FAILED
                    DialogEvent.ExecutionFailed(requestId, null)
                }
            else -> {
                error = ErrorCode.ACTION_MISSING
                DialogEvent.ExecutionFailed(requestId, null)
            }
        }
        metrics.executionFinished(success = error == null, error = error)
        send(result)
    }

    private fun listenForCommandsSoon() {
        commandListen?.cancel()
        commandListen = scheduler.schedule(COMMAND_LISTEN_DELAY_MS) {
            commandListen = null
            if (!closed && !typing && dialog.state.listensForCommands()) {
                speech.commandListening()
                microphone.startCommandTurn(::ownWords)
            }
        }
    }

    /**
     * B4: "dur" or a new command during a longer job. Opening the microphone silences the voice on the
     * A15 ([LISTEN_WHILE_SPEAKING]), so it opens only in the quiet between two sentences and closes
     * before the next one ([onBeforeSpeech]).
     */
    private fun listenInSilenceSoon() {
        val busy = voiceBusy ?: return
        commandListen?.cancel()
        commandListen = scheduler.schedule(QUIET_LISTEN_DELAY_MS) {
            commandListen = null
            when {
                closed || typing || !dialog.state.listensForCommands() -> Unit
                busy() || stepQuestionOpen -> listenInSilenceSoon()
                else -> microphone.startCommandTurn { "" }
            }
        }
    }

    /** B4: the assistant is about to say something: a microphone opened in the quiet closes first. */
    fun onBeforeSpeech() {
        if (closed || alongside() || voiceBusy == null || !dialog.state.listensForCommands()) return
        microphone.stopCommandTurn()
        listenInSilenceSoon()
    }

    /** What our own voice may put into the microphone. */
    private fun ownWords(): String = listOfNotNull(speech.echoReference(), sayingNow()).distinct().joinToString(" ")

    private fun cancelCommandListening() {
        commandListen?.cancel()
        commandListen = null
    }

    private fun textOf(utterance: Utterance): String = when (utterance) {
        is Utterance.Text -> utterance.text
        is Utterance.Template -> texts.phrase(utterance.phrase)
    }

    private fun send(event: DialogEvent) {
        if (closed) return
        dialog.send(event)
        render()
    }

    // B6: the panel's two sentences (memory only) and its closing after the last answer.
    private var heard: String? = null
    private var said: String? = null
    private var answerOver = false
    private var closePanel: Scheduler.Cancellable? = null

    /** The last answer stays readable for a moment after it has been said. */
    private fun closePanelSoon() {
        closePanel?.cancel()
        closePanel = scheduler.schedule(PANEL_LINGER_MS) {
            closePanel = null
            answerOver = true
            if (!closed && !dialog.state.sessionOpen) {
                heard = null
                said = null
                render()
            }
        }
    }

    private fun phase(state: DialogState): Phase = when (state) {
        DialogState.Idle, is DialogState.Done -> if (said != null && !answerOver && !stepQuestionOpen) Phase.ANSWERING else Phase.IDLE
        DialogState.Listening, DialogState.FollowUp -> Phase.LISTENING
        is DialogState.Processing -> Phase.THINKING
        is DialogState.Working -> Phase.WORKING
        is DialogState.ReadingBack, is DialogState.AwaitingConfirmation -> Phase.ASKING
        is DialogState.Replying -> Phase.ANSWERING
    }

    private fun render() {
        val state = dialog.state
        taskActive = !closed && state.sessionOpen
        ports.quietMusic(!closed && (micOpen && !typing && (state.sessionOpen || state is DialogState.Done)))
        ports.render(
            OverlayState(
                sessionActive = state.sessionOpen && !typing,
                listening = micOpen,
                typeVisible = !typing && state.acceptsInput(),
                confirmVisible = !typing && state.asksYesNo(),
                cloudBusy = cloudBusy,
                phase = if (typing) Phase.IDLE else phase(state),
                heard = heard,
                said = said,
            ),
        )
    }

    /** A yes/no question is being read or answered (UD-1 Ö-3: on-screen "Evet" / "Hayır"). */
    private fun DialogState.asksYesNo() = this is DialogState.ReadingBack || this is DialogState.AwaitingConfirmation

    /** A question is being spoken; the user may talk over it (G-16). */
    private fun DialogState.speaksQuestion() = this is DialogState.ReadingBack || this is DialogState.Replying

    /** G-17: the assistant works; only fixed commands are listened for. */
    private fun DialogState.listensForCommands() =
        this is DialogState.Processing || this is DialogState.Working || (this is DialogState.Done && followUp && alongside())

    /** States in which a typed command or answer is useful. */
    private fun DialogState.acceptsInput() = this == DialogState.Listening ||
        this is DialogState.ReadingBack || this is DialogState.AwaitingConfirmation ||
        this is DialogState.Replying || this == DialogState.FollowUp

    private inner class VoiceEvents : VoiceInputUi {
        override fun showMic(state: MicIndicator) {
            micOpen = state == MicIndicator.OPEN
            if (micOpen) metrics.listening()
            render()
        }

        override fun onPartialHeard(text: String) {
            metrics.partialHeard()
            if (stepAnswer == null && dialog.state !is DialogState.Working) heard = text
            if (dialog.state == DialogState.FollowUp) send(DialogEvent.UserSpeaking) else render()
        }

        override fun onOtherGuesses(texts: List<String>) {
            guesses = texts.map { WakePhrase.after(it) ?: it }.filter(String::isNotBlank)
        }

        /**
         * Words that are no fixed command, heard while the assistant thinks, works or says its last sentence.
         * Nothing the user clearly said gets lost: a new command is done now, "bir tık daha" right after the
         * running job, and other words go to the running job itself ("seçtim") or wait for it to end.
         */
        override fun onOtherWords(text: String, sure: Boolean) {
            if (!dialog.state.listensForCommands()) return onNothingHeard()
            val words = WakePhrase.after(text) ?: text
            if (words.isBlank()) return send(DialogEvent.Heard(text)) // only called again
            val state = dialog.state
            val working = state is DialogState.Working
            if (working && ports.steer(words, working = true) != null) return send(DialogEvent.ListenFailed)
            background.look(
                work = { Triple(decisions.isCertainCommand(words, state is DialogState.Processing), working && decisions.goesOn(words), decisions.takesBack(words)) to if (working) decisions.meanwhile(words) else null },
                deliver = { (judged, meanwhile) ->
                    val (known, goesOn, takesBack) = judged
                    // Steps are being done on the screen: only a clear new command ends them, other words help them on.
                    if (meanwhile == DecisionCoordinator.Meanwhile.FOR_THE_JOB && ports.hint(words)) return@look send(DialogEvent.ListenFailed)
                    send(
                        when {
                            takesBack -> DialogEvent.NewCommand(words)
                            working && (goesOn || (!known && sure)) -> DialogEvent.NextCommand(words)
                            known || (sure && dialog.state is DialogState.Done) -> DialogEvent.NewCommand(words)
                            else -> DialogEvent.ListenFailed
                        },
                    )
                },
            )
        }

        override fun onHeard(text: String, partialOnly: Boolean) {
            val answer = stepAnswer
            if (answer != null) {
                stepAnswer = null
                answer(ConfirmSignal.Heard(text, partialOnly)) // "dur" is a "no" there (ConfirmationParser)
                // UD-4 D-5: an interim transcript is ignored by the confirmer (only a "hayır" counts),
                // so the microphone listens again for the real answer, as after silence.
                if (partialOnly && ConfirmationParser.parse(text) != ConfirmationParser.Answer.NO &&
                    stepAnswerReopens++ < MAX_STEP_ANSWER_REOPENS && microphone.startAnswerTurn()
                ) {
                    stepAnswer = answer
                    return
                }
                // FG-23: a spoken "dur" also ends the task, as the Dur button would.
                if (VoiceCommands.match(text) == VoiceCommand.STOP) send(DialogEvent.StopPressed)
                return
            }
            // "Liva" - "durdur" while a video plays: the video, also one the user opened alone.
            if (dialog.state == DialogState.Listening && !partialOnly && decisions.stopsSound(WakePhrase.after(text) ?: text)) {
                metrics.commandReceived(spoken = true)
                heard = text
                return send(DialogEvent.NewCommand(text))
            }
            // "İptal et" right after the alarm was set means the alarm, not the assistant.
            if ((dialog.state == DialogState.FollowUp || dialog.state is DialogState.Done) && decisions.takesBack(text)) {
                metrics.commandReceived(spoken = true)
                heard = text
                return send(DialogEvent.NewCommand(text))
            }
            // G-42 (FG-37, FG-39): "yardım" / "sen yap" / "ben yapayım" steer a running guide or task.
            val state = dialog.state
            if (state == DialogState.Listening || state is DialogState.Working) {
                val steered = ports.steer(text, working = state is DialogState.Working)
                if (steered != null && state == DialogState.Listening) {
                    send(DialogEvent.HandledOnDevice(steered))
                    return
                }
            }
            metrics.commandReceived(spoken = true)
            heard = text
            send(DialogEvent.Heard(text, partialOnly))
        }

        override fun onNothingHeard() {
            val answer = stepAnswer
            if (answer != null) {
                // Silence before the answer time is up: listen again; the confirmer's timeout says "no".
                if (stepAnswerReopens++ < MAX_STEP_ANSWER_REOPENS && microphone.startAnswerTurn()) return
                stepAnswer = null
                return
            }
            send(DialogEvent.ListenFailed)
        }

        override fun onUserInterrupted() = send(DialogEvent.UserInterrupted)

        override fun showNotice(notice: VoiceNotice) {
            metrics.error(errorCodeOf(notice))
            send(DialogEvent.CannotListen(texts.notice(notice)))
        }

        override fun openVoiceSetup() = ports.openVoiceSetup()
    }

    private inner class SpeechEvents : Speaker.Listener {
        override fun onSpeechStarted(utteranceId: Int) {
            metrics.speechStarted()
            microphone.ourVoiceStarted()
            if (speech.started(utteranceId) && !closed && !typing && dialog.state.speaksQuestion()) {
                microphone.startBargeInTurn(::ownWords)
            }
        }

        // Negative ids are the app's own sentences (AssistantVoice.sayNow), not dialog utterances.
        override fun onSpeechDone(utteranceId: Int) {
            speech.ended(utteranceId)
            if (utteranceId > 0) {
                send(DialogEvent.SpeechFinished(utteranceId))
                if (!dialog.state.sessionOpen) closePanelSoon()
            } else if (!closed) {
                render() // a lesson sentence is over: "Liva" is listened for again
            }
        }

        // An interrupted sentence is over too; the dialog ignores ids it no longer waits for.
        override fun onSpeechInterrupted(utteranceId: Int) = onSpeechDone(utteranceId)
    }
}

/** How long the page of a finished job is left in front before the user is back where they were. */
internal const val RETURN_AFTER_MS = 700L

/** G-26: how often the step-answer microphone reopens after silence within one question. */
internal const val MAX_STEP_ANSWER_REOPENS = 2

/** B6: how long the last answer stays on the panel after it has been said. */
internal const val PANEL_LINGER_MS = 3_500L

/** B4: quiet time before the microphone opens during a job; quick jobs end before it. */
internal const val QUIET_LISTEN_DELAY_MS = 1_200L

/** Delay before command listening opens (G-17): only as long as an instant action takes, "dur" may come at once. */
internal const val COMMAND_LISTEN_DELAY_MS = 40L

/** After which jobs the microphone opens again for the next command. */
internal object FollowUps {
    /** Not after a call, the camera, or a page where the user goes on by hand. After a song it listens on (27.12.2026). */
    fun after(action: Action): Boolean = when (action) {
        is Action.CallContact, is Action.SendPhoto, Action.RequestContactsPermission, is Action.OpenFix,
        is DailyAction.CallNumber, is DailyAction.OpenCamera, is DailyAction.Teach, DailyAction.Emergency -> false
        is Action.OpenSystemScreen -> !action.guide
        else -> true
    }
}

/**
 * Device finding 18.11.2026 (Galaxy A15): opening the recognizer with its own microphone while the
 * assistant speaks silences the assistant's voice. With our own recording (26.12.2026, Android 13+) it
 * stays audible, and the service passes that as `alongside`; this is the default for older phones.
 * Recorded in docs/SAPMALAR.md.
 */
internal var LISTEN_WHILE_SPEAKING = false

/** Metric error code for a voice-input problem (FG-92: all are environment causes). */
internal fun errorCodeOf(notice: VoiceNotice): ErrorCode = when (notice) {
    VoiceNotice.NEEDS_MIC_PERMISSION -> ErrorCode.MIC_PERMISSION_MISSING
    VoiceNotice.LANGUAGE_PACK_MISSING,
    VoiceNotice.LANGUAGE_DOWNLOADING,
    VoiceNotice.OFFLINE_NOT_SUPPORTED -> ErrorCode.SPEECH_MODEL_MISSING
    VoiceNotice.MIC_BUSY, VoiceNotice.MIC_BLOCKED -> ErrorCode.MIC_BUSY
    VoiceNotice.NOTHING_HEARD -> ErrorCode.NOTHING_HEARD
    VoiceNotice.FAILED -> ErrorCode.SPEECH_FAILED
}
