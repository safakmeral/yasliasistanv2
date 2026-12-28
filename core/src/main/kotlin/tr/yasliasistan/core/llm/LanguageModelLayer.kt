package tr.yasliasistan.core.llm

import tr.yasliasistan.core.Defaults
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.StepProblem
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskRunner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.cloud.CloudClient
import tr.yasliasistan.core.cloud.CloudFailure
import tr.yasliasistan.core.cloud.CloudOutcome
import tr.yasliasistan.core.context.TalkLog
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.AppFix
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DecisionLayer
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.Interpreter
import tr.yasliasistan.core.decision.PendingQuestion
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.masking.AuditResult
import tr.yasliasistan.core.masking.AuditedRequest
import tr.yasliasistan.core.masking.CommandMaskResult
import tr.yasliasistan.core.masking.InputSource
import tr.yasliasistan.core.masking.MaskedScreen
import tr.yasliasistan.core.masking.MaskedText
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.masking.ScreenMaskResult
import tr.yasliasistan.core.masking.ScreenScope
import tr.yasliasistan.core.risk.Risk
import tr.yasliasistan.core.risk.RiskReason
import tr.yasliasistan.core.risk.StepConfirmRequest
import tr.yasliasistan.core.risk.StepConfirmer
import tr.yasliasistan.core.risk.TastePages
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** Sentences of the language-model layer; the app implements them with strings.xml. */
interface LlmPhrases {
    /** "Bu iş için internet yardımı gerekiyor, izin vermediniz." (FG-103) */
    fun noConsent(): String

    /** "Bu iş için internet yardımı gerekiyor ama bu telefonda henüz kurulmadı. Bildiğim işlerle devam edebilirim." */
    fun notConfigured(): String

    /** "İnternet yardımı şu an dolu, bildiğim işlerle devam edebilirim." (NFG-25) */
    fun quotaExhausted(): String

    /** "İnternete şu an ulaşamadım. Hiçbir şey yapmadım; biraz sonra yeniden deneyebilirsiniz." (NFG-32) */
    fun unavailable(): String

    /** "İnternet yardımının erişim kodu kabul edilmedi. Hiçbir şey yapmadım." */
    fun unauthorized(): String

    /** "Ekranda ya da sözünüzde gizli bilgi var, bunu internete soramam." (FG-79) */
    fun privateData(): String

    /** "Cevabı anlayamadım, hiçbir şey yapmadım." (NFG-31) */
    fun notUnderstood(): String

    /** "Bu işi henüz kendim yapamıyorum." (no plan executor connected) */
    fun planNotRunnable(): String

    /**
     * G-28 (FG-82): the model was not sure of its plan, so it is not done before an explicit "evet":
     * "Tam emin olamadım. [readback] Evet mi, hayır mı?" No percentage is said.
     */
    fun unsurePlan(readback: String): String

    /** The unsure plan was not confirmed: "Peki, hiçbir şey yapmadım." */
    fun planDeclined(): String

    /** G-38 (FG-07): readback of a confident plan before it starts: "[readback] Evet derseniz başlarım." */
    fun confirmPlan(readback: String): String

    /** G-38: the plan reached its end: "Bitti." */
    fun planDone(): String

    /** A job done before, with other words in it, starts: "Tamam, hemen yapıyorum." */
    fun knownJob(): String = ""

    /** G-38: the task ended part-way ("Dur", an unconfirmed new plan): "Durdum." */
    fun planStopped(): String

    /** G-38 (FG-27): step budget or re-plan limit used up; the user takes over. */
    fun planBudgetExceeded(): String

    /** B5: it could not go on; [after] = the last thing it touched. Says where it stopped and offers "öğret". */
    fun planStuck(after: String?): String = planBudgetExceeded()

    /**
     * The job's last touch opened a page the assistant may not read or touch (a permission page, an app
     * outside the allowed list): the page stays open and the user goes on. [after] = what was touched.
     */
    fun pageHandedOver(after: String?): String = planBudgetExceeded()

    /** Only an app was opened although more was asked for: no "Bitti", the user is told what to do. */
    fun planOnlyOpened(): String = planDone()

    /** B5: the connection was lost in the middle of a job: "İnternet kesildi, iş yarım kaldı." */
    fun connectionLost(): String = unavailable()

    /** B5: question that opens the internet page after a failed connection; null = only said. */
    fun offerInternet(): String? = null

    /** The page of a matter of taste is open (wallpaper, ringtone): the user chooses. */
    fun chooseYourself(): String = planDone()

    /** A switch or option of the phone's settings that the command does not name. */
    fun changeSetting(what: String): String = "Bunun için telefonun ayarını değiştirmem gerekiyor: $what. Değiştireyim mi?"

    fun nothingFound(): String = "Aradım ama sonuç çıkmadı."

    /** The answer is on the page, in a text that is not sent anywhere: the user reads it. */
    fun answerOnScreen(): String = "Aradığınız bilgi ekranda, buradan bakabilirsiniz."

    /** What is said while that page opens. */
    fun openingFix(): String = ""
}

/** G-38: runs one plan's steps as a "Sen yap" task (risk gate, G-22 checks). Blocking, worker thread. */
fun interface PlanExecutor {
    /** [budget]: screen actions this part of the task may still do (FG-27). */
    fun run(steps: List<TaskStep>, budget: Int): TaskOutcome

    companion object {
        fun of(runner: TaskRunner) = PlanExecutor { steps, budget -> runner.run(steps, budget) }
    }
}

/**
 * The third decision layer (FG-40, FG-41): language model through the proxy, used only when rules
 * and recipes could not answer (DecisionEngine order, NFG-24). It replaces
 * [tr.yasliasistan.core.decision.LanguageModelOff].
 *
 * One call per command: mask command (G-31) → mask screen (G-32) → final audit → [CloudClient]
 * → strict parse (G-35) → unmask and validate on the device. The answer is a plan, one
 * clarification question, or "cannot do" in the same call (FG-100: no separate call to clarify).
 * The answer to the question makes one more call that may not ask again (FG-06).
 *
 * G-38 (with an [executor]): a plan becomes [Action.RunPlan], which the coordinator reads back and
 * asks about first (FG-07; an unsure plan says so, FG-82). After the yes the host calls [run]: the
 * steps go through the task runner (risk gate G-26, step checks G-22, G-27/G-28 guards); when a step
 * does not match, or the plan ends before the task is done, the model is asked again with the fresh
 * masked screen, inside the step budget and at most [maxReplans] times. An unsure new plan is asked
 * about through [confirmer] first. Without an [executor] plans go to [onPlan] (older behaviour).
 *
 * Every failure ends with a spoken sentence and no action (NFG-32). Runs on the worker thread.
 */
class LanguageModelLayer(
    private val client: CloudClient,
    private val phrases: LlmPhrases,
    private val newMasking: () -> MaskingSession,
    private val screen: () -> ScreenSnapshot?,
    private val scope: () -> ScreenScope,
    private val installedApps: () -> List<InstalledApp>,
    private val inputSource: () -> InputSource = { InputSource.SPEECH },
    private val onPlan: (PlannedTask) -> Decision = { Decision.Say(phrases.planNotRunnable()) },
    private val executor: PlanExecutor? = null,
    /** Asks before an unsure new plan in the middle of a task; the default can not ask, so it is not run. */
    private val confirmer: StepConfirmer = StepConfirmer.DENY,
    private val stepBudget: Int = Defaults.STEP_BUDGET,
    private val maxReplans: Int = Defaults.LLM_MAX_REPLANS,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val maxTaskMs: Long = Defaults.LLM_TASK_MAX_MS,
    /** Jobs that worked before are done from here, without a call; null = nothing is remembered. */
    private val notes: PlanNotes? = null,
    /** What was said and done just before; masked line by line, a line that cannot be masked stays here. */
    private val talk: () -> List<TalkLog.Exchange> = { emptyList() },
    /** Waits while a page is still opening in the middle of a job; the default does not. */
    private val pause: ((Long) -> Unit)? = null,
    /** The fixed line about the phone (brand, model, Android version). */
    private val device: String? = null,
    /** The package of the app in front, known without reading its page; null = the page is read for it. */
    private val front: (() -> String?)? = null,
) : DecisionLayer, Interpreter {

    private enum class Mode { FIRST, ANSWER, REPLAN, STEPS, CONFIRM }

    /** Said by the user while a plan runs; the next new plan takes it into account. */
    @Volatile
    private var heardMeanwhile: String? = null

    @Volatile
    var running = false
        private set

    /** The last [run] reached its goal, and the job was one after which the user goes back to where they were. */
    @Volatile
    var returnsAfterRun = false
        private set

    @Volatile
    private var gaveUpAt = Long.MIN_VALUE

    /** The user wants something else: the answer waited for now is not asked for again. */
    fun giveUp() { gaveUpAt = clock() }

    /** Steps of a plan are being done now. */
    val busy: Boolean get() = running

    /** Words said during a running plan ("seçtim", "öteki", "biraz aşağıda"); false when none runs. */
    fun hear(text: String): Boolean {
        if (!running) return false
        heardMeanwhile = text
        return true
    }

    override fun answer(answer: Command, question: String): Decision? {
        if (client.precheck() != null) return null
        // The text of a message is nobody's business: only that there was one.
        val asked = QUOTED.replace(question, "(metin)")
        return when (val c = call(answer.raw, Mode.CONFIRM, question = asked)) {
            is Called.Ended -> null
            is Called.Reply -> decided(c, answer.raw, Mode.CONFIRM)
        }
    }

    override fun plan(command: Command): Decision? {
        if (executor == null || client.precheck() != null) return null
        return ask(command.raw, Mode.STEPS)
    }

    private sealed interface Called {
        /** [failure]: the call itself failed; [badAnswer]: the answer could not be used. */
        class Ended(val text: String, val failure: CloudFailure? = null, val badAnswer: Boolean = false) : Called

        class Reply(val reply: DecodedReply, val on: PlanScreen, val nothingHidden: Boolean = false, /** The answer names a text the model could not read. */ val guessed: Boolean = false) : Called
    }

    /** The screen a plan's element ids belong to, with the masked labels that were sent (never logged). */
    private class PlanScreen(val screen: ScreenSnapshot, val sentLabels: Map<Int, String>)

    /** The first plan's screen, kept until the plan runs (memory only). */
    @Volatile
    private var firstPlan: Pair<PlannedTask, PlanScreen>? = null

    @Volatile
    private var unfinished: Pair<String, Long>? = null

    /** B5: the command of the last job that got stuck, for a following "öğret"; handed out once, soon after. */
    fun takeUnfinished(): String? {
        val u = unfinished ?: return null
        unfinished = null
        return u.first.takeIf { clock() - u.second <= Defaults.CONTEXT_TTL_MS }
    }

    /** The note the next [run] follows, with the plan object that stands for it. */
    @Volatile
    private var noted: Pair<PlannedTask, PlanNotes.Found>? = null

    override fun decide(command: Command): Decision = local(command) ?: ask(command.raw, Mode.FIRST)

    /** What needs no call: a job done before, or a search inside an app. */
    fun local(command: Command): Decision? {
        if (executor == null || Asking.aboutTheWorld(command.raw)) return null
        val text = command.raw
        val found = notes?.find(text, if (front != null) front.invoke() else screen()?.frontPackage()) ?: run {
            val open = scope().allowedPackages
            InAppSearch.parse(text, installedApps().filter { it.packageName in open })?.let(InAppSearch::noteOf)
        } ?: return null
        SafeLog.event(TAG, "done before: note with ${found.note.steps.size} steps")
        val task = PlannedTask(if (found.slot == null || found.note.words.isEmpty()) found.note.readback else phrases.knownJob(), confident = true, steps = emptyList())
        noted = task to found
        return Decision.Act(Action.RunPlan(task, text), certain = true, readback = phrases.confirmPlan(task.readback), announcement = task.readback)
    }

    private fun ask(text: String, mode: Mode): Decision {
        val first = call(text, mode)
        // "Ayarlar'dan bakabilirsiniz": sent away to do it by hand. The assistant goes and looks itself.
        if (mode == Mode.FIRST && executor != null && putsOff(first)) {
            SafeLog.event(TAG, "told to look, looks itself")
            val steps = call(text, Mode.STEPS)
            if ((steps as? Called.Reply)?.reply is DecodedReply.Plan) return decided(steps, text, Mode.STEPS)
        }
        if (!asksForScreenDetail(first)) return decided(first, text, mode)
        // Device finding (backup model): "Depolama hangi satır numarasında?" Nobody can answer that; asked once more.
        SafeLog.event(TAG, "question about the screen itself, asked again")
        val second = call(text, mode, plainStart = true)
        return if (asksForScreenDetail(second)) Decision.Say(phrases.notUnderstood()) else decided(second, text, mode)
    }

    private fun putsOff(c: Called): Boolean {
        val said = when (val r = (c as? Called.Reply)?.reply) {
            is DecodedReply.Answer -> r.text
            is DecodedReply.CannotDo -> r.reason
            else -> return false
        }
        return PUTS_OFF.containsMatchIn(TurkishText.tokens(said).joinToString(" "))
    }

    /** A question about row numbers or places in a menu, instead of about what the user wants. */
    private fun asksForScreenDetail(c: Called): Boolean {
        val question = ((c as? Called.Reply)?.reply as? DecodedReply.Question)?.text ?: return false
        val words = TurkishText.tokens(question)
        val number = words.any { it.startsWith("numara") }
        return words.any { it == "numarada" || it == "numaradadir" } ||
            (number && words.any { w -> SCREEN_WORDS.any(w::startsWith) })
    }

    private fun decided(c: Called, text: String, mode: Mode): Decision {
        if (mode != Mode.CONFIRM) lost = if (c is Called.Ended && c.failure in KEPT) text.substringBefore('\n') to clock() else null
        return read(c, text, mode)
    }

    private fun read(c: Called, text: String, mode: Mode): Decision = when (c) {
        is Called.Ended -> offer(c) ?: Decision.Say(c.text)
        is Called.Reply -> {
            (c.reply as? DecodedReply.Plan ?: (c.reply as? DecodedReply.Means)?.otherwise)?.let { firstPlan = it.task to c.on }
            toDecision(c.reply, text, mode, learnable = c.nothingHidden && (mode == Mode.FIRST || mode == Mode.CONFIRM))
        }
    }

    /** B5: without a connection the page that fixes it is offered ("Evet" opens it). */
    private fun offer(ended: Called.Ended): Decision? {
        if (ended.failure != CloudFailure.NETWORK) return null
        val question = phrases.offerInternet() ?: return null
        return Decision.Act(Action.OpenFix(AppFix.INTERNET), certain = false, readback = question, announcement = phrases.openingFix())
    }

    /** One model call; the masking session is cleared before anything is executed. */
    private fun call(text: String, mode: Mode, history: List<String> = emptyList(), recovery: Recovery? = null, touched: String? = null, plainStart: Boolean = false, question: String? = null, meanwhile: String? = null): Called {
        client.precheck()?.let { return Called.Ended(sentence(it), it) }
        val masking = newMasking()
        val began = clock()
        try {
            val prepared = prepare(masking, text, question, meanwhile, opening = mode == Mode.REPLAN, withPage = mode != Mode.FIRST || !Asking.aboutTheWorld(text)) ?: return Called.Ended(phrases.privateData())
            SafeLog.event(TAG, "prepared in ${clock() - began} ms")
            // Asked with an empty page the model starts over and leaves the page the user wanted.
            if (touched != null && prepared.sentScreen?.elements.isNullOrEmpty() && prepared.outsidePage) {
                return Called.Ended(phrases.pageHandedOver(touched))
            }
            val extras = PromptExtras(prepared.apps, now = java.time.LocalDateTime.now(), followUp = mode == Mode.ANSWER, stepsOnly = mode == Mode.STEPS, knowledge = mode == Mode.FIRST && Asking.aboutTheWorld(text), question = prepared.question, replan = mode == Mode.REPLAN, history = history, recovery = recovery, plainStart = plainStart, device = device)
            fun read(answer: kotlinx.serialization.json.JsonObject): DecodedReply? = when (val parsed = ModelReplyParser.parse(answer)) {
                is ParseResult.Rejected -> null.also { rejected(parsed.error) }
                is ParseResult.Ok -> ReplyDecoder(masking, prepared.snapshot, prepared.sentScreen, prepared.apps).decode(parsed.reply)
            }
            var answer = when (val outcome = insist(prepared.request, extras, began)) {
                is CloudOutcome.Failed -> return Called.Ended(sentence(outcome.failure), outcome.failure)
                is CloudOutcome.Answer -> outcome.result
            }
            var read = read(answer)
            // An answer that breaks the form is no answer: it is asked for once more (a running job counts these itself).
            if (mode != Mode.REPLAN && gaveUpAt <= began && (read == null || read is DecodedReply.Rejected)) {
                SafeLog.event(TAG, "unusable answer, asked again")
                (client.generate(prepared.request, extras.copy(badForm = true)) as? CloudOutcome.Answer)?.let { second ->
                    answer = second.result
                    read = read(answer)
                }
            }
            SafeLog.content(TAG) { "model mode=$mode screen=${prepared.sentScreen?.packageName} ${prepared.sentScreen?.elements?.filter { it.label.isNotEmpty() }?.joinToString(";") { "${it.id}:${it.label}" }} answer=$answer" }
            val decoded = read ?: return Called.Ended(phrases.notUnderstood(), badAnswer = true)
            return Called.Reply(
                // In the middle of a job, and when the phone's own way failed, only the steps count.
                if (mode == Mode.REPLAN || mode == Mode.STEPS) (decoded as? DecodedReply.Means)?.otherwise ?: decoded else decoded,
                PlanScreen(prepared.snapshot, prepared.sentScreen?.elements?.associate { it.id to it.label }.orEmpty()),
                nothingHidden = '[' !in prepared.request.command?.text.orEmpty(),
                guessed = decoded is DecodedReply.Answer && "[METIN_" in answer.toString(),
            )
        } finally {
            masking.clear() // forget every real value of this call
        }
    }

    /**
     * One question, put until it is answered: a chain that ended at busy models and a connection that dropped for a
     * moment are both over in a second or two. What will not change (no consent, quota) is not tried again.
     */
    private fun insist(request: AuditedRequest, extras: PromptExtras, began: Long): CloudOutcome {
        // Something else was said while the page was being read: nothing is asked, the new command need not wait for it.
        if (gaveUpAt > began) return CloudOutcome.Failed(CloudFailure.NETWORK).also { SafeLog.event(TAG, "given up before it was asked") }
        val since = clock()
        var outcome = client.generate(request, extras)
        for (rest in RETRY_AFTER_MS) {
            if (gaveUpAt >= since) return outcome
            val failure = (outcome as? CloudOutcome.Failed)?.failure ?: return outcome
            if (failure !in PASSING || clock() - since > INSIST_MS) return outcome
            // Right away the first time, unless there is no connection at all: that needs a moment.
            val wait = if (failure == CloudFailure.NETWORK) maxOf(rest, NETWORK_REST_MS) else rest
            if (wait > 0) pause?.invoke(wait)
            SafeLog.event(TAG, "asked again after $failure")
            outcome = client.generate(request, extras)
        }
        return outcome
    }

    /** The last command that got no answer at all, for a following "tekrar dene". */
    @Volatile
    private var lost: Pair<String, Long>? = null

    override fun unanswered(): Command? = lost?.takeIf { clock() - it.second <= Defaults.CONTEXT_TTL_MS }?.let { Command(it.first) }

    private class Prepared(
        val request: AuditedRequest,
        val snapshot: ScreenSnapshot,
        val sentScreen: MaskedScreen?,
        val apps: List<InstalledApp>,
        /** The app in front is one the assistant may not read, or Android hides it (no app window at all). */
        val outsidePage: Boolean,
        val question: String?,
    )

    /** Goes through everything that comes before a request once, so the first real one does not wait for it. Nothing is sent or kept. */
    fun warmUp() {
        val masking = newMasking()
        try {
            prepare(masking, "ekranı aşağı kaydır", null, null, opening = false)
        } finally {
            masking.clear()
        }
    }

    /** Masks and audits; null when anything must not leave the phone (nothing is sent then). */
    private fun prepare(masking: MaskingSession, text: String, question: String?, meanwhile: String?, opening: Boolean, withPage: Boolean = true): Prepared? {
        val currentScope = scope()
        val apps = installedApps().filter { it.packageName in currentScope.allowedPackages }
        fun line(raw: String): MaskedText? = (masking.maskCommand(raw, InputSource.SPEECH, apps.map { it.label }) as? CommandMaskResult.Masked)?.text
        // First what was said before, the command last: the screen may show the words of the command itself.
        val asked = question?.let { line(it) ?: return null }
        val before = talk().flatMap { e -> listOfNotNull(line("Kullanıcı: ${e.said}"), e.done?.let { line("Asistan: $it") }) } +
            listOfNotNull(meanwhile?.let { line("Kullanıcı iş sürerken şunu dedi: $it") })
        val t0 = clock()
        val command = when (val m = masking.maskCommand(text, inputSource(), apps.map { it.label })) {
            is CommandMaskResult.Blocked -> return null
            is CommandMaskResult.Masked -> m.text
        }
        // A question about the world goes without the page: reading it (and waiting for it to stand still) would only cost time.
        var snapshot = if (withPage) screen() else null
        // Between two pages there is no app in front for a moment; asked about that, the model starts all over.
        if (opening && pause != null) repeat(MAX_LOOKS) {
            if (snapshot?.frontPackage() == null) {
                pause.invoke(LOOK_MS)
                snapshot = screen()
            }
        }
        val t1 = clock()
        val masked = snapshot?.takeIf { withPage }?.let { now ->
            when (val s = masking.maskScreen(now, currentScope)) {
                is ScreenMaskResult.Blocked -> return null
                is ScreenMaskResult.Masked -> s.screen
            }
        }
        val t2 = clock()
        // The question goes in a note of its own, but it is looked through like everything else that leaves the phone.
        if (asked != null && masking.audit(asked, null) is AuditResult.Blocked) return null
        val request = when (val a = masking.audit(command, masked, before)) {
            is AuditResult.Passed -> a.request
            // Something in the earlier sentences may not leave the phone: the command goes without them.
            is AuditResult.Blocked -> (masking.audit(command, masked) as? AuditResult.Passed ?: return null).request
        }
        SafeLog.event(TAG, "page ${t1 - t0} ms, masked ${t2 - t1} ms, audited ${clock() - t2} ms")
        val front = snapshot?.frontPackage()
        return Prepared(request, snapshot ?: ScreenSnapshot.EMPTY, masked, apps, !currentScope.allows(front), asked?.text)
    }

    private fun toDecision(reply: DecodedReply, text: String, mode: Mode, learnable: Boolean): Decision = when (reply) {
        // A question ("en çok neyi kullanıyor") is not answered by opening the page it could be read from.
        is DecodedReply.Means -> if (mode == Mode.FIRST && reply.command != null && Asking.aboutTheWorld(text)) Decision.Means(Asking.told(reply.command, text), reply.meant, false)
        else if (mode == Mode.FIRST && reply.otherwise != null && executor != null && isLookUp(text) && reply.command?.startsWith("internetten") != true) planned(reply.otherwise.task, text)
        else if (mode == Mode.STEPS) Decision.Say(phrases.notUnderstood()) else Decision.Means(Asking.told(reply.command, text), reply.meant, learnable, reply.otherwise?.let { planned(it.task, text) as? Decision.Act })
        is DecodedReply.Answer -> Decision.Say(reply.text)
        is DecodedReply.Plan -> if (mode == Mode.FIRST && Asking.aboutTheWorld(text)) Decision.Means(Asking.lookUp(text), null, false) else planned(reply.task, text)
        is DecodedReply.CannotDo -> Decision.Say(reply.reason)
        is DecodedReply.Rejected -> Decision.Say(rejected(reply.error))
        is DecodedReply.Question ->
            if (mode == Mode.ANSWER || mode == Mode.REPLAN) {
                Decision.Say(rejected(ReplyError.NOT_EXACTLY_ONE)) // a second question is never asked (FG-06)
            } else {
                // "Size nasıl yardımcı olabilirim?": there was no job yet, so the answer is a command of its own.
                Decision.Ask(reply.text, if (asksWhatToDo(reply.text)) PendingQuestion { null } else FollowUp(text, reply.text), candidates = 0)
            }
    }

    private fun isLookUp(text: String) = LOOK_UP.containsMatchIn(TurkishText.tokens(text.substringBefore('\n')).joinToString(" "))

    private fun planned(task: PlannedTask, command: String): Decision {
        if (executor == null) return if (task.confident) onPlan(task) else confirmFirst(task)
        // FG-07 / FG-82: read back and wait for the yes (the coordinator asks: RunPlan is Medium).
        val readback = if (task.confident) phrases.confirmPlan(task.readback) else phrases.unsurePlan(task.readback)
        return Decision.Act(Action.RunPlan(task, command), certain = task.confident, readback = readback, announcement = task.readback)
    }

    /**
     * G-38: runs a confirmed plan to its end. Blocking: call on the task's worker thread, once per
     * task (one "Dur" ends it). Returns the one sentence to say when it is over.
     *
     * B5: every new plan is told what was tried and how it went. A plan that starts with a step
     * already tried on the same screen is not run; another way is asked for instead ([Recovery]:
     * scroll or another element, one page back, the Settings search). When nothing helps, or after
     * [maxTaskMs], it says where it stopped and offers "öğret".
     */
    fun run(plan: Action.RunPlan): String {
        returnsAfterRun = false
        heardMeanwhile = null
        running = true
        return try {
            work(plan)
        } finally {
            running = false
        }
    }

    private fun work(plan: Action.RunPlan): String {
        val runner = executor ?: return phrases.planNotRunnable()
        val began = clock()
        val until = began + maxTaskMs
        val job = Job().also { it.goesBack = plan.plan.goesBack }
        var task = plan.plan
        var left = stepBudget
        var replans = maxReplans
        var badAnswers = 0
        var previous: PlannedTask? = null
        var on: PlanScreen? = firstPlan?.takeIf { it.first === task }?.second
        firstPlan = null
        var firstRun = true
        job.startedIn = on?.screen?.frontPackage()
        noted?.takeIf { it.first === task }?.second?.let { found ->
            noted = null
            val steps = PlanNotes.tasksOf(found)
            val outcome = runner.run(steps, left)
            SafeLog.event(TAG, "note run: outcome=${outcome.javaClass.simpleName} done=${outcome.stepsDone} of ${steps.size}")
            when (outcome) {
                is TaskOutcome.Completed -> {
                    notes?.used(found.note)
                    returnsAfterRun = found.note.goesBack
                    return if (nothingFound()) phrases.nothingFound() else phrases.planDone()
                }
                is TaskOutcome.Stopped -> return phrases.planStopped()
                is TaskOutcome.Declined, is TaskOutcome.Refused, is TaskOutcome.HandedOver -> return outcome.message ?: phrases.planStopped()
                is TaskOutcome.NeedsUser, is TaskOutcome.BudgetExceeded, is TaskOutcome.Failed -> Unit
            }
            // The phone looks different today: the note goes, and the cloud continues from this screen.
            notes?.drop(found.note)
            left -= maxOf(1, outcome.stepsDone)
            job.startFrom(found, outcome.stepsDone)
        }
        while (true) {
            val before = previous
            val shown = on
            if (heardMeanwhile == null && !firstRun && before != null && shown != null && goalReached(task, before, shown.screen)) return finished(plan, job)
            firstRun = false
            var recovery: Recovery? = null
            // On a web page a finger is surer than an accessibility press (sliding news boxes take only that); the press is the second try.
            val again = task.steps.isNotEmpty() && job.alreadyTried(task, shown)
            val otherWay = if (again) job.otherWay(task, shown) else null
            task = otherWay ?: if (again) task else byFinger(task, shown)
            if (task.steps.isEmpty()) {
                previous = null // only a note led here; the first plan is made now
            } else if (again && otherWay == null) {
                recovery = job.nextRecovery() ?: return stuck(plan, job)
                // Nothing was opened yet, so there is no page to go back from (it would leave the app).
                if (recovery == Recovery.WENT_BACK && job.lastTouched == null) recovery = job.nextRecovery() ?: return stuck(plan, job)
                SafeLog.event(TAG, "same step again on the same screen: $recovery")
                if (recovery == Recovery.WENT_BACK) {
                    // One page back is done on the phone; no model call is needed for it.
                    val back = runner.run(listOf(TaskStep(StepPlanner.fixed(ScreenAction.Back), explore = null)), left)
                    left--
                    if (back is TaskOutcome.Stopped) return phrases.planStopped()
                    if (back is TaskOutcome.Completed) job.wentBack()
                }
                previous = null
            } else if (choosesForUser(task, shown, plan.command)) {
                SafeLog.event(TAG, "a choice the user did not name, left to them")
                return phrases.chooseYourself()
            } else if (plan.stays && task.leaves()) {
                SafeLog.event(TAG, "would leave the page it is about, not done")
                return stuck(plan, job)
            } else if (!agreesTo(task, shown, plan.command)) {
                return phrases.planStopped()
            } else if (task.steps.any { it.named == null && startsCall(it.action, shown) }) {
                // Calls have their own rule (name read back, then a yes); a plan never leads to one by itself.
                SafeLog.event(TAG, "plan wanted a call, not done", SafeLog.Level.WARN)
                return stuck(plan, job)
            } else {
                val outcome = runner.run(task.steps.map { toTaskStep(it, plan.command) }, left)
                left -= charged(task, outcome)
                job.note(task, outcome, shown)
                SafeLog.event(TAG, "plan part: steps=${task.steps.size} outcome=${outcome.javaClass.simpleName} " +
                    "problem=${(outcome as? TaskOutcome.NeedsUser)?.problem} done=${outcome.stepsDone}")
                SafeLog.content(TAG) { "plan steps: " + task.steps.joinToString { it.action.toString() } }
                when (outcome) {
                    is TaskOutcome.Completed -> if (heardMeanwhile == null && task.steps.any { it.action == ScreenAction.Done }) return finished(plan, job)
                    is TaskOutcome.NeedsUser -> if (!replannable(outcome, shown)) return outcome.message
                    is TaskOutcome.Stopped -> return phrases.planStopped()
                    else -> return outcome.message ?: phrases.planStopped()
                }
                previous = task.takeIf { outcome is TaskOutcome.Completed }
                SafeLog.event(TAG, "replan after ${outcome.javaClass.simpleName}")
            }
            while (true) {
                if (gaveUpAt >= began) return phrases.planStopped()
                if (left <= 0 || replans <= 0 || clock() >= until) return stuck(plan, job) // FG-27
                val front = if (pause != null && !TastePages.contains(job.startedIn)) (if (this.front != null) this.front.invoke() else screen()?.frontPackage()) else null
                if (TastePages.contains(front)) {
                    finished(plan, job)
                    returnsAfterRun = false // the user goes on here
                    return phrases.chooseYourself()
                }
                replans--
                val tapped = previous?.let(::counted)?.lastOrNull() is ScreenAction.Tap
                if (tapped) awaitWebPage(previous, shown?.screen)
                val meanwhile = heardMeanwhile
                val next = call(plan.command, Mode.REPLAN, job.history(), recovery, if (tapped) job.lastTouched.orEmpty() else null, meanwhile = meanwhile)
                if (heardMeanwhile == meanwhile) heardMeanwhile = null
                val unusable = (next as? Called.Ended)?.badAnswer == true ||
                    ((next as? Called.Reply)?.reply.let { it is DecodedReply.Rejected || it is DecodedReply.Means })
                // A badly formed answer is asked for once more; nothing was done with it.
                if (unusable && badAnswers++ < MAX_BAD_ANSWERS) continue
                when (next) {
                    is Called.Ended -> return if (next.failure in CONNECTION) phrases.connectionLost() else next.text
                    is Called.Reply -> when (val reply = next.reply) {
                        is DecodedReply.Plan -> {
                            if (!reply.task.confident && !confirmUnsure(reply.task)) return phrases.planStopped()
                            // One video after another was opened for "ikinci videoyu aç": the first one was meant.
                            if (tapped && opensVideo(previous, null) && opensVideo(reply.task, next.on)) return finished(plan, job)
                            on = next.on
                            job.goesBack = job.goesBack && (reply.task.goesBack || reply.task.steps.all { it.action == ScreenAction.Done })
                            task = reply.task
                        }
                        is DecodedReply.CannotDo -> return reply.reason
                        is DecodedReply.Answer -> return if (next.guessed) phrases.answerOnScreen() else reply.text
                        is DecodedReply.Means -> return phrases.planStuck(job.lastTouched)
                        // "Ne yazayım?" in the middle of a job: the job rests here, the answer goes on with it (the talk is known).
                        is DecodedReply.Question -> return reply.text
                        is DecodedReply.Rejected -> return rejected(reply.error)
                    }
                }
                break
            }
        }
    }

    private fun byFinger(task: PlannedTask, on: PlanScreen?): PlannedTask {
        if (on == null) return task
        return task.copy(steps = task.steps.map { s ->
            val tap = (s.action as? ScreenAction.Tap)?.takeIf { s.named == null } ?: return@map s
            val exact = ListTap.into(tap, on.screen)
            if (onWebPage(on.screen, exact)) s.copy(action = exact.copy(touch = true)) else if (exact !== tap) s.copy(action = exact) else s
        })
    }

    /** A search that ended with an empty page is not "istediğiniz oldu". */
    private fun nothingFound(): Boolean = screen()?.elements.orEmpty().any { e -> !e.editable && e.label?.let { it.length < 80 && NO_RESULT.containsMatchIn(TurkishText.normalize(it)) } == true }

    /** A link on a web page takes a few seconds; asked too early, the model would only press it again. */
    private fun awaitWebPage(done: PlannedTask?, before: ScreenSnapshot?) {
        val tap = done?.let(::counted)?.lastOrNull() as? ScreenAction.Tap ?: return
        if (pause == null || before == null || !onWebPage(before, tap)) return
        val size = before.elements.size
        repeat(MAX_LOOKS) {
            val now = screen() ?: return
            if (address(now) != address(before) || kotlin.math.abs(now.elements.size - size) > size / 6) return
            pause.invoke(LOOK_MS)
        }
    }

    private fun address(s: ScreenSnapshot) = s.elements.firstOrNull { it.editable && it.viewId?.contains("url") == true }?.label

    private val SETTINGS_ASKED = Regex("\\bayar(lar|i|dan)\\w*")

    private fun opensVideo(task: PlannedTask?, on: PlanScreen?): Boolean {
        val tap = task?.let(::counted)?.let { if (on == null) it.lastOrNull() else it.firstOrNull() } as? ScreenAction.Tap ?: return false
        return tr.yasliasistan.core.guide.VideoPick.isVideoName(on?.screen?.element(tap.target.id)?.label ?: tap.target.label.orEmpty())
    }

    /** A button of a phone or messaging app that calls somebody ("Geri ara", "Sesli arama"). */
    private fun startsCall(action: ScreenAction, on: PlanScreen?): Boolean {
        val ref = (action as? ScreenAction.Tap)?.target ?: return false
        if (!tr.yasliasistan.core.masking.PersonalApps.holdsPeople(ref.packageName)) return false
        val element = on?.screen?.element(ref.id)
        if (element != null && tr.yasliasistan.core.screen.SearchField.isOpener(element)) return false
        val words = TurkishText.tokens(ref.label.orEmpty())
        return words.size in 1..4 && (words.last() == "ara" || words.any { it == "call" || it == "arayin" } || words.joinToString(" ").let { "sesli ara" in it || "goruntulu ara" in it })
    }

    /** The job is done: it is written down, so the next similar command needs no call. */
    private fun finished(plan: Action.RunPlan, job: Job): String {
        val steps = job.trace
        // "müslüm gürses aç" ended with YouTube's first page and "Bitti", and was even written down as learned.
        if (steps != null && PlanNotes.onlyOpens(plan.command, steps)) {
            SafeLog.event(TAG, "only an app was opened, not called done")
            return phrases.planOnlyOpened()
        }
        // "Ayarlardan yazı tipi sayfasını aç" ended on a page of the camera: such a way is not to be learned.
        val astray = SETTINGS_ASKED.containsMatchIn(TurkishText.normalize(plan.command)) && front?.invoke()?.contains("settings") == false
        if (astray) SafeLog.event(TAG, "ended outside the settings, not written down")
        if (notes != null && steps != null && !astray) {
            val kept = notes.add(plan.command, plan.plan.readback, job.startedIn, steps, job.goesBack)
            SafeLog.event(TAG, "job noted=$kept steps=${steps.size}")
        }
        returnsAfterRun = job.goesBack
        // "Duvar kâğıdımı değiştir" ends at the page where one is chosen: that is not "istediğiniz oldu".
        return if (!job.goesBack && leavesChoice(plan.command)) phrases.chooseYourself() else if (nothingFound()) phrases.nothingFound() else phrases.planDone()
    }

    /**
     * "Yazı tipini değiştir" does not say to which one (28.12.2026: the plan picked "Gothic Bold" by itself). A touch
     * on one row of a list of choices is only made when the command names it.
     */
    private fun choosesForUser(task: PlannedTask, on: PlanScreen?, command: String): Boolean {
        val words = TurkishText.tokens(command.substringBefore('\n'))
        if (words.none { w -> OPEN_CHOICE.any(w::startsWith) }) return false
        val tap = task.steps.firstOrNull { it.action is ScreenAction.Tap && it.named == null }?.action as? ScreenAction.Tap ?: return false
        val screen = on?.screen ?: return false
        val radios = screen.elements.filter { it.role == ElementRole.RADIO }
        val row = screen.element(tap.target.id) ?: return false
        val isChoice = radios.size >= MIN_CHOICES && radios.any { r -> r.id == row.id || (r.bounds.centerY in row.bounds.top..row.bounds.bottom && r.bounds.left < row.bounds.right && r.bounds.right > row.bounds.left) }
        return isChoice && TurkishText.tokens(row.label.orEmpty()).none { l -> words.any { w -> w == l || PlanNotes.sameWord(w, l) } }
    }

    /** A setting the user did not name is changed only after a yes ([UnaskedChange]). */
    private fun agreesTo(task: PlannedTask, on: PlanScreen?, command: String): Boolean {
        val what = task.steps.firstNotNullOfOrNull { s -> (s.action as? ScreenAction.Tap)?.takeIf { s.named == null }?.let { t -> on?.screen?.let { UnaskedChange.of(t, it, command) } } } ?: return true
        SafeLog.event(TAG, "a setting the user did not name, asked first")
        return confirmer.confirm(StepConfirmRequest(Risk.MEDIUM, setOf(RiskReason.UNCERTAIN), phrases.changeSetting(what), null))
    }

    private fun leavesChoice(command: String): Boolean =
        Regex("\\b(duvar kag\\w*|tema\\w*|arka plan\\w*|yazi tip\\w*|zil ses\\w*|melodi\\w*|profil (foto|resm)\\w*)( \\w+)? (degistir|sec|ayarla|koy)\\w*").containsMatchIn(TurkishText.normalize(command.substringBefore('\n')))

    private fun stuck(plan: Action.RunPlan, job: Job): String {
        unfinished = plan.command.substringBefore('\n') to clock()
        return phrases.planStuck(job.lastTouched)
    }

    /** B5: what one running task has tried so far (memory only). */
    private class Job {
        private val tried = HashSet<String>()
        private val pressed = HashSet<String>()
        private val lines = ArrayDeque<String>()

        /** Touches by name, as the model wrote them. */
        private var names: Map<ScreenAction, String> = emptyMap()
        private var repeats = 0

        /** The job only changes something: afterwards the user is brought back. */
        var goesBack = false

        /** What really worked, for the notebook; null once a step cannot be found again by name. */
        var trace: List<NoteStep>? = emptyList()
            private set
        var startedIn: String? = null

        fun startFrom(found: PlanNotes.Found, done: Int) {
            startedIn = found.note.startsIn
            // The words that change are filled in again, so the new note finds them in the command itself.
            trace = found.note.steps.take(done).map { if (it.fromCommand && it.kind == tr.yasliasistan.core.action.ActionKind.TYPE) it.copy(text = found.slot, fromCommand = false) else it }
                .takeIf { list -> list.none { it.fromCommand } }
        }

        /** A page that was left again was a wrong turn: neither the tap nor the way back is worth noting. */
        fun wentBack() {
            val steps = trace ?: return
            trace = if (steps.lastOrNull()?.kind == tr.yasliasistan.core.action.ActionKind.TAP) steps.dropLast(1) else steps + NoteStep(tr.yasliasistan.core.action.ActionKind.BACK)
        }

        private fun trace(step: ScreenAction, on: PlanScreen?) {
            val steps = trace ?: return
            if (step == ScreenAction.Back) return wentBack()
            if (step is ScreenAction.Scroll && step.direction.vertical) return
            // Opened (again): what was tried before is not part of the way.
            if (step is ScreenAction.OpenApp) {
                trace = PlanNotes.stepOf(step, null)?.let(::listOf)
                return
            }
            val element = (step as? ScreenAction.Targeted)?.target?.let { on?.screen?.element(it.id) }
            // What a web page shows today is another page's tomorrow.
            trace = if (step is ScreenAction.Tap && on != null && onWebPage(on.screen, step)) null else PlanNotes.stepOf(step, element)?.let { steps + it }
        }

        /** The last thing really touched, as the user saw it. */
        var lastTouched: String? = null
            private set

        fun history(): List<String> = lines.mapIndexed { i, line -> "${i + 1}. $line" }

        /** Remembers the plan's first step on this screen; true when it was tried there before. */
        fun alreadyTried(task: PlannedTask, on: PlanScreen?): Boolean {
            val first = counted(task).firstOrNull() ?: return false
            if (on == null) return false
            val page = on.screen.elements.map { Triple(it.role, it.label, it.checked) }.hashCode()
            return !tried.add("${on.screen.frontPackage()}/$page/${name(first)}/${(first as? ScreenAction.Targeted)?.target?.let { if (it.id > 0) it.id else it.label }}")
        }

        /** [task] with its first press on a web page done the other way; null when it is no such press, or both were tried. */
        fun otherWay(task: PlannedTask, on: PlanScreen?): PlannedTask? {
            val tap = task.steps.firstOrNull { it.action is ScreenAction.Tap }?.takeIf { it.named == null }?.action as? ScreenAction.Tap ?: return null
            return task.takeIf { !tap.touch && on != null && onWebPage(on.screen, tap) && pressed.add("${tap.target.packageName}/${tap.target.label}") }
        }

        fun nextRecovery(): Recovery? = Recovery.entries.getOrNull(repeats++)

        fun note(task: PlannedTask, outcome: TaskOutcome, on: PlanScreen?) {
            val steps = counted(task)
            names = task.steps.mapNotNull { s -> s.named?.let { s.action to it } }.toMap()
            steps.take(outcome.stepsDone).forEach { step ->
                add(step, on, "oldu")
                trace(step, on)
                (step as? ScreenAction.Targeted)?.target?.label?.substringBefore(',')?.trim()
                    ?.takeIf { it.isNotEmpty() && it.length <= MAX_LABEL }?.let { lastTouched = it }
            }
            val problem = (outcome as? TaskOutcome.NeedsUser)?.problem ?: return
            steps.getOrNull(outcome.stepsDone)?.let { add(it, on, result(problem)) }
        }

        private fun add(step: ScreenAction, on: PlanScreen?, result: String) {
            val id = (step as? ScreenAction.Targeted)?.target?.id
            // Only what was already sent, and nothing that stands for a person or number.
            val label = (names[step] ?: id?.let { on?.sentLabels?.get(it) })?.takeIf { '[' !in it && it.length <= MAX_LABEL && it.isNotBlank() }
            lines += name(step) + (label?.let { " '$it'" } ?: "") + ": " + result
            while (lines.size > MAX_LINES) lines.removeFirst()
        }

        private fun name(step: ScreenAction): String =
            step.kind.wireName + ((step as? ScreenAction.Scroll)?.let { " ${it.direction.wireName}" } ?: "")

        private fun result(problem: StepProblem) = when (problem) {
            StepProblem.NOT_FOUND -> "öge bulunamadı"
            StepProblem.NO_REACTION -> "ekran değişmedi"
            StepProblem.UNEXPECTED_PAGE -> "beklenmeyen sayfa açıldı, geri dönüldü"
            StepProblem.SCREEN_CHANGED -> "yapılmadı, sayfa değişmişti"
            StepProblem.UNEXPECTED_WINDOW -> "yapılmadı, araya başka pencere girdi"
        }

        private companion object {
            const val MAX_LINES = 8
            const val MAX_LABEL = 40
        }
    }

    /**
     * U-4 (root cause of "Bağlantılar'a dokundu, sonra 'Ekran değişti' deyip durdu"): a plan's later
     * steps name elements of the screen the plan was made on. Once one of its own steps opened a new
     * page ([TaskOutcome.stepsDone] > 0), those steps are stale and the task runner reports
     * SCREEN_CHANGED; that is the plan's own progress, so a new plan is made on the fresh screen. A
     * change before any step of this part was done is still the user's (NFG-07): the task ends.
     */
    private fun replannable(outcome: TaskOutcome.NeedsUser, shown: PlanScreen?): Boolean =
        outcome.problem in REPLANNABLE || (outcome.problem == StepProblem.SCREEN_CHANGED && (outcome.stepsDone > 0 || stillThere(outcome, shown)))

    /** The same app is in front: its own page went on loading or refreshed itself, nobody left it. */
    private fun stillThere(outcome: TaskOutcome.NeedsUser, shown: PlanScreen?): Boolean {
        val front = outcome.screen?.frontPackage() ?: return false
        return front == shown?.screen?.frontPackage()
    }

    /**
     * G-38 device finding ("Karanlık modu kapat" kept tapping "Aydınlık" until the re-plan limit):
     * the goal is visibly reached, so a new plan is not run, when its first step taps an option that
     *  - is a radio button already selected (tapping it again changes nothing), or
     *  - is checkable (radio/switch row) and was just tapped by the previous, completed part:
     *    tapping it again would at best do nothing and at worst switch it back.
     * Ordinary buttons ("İleri" on every page of a wizard) are never treated this way.
     */
    private fun goalReached(task: PlannedTask, previous: PlannedTask, screen: ScreenSnapshot): Boolean {
        val tap = task.steps.firstOrNull()?.action as? ScreenAction.Tap ?: return false
        val element = screen.elements.firstOrNull { it.id == tap.target.id && it.label == tap.target.label } ?: return false
        if (!element.checkable) return false
        val alreadySelected = element.role == ElementRole.RADIO && element.checked
        val repeated = previous.steps.any { step ->
            val t = (step.action as? ScreenAction.Tap)?.target
            t != null && t.label != null && t.label == tap.target.label && t.role == tap.target.role
        }
        if (!alreadySelected && !repeated) return false
        SafeLog.event(TAG, "goal reached: new plan would tap a checkable option again (selected=$alreadySelected repeat=$repeated)")
        return true
    }

    /** FG-82 mid-task: an unsure new plan runs only after the user's explicit yes. */
    private fun confirmUnsure(task: PlannedTask): Boolean =
        confirmer.confirm(StepConfirmRequest(Risk.MEDIUM, setOf(RiskReason.UNCERTAIN), phrases.unsurePlan(task.readback), null))

    /** Screen actions a part of the task used, as the task runner counts them (at least one). */
    private fun charged(task: PlannedTask, outcome: TaskOutcome): Int {
        val used = if (outcome is TaskOutcome.Completed) {
            counted(task).size
        } else {
            outcome.stepsDone + 1
        }
        return maxOf(1, used)
    }

    /**
     * Element ids come from the screen the plan was made on; no blind search scrolls. The step's
     * result page is derived from the action (G-22); the model's free-text expectation is not trusted.
     */
    private fun toTaskStep(step: PlannedStep, command: String) = if (step.named != null && step.action is ScreenAction.TypeText) {
        TaskStep(NamedTap.Typing(step.action.text), explore = null, name = "yazı alanı", verify = false, patienceMs = 2_500)
    } else if (step.named != null && NamedTap.isSearch((step.action as ScreenAction.Tap).target.label.orEmpty())) {
        TaskStep(InAppSearch.Opener(null), explore = null, name = "arama", verify = false, patienceMs = 2_500)
    } else if (step.named != null) {
        TaskStep(NamedTap((step.action as ScreenAction.Tap).target.label.orEmpty(), command), explore = tr.yasliasistan.core.action.ScrollDirection.DOWN, name = step.action.target.label, verify = false)
    } else TaskStep(
        StepPlanner.fixed(step.action), explore = null,
        // A tap may rightly lead into another app (a link, the file picker): the new screen is judged by the
        // next plan. Whether the assistant may touch that app is checked again there.
        verify = step.action !is ScreenAction.Tap,
    )

    /**
     * G-28 (FG-82): a low-confidence plan never turns into actions by itself; only an explicit yes
     * (V-12 "evet / onaylıyorum") hands it on. "Hayır" or a soft "tamam" ends it with nothing done;
     * any other reply is a new command. The answer never yields another question (FG-06).
     */
    private fun confirmFirst(task: PlannedTask): Decision = Decision.Ask(
        phrases.unsurePlan(task.readback),
        PendingQuestion { answer ->
            when (ConfirmationParser.parse(answer.raw, phrases.unsurePlan(task.readback))) {
                ConfirmationParser.Answer.YES, ConfirmationParser.Answer.SOFT_YES -> onPlan(task)
                ConfirmationParser.Answer.NO -> Decision.Say(phrases.planDeclined())
                ConfirmationParser.Answer.UNCLEAR -> null
            }
        },
        candidates = 0,
    )

    /** The user's answer goes back with the original command and the question, masked again. */
    private inner class FollowUp(private val original: String, private val question: String) : PendingQuestion {
        override fun answer(command: Command): Decision? {
            val text = "$original\nSoru: $question\nCevap: ${command.raw}"
            val c = call(text, Mode.ANSWER)
            // Asked again although it had its answer: the words were no answer but a wish of their own.
            if ((c as? Called.Reply)?.reply is DecodedReply.Question && command.tokens.size >= 2) return null
            return decided(c, text, Mode.ANSWER)
        }
    }

    private fun asksWhatToDo(question: String): Boolean {
        val words = TurkishText.tokens(question)
        return words.any { it.startsWith("yardimci") } ||
            (words.any { it == "ne" } && words.any { it.startsWith("yapmami") || it.startsWith("yapayim") || it.startsWith("yapabilirim") })
    }

    private fun rejected(error: ReplyError): String {
        SafeLog.event(TAG, "answer rejected: $error")
        return phrases.notUnderstood()
    }

    private fun sentence(failure: CloudFailure): String = when (failure) {
        CloudFailure.NO_CONSENT -> phrases.noConsent()
        CloudFailure.NOT_CONFIGURED -> phrases.notConfigured()
        CloudFailure.QUOTA_EXHAUSTED -> phrases.quotaExhausted()
        CloudFailure.UNAUTHORIZED -> phrases.unauthorized()
        CloudFailure.BAD_RESPONSE -> phrases.notUnderstood()
        CloudFailure.RATE_LIMITED, CloudFailure.UNAVAILABLE, CloudFailure.NETWORK, CloudFailure.TIMEOUT,
        CloudFailure.REQUEST_REJECTED -> phrases.unavailable()
    }

    private companion object {
        const val TAG = "LanguageModel"

        fun onWebPage(s: ScreenSnapshot, tap: ScreenAction.Tap): Boolean = tap.target.bounds.let { spot ->
            s.elements.any { it.role == ElementRole.WEB && spot.centerY in it.bounds.top..it.bounds.bottom && spot.centerX in it.bounds.left..it.bounds.right }
        }

        /** At most this often a page that is still opening is looked at again. */
        const val MAX_LOOKS = 4
        const val LOOK_MS = 600L

        val NO_RESULT = Regex("\\b(sonuc|oge|esleseme?n?) (bulunamadi|yok)\\b|\\bhicbir (sonuc|sey) bulunamadi|^no results")
        val OPEN_CHOICE = listOf("degis", "sec", "baska", "farkli", "yenile")
        const val MIN_CHOICES = 3

        /** The words of a message inside our own question. */
        val QUOTED = Regex("\"[^\"]*\"")

        /** Badly formed answers asked for again in one task. */
        const val MAX_BAD_ANSWERS = 1

        val LOOK_UP = Regex("\\b(hangi|kac|ne kadar|ne zaman|kim|neler|var mi)\\b")

        /** Something in the phone is to be looked up by the user; not "doktorunuza sorabilirsiniz". */
        val PUTS_OFF = Regex("\\b(ayarlar|uygulama|bolum|sayfa|menu|ekran)\\w*\\b.*\\b(bakabilir|ogrenebilir|gorebilir|kontrol edebilir|inceleyebilir|ulasabilir|yapabilir|silebilir)(siniz|sin)\\b|\\bbu (konuda|islemi) .*(yardimci olam|yapam)\\w*$")

        /** With "numara" in the same question: it asks about the screen, not about the wish. */
        val SCREEN_WORDS = listOf("satir", "oge", "menu", "secene", "bolum")

        /** Rests before the second and the third try. */
        val RETRY_AFTER_MS = longArrayOf(0, 900)
        const val NETWORK_REST_MS = 700L

        /** After this long no further try begins. */
        const val INSIST_MS = 9_000L

        /** Failures that are often over a moment later. */
        val PASSING = setOf(CloudFailure.NETWORK, CloudFailure.TIMEOUT, CloudFailure.UNAVAILABLE, CloudFailure.BAD_RESPONSE)
        val KEPT = PASSING + setOf(CloudFailure.RATE_LIMITED, CloudFailure.QUOTA_EXHAUSTED)

        val CONNECTION = setOf(CloudFailure.NETWORK, CloudFailure.TIMEOUT, CloudFailure.UNAVAILABLE)

        /** The steps that touch the screen, as the task runner counts them. */
        fun counted(task: PlannedTask): List<ScreenAction> =
            task.steps.map { it.action }.filter { it !is ScreenAction.Wait && it !is ScreenAction.HandOver && it != ScreenAction.Done }

        /**
         * G-38: mismatches that a new plan on the fresh screen may fix. A screen the user changed
         * (NFG-07: the user has the last word) or an unknown pop-up (G-28) ends the task instead.
         */
        val REPLANNABLE = setOf(StepProblem.NOT_FOUND, StepProblem.NO_REACTION, StepProblem.UNEXPECTED_PAGE)
    }
}
