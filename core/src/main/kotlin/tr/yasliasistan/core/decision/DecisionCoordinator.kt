package tr.yasliasistan.core.decision

import tr.yasliasistan.core.Defaults
import tr.yasliasistan.core.context.ConversationContext
import tr.yasliasistan.core.context.ExplainPhrases
import tr.yasliasistan.core.context.FollowUpCommands
import tr.yasliasistan.core.context.Meaning
import tr.yasliasistan.core.context.Reason
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.dialog.DialogEvent
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.risk.AppPolicy
import tr.yasliasistan.core.risk.AppVerdict
import tr.yasliasistan.core.risk.Risk
import tr.yasliasistan.core.risk.RiskAssessor

/** Words with which something to hear, see or open is really asked for. */
private object ReachWords {
    private val ASKS = Regex("^(ac|acar|acsana|cal|calar|calsana|ara|arat|bul|goster|izle|dinle|oynat|koy|degistir|baska|siradaki|sonraki|dinlemek|izlemek|istiyorum)\\w{0,3}$")
    fun asksToPlay(w: String) = ASKS.matches(w)
}

/** Words with which somebody is asked or told something. */
private object AddressedWords {
    private val QUESTION = Regex("^(kac\\w*|ne|nedir|neden|niye|nicin|nasil\\w*|nerede\\w*|nerde\\w*|nereye|kim\\w*|hangi\\w*|mi|mu|midir|mudur)$")
    fun isDeed(w: String) = tr.yasliasistan.core.clarify.CommandWords.isVerbOf(
        w, "indir", "yukle", "kur", "guncelle", "sil", "kaldir", "ara", "bul", "gonder", "paylas", "yaz", "oynat", "cal", "izle", "dinle", "degistir", "ayarla", "kapat", "goster", "oku", "ekle", "cikar", "tasi", "kaydet", "begen", "cevir", "hesapla",
    )
    fun any(t: List<String>) = t.any { QUESTION.matches(it) || isDeed(it) || tr.yasliasistan.core.clarify.CommandWords.isVerbOf(it, "ac", "soyle", "anlat", "yap", "git", "gec") }
}

/**
 * Connects the [DecisionEngine] to the dialog machine (PLAN G-10).
 *
 * Host usage (G-11): on `DialogEffect.Decide` send [decide]'s result back to the dialog session;
 * on `DialogEffect.Execute` run [takeAction]; on `DialogEffect.SessionStarted` call [reset].
 *
 * Confirmation follows the risk level (student's Table 3): a certain, Low-risk action is announced
 * and done at once (FG-71, [DialogEvent.Proceeding]), also an uncertain one unless it is hard to undo (28.12.2026);
 * Medium/High risk gets the one-sentence readback question first (FG-07, FG-72, FG-73, [DialogEvent.Understood]).
 */
class DecisionCoordinator(
    private val engine: DecisionEngine,
    private val phrases: DecisionPhrases,
    private val risk: RiskAssessor = DefaultRiskAssessor,
    private val maxSpokenOptions: Int = Defaults.MAX_SPOKEN_OPTIONS,
    /**
     * G-39 short-term context ("neden?", "tekrar", "onu da ara", indirect phrases). On by default
     * when [phrases] also supplies the explanation sentences; it outlives [reset] (see the class).
     */
    private val context: ConversationContext? =
        (phrases as? ExplainPhrases)?.let { ConversationContext(it, risk = risk) },
    /**
     * G-24 bank / payment block (FG-78, KD-02): a decision that would open or use a bank app becomes
     * a spoken refusal, whatever layer produced it. Opening other apps from the launcher stays
     * allowed; acting inside an app is gated by the executor's allowlist (FG-60).
     */
    private val apps: AppPolicy = AppPolicy(),
    /** Puts a misheard command word right when no rule understood the sentence; null = off. */
    private val repair: tr.yasliasistan.core.clarify.CommandRepair? = null,
    /** The cloud, for an answer nobody understood and for a job the phone's own way could not do; null = off. */
    private val cloud: Interpreter? = null,
) {
    /** Sentences in a row that led to nothing: the third one ends the listening, so a television cannot keep it up. */
    private var lost = 0

    /** The user's own words behind the last decision (memory only). */
    @Volatile
    private var lastSaid = ""

    /** What to write down once the job this phrase led to is really started. */
    private var toLearn: Pair<Command, Meaning>? = null

    @Volatile
    private var pendingChoice: List<Action>? = null
    @Volatile
    private var pendingQuestion: PendingQuestion? = null
    private var questions = 0

    /** The second job of a sentence whose first one still needs an answer from the user. */
    private var afterAnswer: String? = null
    private var decidedId: Int? = null
    private var decidedAction: Action? = null

    fun decide(requestId: Int, transcript: String, partialOnly: Boolean = false): DialogEvent =
        decideTraced(requestId, transcript, partialOnly).event

    /**
     * The dialog event for a command plus the layer that answered it (metrics, G-18).
     * [unnecessaryQuestion]: a "which one?" question with a single candidate (FG-102, DEG-31).
     */
    data class Traced(
        val event: DialogEvent,
        val source: DecisionSource,
        val unnecessaryQuestion: Boolean = false,
        /** For a job that is asked about first: said after the "yes" when it takes a while. */
        val announcement: String? = null,
    )

    /**
     * [partialOnly]: the transcript is the recognizer's unconfirmed partial text, so even a certain,
     * Low-risk action is read back and asked first (NFG-18; UD-1 Ö-1).
     */
    @Synchronized
    fun decideTraced(requestId: Int, transcript: String, partialOnly: Boolean = false, alternatives: List<String> = emptyList()): Traced {
        val later = afterAnswer
        afterAnswer = null
        if (later != null && (pendingQuestion != null || pendingChoice != null)) {
            val answered = decideOne(requestId, transcript, partialOnly, alternatives)
            return when (val e = answered.event) {
                is DialogEvent.Proceeding -> answered.copy(event = e.copy(more = DialogEvent.More(then = later)))
                is DialogEvent.Understood -> answered.copy(event = e.copy(more = DialogEvent.More(then = later)))
                is DialogEvent.Replied -> answered.also { if (e.expectsAnswer) afterAnswer = later }
                else -> answered
            }
        }
        val parts = if (partialOnly || pendingQuestion != null || pendingChoice != null) null else partsOf(transcript)
        if (parts == null) return decideOne(requestId, transcript, partialOnly, alternatives)
        SafeLog.event(TAG, if (parts.then == null) "one job in two halves" else "two jobs in one sentence")
        val first = decideOne(requestId, parts.first, partialOnly = false, alternatives = emptyList())
        val then = parts.then ?: return first
        return when (val e = first.event) {
            is DialogEvent.Proceeding -> first.copy(event = e.copy(more = DialogEvent.More(then = then)))
            is DialogEvent.Understood -> first.copy(event = e.copy(more = DialogEvent.More(then = then)))
            is DialogEvent.Replied -> if (e.expectsAnswer) first.also { afterAnswer = then } else decideTraced(requestId, then).let { it.copy(event = after(e.text, it.event)) }
            else -> first
        }
    }

    private fun partsOf(said: String) = tr.yasliasistan.core.clarify.TwoJobs.of(said) { byRules(Command(it))?.first?.decision }

    /** The first half was only a question: its answer is told together with what the second half gives. */
    private fun after(answer: String, event: DialogEvent): DialogEvent {
        fun joined(m: DialogEvent.More) = m.copy(answered = listOfNotNull(answer, m.answered).joinToString(" "))
        return when (event) {
            is DialogEvent.Proceeding -> event.copy(more = joined(event.more))
            is DialogEvent.Understood -> event.copy(more = joined(event.more))
            is DialogEvent.Replied -> event.copy(text = answer + " " + event.text)
            else -> event
        }
    }

    private fun decideOne(requestId: Int, transcript: String, partialOnly: Boolean, alternatives: List<String>): Traced {
        val command = Command(transcript)
        val others = alternatives.filter { it.isNotBlank() && it != transcript }.map(::Command)
        toLearn = null
        lastSaid = transcript
        context?.talk?.said(transcript)
        if (FollowUpCommands.isWrong(command.tokens)) return misunderstood(requestId)
        // G-39: "neden?" explains the last answer; an open question stays open for its answer.
        context?.explanation(command)?.let { text ->
            val open = pendingQuestion != null || pendingChoice != null
            return Traced(DialogEvent.Replied(requestId, text, expectsAnswer = open), DecisionSource.RULE)
        }
        val choice = pendingChoice
        val question = pendingQuestion
        pendingChoice = null
        pendingQuestion = null
        var reason: Reason = Reason.Direct
        val newCommand = { decideNew(command, others).also { reason = it.second }.first }
        val sourced = if (question != null) {
            // The answer to the one clarification question; null = it was a new command instead.
            (question.answer(command) ?: others.firstNotNullOfOrNull(question::answer))?.let { SourcedDecision(limited(it), DecisionSource.RULE) }
                ?: newCommand()
        } else if (choice == null) {
            newCommand()
        } else {
            when (val answer = ChoiceResolver.resolve(command, choice)) {
                // An explicit pick from the offered names is certain; the choice resolver is an on-device rule.
                is ChoiceResolver.Result.Picked -> SourcedDecision(Decision.Act(answer.action, certain = true), DecisionSource.RULE)
                ChoiceResolver.Result.Rejected ->
                    return Traced(DialogEvent.Replied(requestId, phrases.cancelled(), false), DecisionSource.RULE)
                ChoiceResolver.Result.NotAnAnswer -> newCommand() // A new command instead.
            }
        }
        val decision = bankGuarded(counted(command, settled(command, sourced.decision))).let {
            // While a song plays, words nobody understands are most likely the song's.
            if (it == Decision.CannotDo && context?.playing() == true) Decision.Means(null, Meant.NOT_FOR_ME, learnable = false) else it
        }
        lost = if (decision == Decision.CannotDo) lost + 1 else 0
        questions = if (decision is Decision.Ask) questions + 1 else 0
        context?.record(decision, reason)
        context?.talk?.reword(decision)
        val unnecessary = (decision is Decision.Ask && decision.candidates == 1) ||
            (decision is Decision.Choose && decision.options.size < 2)
        return Traced(toEvent(requestId, decision, partialOnly), sourced.source, unnecessary, (decision as? Decision.Act)
            // Choosing photos begins with its own sentence about what to do.
            ?.takeUnless { it.action is Action.SendPhoto }?.let { it.announcement ?: announcement(it.action) })
    }

    /**
     * The words said to an open yes/no question that are neither yes nor no. First the phone's own rules: a whole
     * new command replaces the question. Then the cloud, which knows the question; its "yes" counts for harmless
     * jobs only, anything that reaches another person is asked once more.
     */
    @Synchronized
    fun decideAnswer(requestId: Int, transcript: String, question: String, alternatives: List<String> = emptyList()): Traced {
        val command = Command(transcript)
        val others = alternatives.filter { it.isNotBlank() && it != transcript }.map(::Command)
        others.map { ConfirmationParser.parse(it.raw, question) }.firstOrNull { it == ConfirmationParser.Answer.YES || it == ConfirmationParser.Answer.NO }?.let {
            return Traced(DialogEvent.AnswerRead(requestId, it == ConfirmationParser.Answer.YES), DecisionSource.RULE)
        }
        val instead = ConfirmationParser.insteadOf(transcript)?.let(::Command)
        understood(instead ?: command, others)?.takeIf { isSure(it) || it.first.decision is Decision.Ask }?.let { (sourced, reason) ->
            context?.talk?.said(transcript)
            val decision = bankGuarded(sourced.decision)
            context?.record(decision, reason)
            return Traced(toEvent(requestId, decision, partialOnly = false), sourced.source)
        }
        if (instead != null || ConfirmationParser.parse(transcript, question) == ConfirmationParser.Answer.NO) return Traced(DialogEvent.AnswerRead(requestId, false), DecisionSource.RULE)
        val harmless = decidedAction?.let { risk.assess(it) == Risk.LOW } == true
        // An odd answer understood before needs no internet the second time.
        context?.answerMeant(command)?.let { yes ->
            SafeLog.event(TAG, "learned answer")
            return Traced(DialogEvent.AnswerRead(requestId, if (yes && !harmless) null else yes), DecisionSource.RULE)
        }
        val read = cloud?.answer(command, question)
        if (read is Decision.Means && read.learnable && (read.meant == Meant.YES || read.meant == Meant.NO)) context?.learnAnswer(command, read.meant == Meant.YES)
        return when (val d = read) {
            is Decision.Means -> when {
                d.meant == Meant.NO -> Traced(DialogEvent.AnswerRead(requestId, false), DecisionSource.LLM)
                d.meant == Meant.YES -> Traced(DialogEvent.AnswerRead(requestId, if (harmless) true else null), DecisionSource.LLM)
                d.command != null -> byRules(Command(d.command))?.let { (sourced, reason) ->
                    val decision = bankGuarded(sourced.decision)
                    context?.record(decision, reason)
                    Traced(toEvent(requestId, decision, partialOnly = false), DecisionSource.LLM)
                }
                else -> null
            }
            else -> null
        } ?: Traced(DialogEvent.AnswerRead(requestId, null), DecisionSource.NONE)
    }

    /** "Yanlış anladın": the phrase learned last is forgotten and the user is asked. */
    private fun misunderstood(requestId: Int): Traced {
        context?.forgetLearned()
        pendingChoice = null
        pendingQuestion = PendingQuestion { null } // whatever comes now is a new command
        return Traced(DialogEvent.Replied(requestId, WRONG, expectsAnswer = true), DecisionSource.RULE)
    }

    /** Turns "it means ..." into what the phone does; a job the phone does not know after all gets steps from the cloud. */
    private fun settled(command: Command, decision: Decision): Decision {
        if (decision !is Decision.Means) return decision
        if (decision.meant == Meant.NOT_FOR_ME) {
            // With nothing playing, a question or an order was said to us: it is never passed over in silence.
            return if (context?.playing() != true && AddressedWords.any(command.tokens)) Decision.CannotDo else decision
        }
        decision.meant?.relation?.let { r ->
            val act = context?.related(r)
            if (act != null) {
                if (decision.learnable) toLearn = command to Meaning.Related(r)
                return act
            }
        }
        // A line of the song that is playing must not start another one.
        if (context?.playing() == true && decision.command != null && command.tokens.none(ReachWords::asksToPlay)) {
            val a = (byRules(Command(decision.command))?.first?.decision as? Decision.Act)?.action
            if (a is DailyAction.Play || a is DailyAction.Search || a is Action.OpenApp) return Decision.Means(null, Meant.NOT_FOR_ME, learnable = false)
        }
        val known = decision.command?.let { text -> byRules(Command(text))?.first?.decision?.let { text to it } }
        if (known != null && known.second !is Decision.CannotDo && !losesThePage(command, known.second)) {
            val act = known.second as? Decision.Act
            if (decision.learnable && act != null && act.certain && risk.assess(act.action) == Risk.LOW) toLearn = command to Meaning.Same(known.first)
            return known.second
        }
        val steps = decision.otherwise ?: cloud?.plan(command)
        return if (steps == null || steps is Decision.Means) Decision.CannotDo else steps
    }

    /** "Klavye ayarlarının olduğu sayfayı aç" is not "ayarları aç": the front page of the settings is never what was asked for. */
    private fun losesThePage(command: Command, known: Decision): Boolean {
        val app = ((known as? Decision.Act)?.action as? Action.OpenApp)?.app ?: return false
        if (!tr.yasliasistan.core.llm.PlanNotes.opensOnly(command.raw, app.label)) return false
        // "Subway Surf indir" is not "Play Store'u aç" either; only "hesap makinesi lazım" is the app itself.
        return app.packageName == SETTINGS_APP || command.tokens.any(AddressedWords::isDeed)
    }

    /** "İptal et", "kapat" right after an alarm, a song or a switch: it belongs to that job, not to the assistant. */
    fun takesBack(text: String): Boolean = context?.takesBack(Command(text)) == true

    /** "Liva" - "durdur": something plays and no question of ours is open, so the sound is meant. */
    fun stopsSound(text: String): Boolean = pendingQuestion == null && pendingChoice == null && context?.stopsSound(Command(text)) == true

    /** "Bir tık daha", "şunu da yaz": goes on with the job done last (or still running), so that one is finished first. */
    fun goesOn(text: String): Boolean = context?.goesOn(Command(text)) == true

    /** The sentence said at the end of a job, for understanding the next one. */
    fun finished(text: String?) {
        if (text != null) context?.talk?.done(text)
    }

    /**
     * The phone's own way of [action] failed: the cloud may know another one. Only for jobs on this phone that
     * reach nobody; every step is still rated and asked about like any other. Blocking.
     */
    fun rescue(action: Action, said: String = lastSaid): Action.RunPlan? {
        if (action is Action.RunPlan || action is Action.CallContact || action is Action.MessageContact || action is Action.SendPhoto || action is DailyAction.CallNumber ||
            action is DailyAction.Teach || action == DailyAction.Emergency || risk.assess(action) != Risk.LOW
        ) return null
        // A button of the page in front is nowhere else: no other app is opened to look for it.
        val stays = (action is DailyAction.Press && action.deed.ofThePage) || action is DailyAction.OpenNth || action is DailyAction.SetPlayer
        return ((cloud?.plan(Command(said)) as? Decision.Act)?.action as? Action.RunPlan)?.takeIf { it.plan.confident && !(stays && it.plan.leaves()) }?.copy(stays = stays)?.also { SafeLog.event(TAG, "own way failed, the cloud's way is tried") }
    }

    /**
     * B4: [text] heard while a job runs is a command the device rules know for certain (then the old
     * job gives way). Nothing is remembered and nothing leaves the phone. While we are only [thinking],
     * naming a person or half a command counts too: nothing is broken off yet.
     * Like the other quick looks it takes no lock: the decision that runs may wait seconds for the internet.
     */
    fun isCertainCommand(text: String, thinking: Boolean = false): Boolean {
        val decision = byRules(Command(text))?.first?.decision
        if (thinking && decision is Decision.Ask) return true
        val act = decision as? Decision.Act ?: return false
        return act.certain && (act.action as? DailyAction.Teach)?.goal == null
    }

    /** What becomes of words said while steps are being done on the screen. */
    enum class Meanwhile {
        /** A new command: the running job gives way. */
        INSTEAD,

        /** A question the phone answers itself: right after the job. */
        AFTERWARDS,

        /** A hint for the running job ("öteki", "biraz aşağıda", "geri dön"). */
        FOR_THE_JOB,
    }

    fun meanwhile(text: String): Meanwhile {
        val decision = byRules(Command(text))?.first?.decision
        if (decision is Decision.Say) return Meanwhile.AFTERWARDS
        val act = (decision as? Decision.Act)?.takeIf { it.certain } ?: return Meanwhile.FOR_THE_JOB
        val a = act.action
        val onThisPage = a is DailyAction.ScrollPage || a is DailyAction.Press || a is DailyAction.OpenNth || (a as? DailyAction.Move)?.move == PhoneMove.BACK || a is DailyAction.Teach
        return if (onThisPage) Meanwhile.FOR_THE_JOB else Meanwhile.INSTEAD
    }

    /** [text] is a whole command that does no harm (or a question the phone answers itself): no more words need be waited for. */
    fun isWholeAndHarmless(text: String): Boolean {
        if (pendingQuestion != null || pendingChoice != null) return false
        return when (val d = byRules(Command(text))?.first?.decision) {
            is Decision.Say -> true
            is Decision.Act -> d.certain && d.action !is DailyAction.Teach && d.action !is DailyAction.Note && risk.assess(d.action) == Risk.LOW
            else -> partsOf(text)?.then?.let(::isWholeAndHarmless) == true
        }
    }

    /**
     * A new command with its G-39 context: "tekrar" reuses the last action; a command with filled-in
     * references is tried on the rules only, otherwise the user's own words go through all layers.
     */
    private fun decideNew(command: Command, others: List<Command>): Pair<SourcedDecision, Reason> {
        if (tr.yasliasistan.core.context.ContextWords.isTryAgain(command.tokens)) cloud?.unanswered()?.let {
            SafeLog.event(TAG, "the unanswered command is asked again")
            return engine.resolve(it) to Reason.Direct
        }
        context?.corrected(command.raw)?.let { text ->
            SafeLog.event(TAG, "put right by the user")
            val wanted = Command(text)
            context.forgetLearned()
            return understood(wanted, emptyList()) ?: (engine.resolve(wanted) to Reason.Direct)
        }
        understood(command, others)?.let { return it }
        val ctx = context ?: return engine.resolve(command) to Reason.Direct
        return when (val prepared = ctx.prepare(command)) {
            is ConversationContext.Prepared.Ready -> SourcedDecision(prepared.decision, DecisionSource.RULE) to prepared.reason
            is ConversationContext.Prepared.Decide ->
                if (prepared.rewritten) {
                    byOwnWords(command, prepared)?.let { it to prepared.reason } ?: engine.resolveByRules(prepared.command)?.let { it to prepared.reason }
                        ?: (engine.resolve(command) to Reason.Direct)
                } else {
                    engine.resolve(prepared.command) to prepared.reason
                }
        }
    }

    /**
     * The recognizer's first guess is not always the right one ("akşam 800'e kurduğun alarmı kapat", then
     * "akşam 8'e ..."). When the rules are not sure of it, the other guesses are tried, and last the sentence
     * with a misheard word put right. Only the phone's own rules read them; the cloud never does.
     */
    private fun understood(command: Command, others: List<Command>): Pair<SourcedDecision, Reason>? {
        val first = byRules(command)
        if (isSure(first)) return first?.let { betterLabel(it, others) }
        val rest = others.mapNotNull(::byRules)
        rest.firstOrNull(::isSure)?.let {
            SafeLog.event(TAG, "another guess of the recognizer fits")
            return it
        }
        if (first != null) return first
        rest.firstOrNull()?.let { return it }
        val repaired = repair?.repair(command)?.let(::byRules) ?: return null
        SafeLog.event(TAG, "a misheard word was put right")
        // A changed sentence is done at once only when nothing can go wrong.
        val act = repaired.first.decision as? Decision.Act ?: return repaired
        if (!risk.assess(act.action).needsConfirmation) return repaired
        return repaired.first.copy(decision = Decision.Act(act.action, certain = false, readback = act.readback, announcement = act.announcement)) to repaired.second
    }

    /** "İlacımı" was heard as "şey yap elizcimi" in the first guess; another guess of the same job may have the word right. */
    private fun betterLabel(d: Pair<SourcedDecision, Reason>, others: List<Command>): Pair<SourcedDecision, Reason> {
        fun labelOf(a: Action?) = (a as? DailyAction.StartTimer)?.label ?: (a as? DailyAction.SetAlarm)?.label
        fun bare(a: Action?) = (a as? DailyAction.StartTimer)?.copy(label = null) ?: (a as? DailyAction.SetAlarm)?.copy(label = null)
        val mine = (d.first.decision as? Decision.Act)?.action ?: return d
        val label = labelOf(mine) ?: return d
        if (tr.yasliasistan.core.clarify.TimeIntents.isUsualReminder(label)) return d
        return others.asSequence().mapNotNull(::byRules).firstOrNull { o ->
            val a = (o.first.decision as? Decision.Act)?.action
            bare(a) == bare(mine) && labelOf(a)?.let(tr.yasliasistan.core.clarify.TimeIntents::isUsualReminder) == true
        } ?: d
    }

    private fun isSure(d: Pair<SourcedDecision, Reason>?): Boolean = when (val decision = d?.first?.decision) {
        is Decision.Act -> decision.certain
        is Decision.Say -> true
        else -> false
    }

    private fun byRules(command: Command): Pair<SourcedDecision, Reason>? {
        val ctx = context ?: return engine.resolveByRules(command)?.let { it to Reason.Direct }
        return when (val prepared = ctx.prepare(command)) {
            is ConversationContext.Prepared.Ready -> SourcedDecision(prepared.decision, DecisionSource.RULE) to prepared.reason
            is ConversationContext.Prepared.Decide -> (byOwnWords(command, prepared) ?: engine.resolveByRules(prepared.command))?.let { it to prepared.reason }
        }
    }

    /** A phrase is learned because no rule knew it; a rule that came with a later version of the app knows better. */
    private fun byOwnWords(command: Command, prepared: ConversationContext.Prepared.Decide): SourcedDecision? =
        if (!prepared.learned) null else engine.resolveByRules(command)?.takeIf { (it.decision as? Decision.Act)?.certain == true }

    /**
     * G-24: no action in a bank / payment app. An action on one becomes the spoken refusal; bank apps
     * are dropped from a choice (one left: asked first as an uncertain match; none left: refusal).
     */
    private fun bankGuarded(decision: Decision): Decision = when (decision) {
        is Decision.Act -> bankApp(decision.action)?.let { Decision.Say(phrases.bankBlocked(it.label)) } ?: decision
        is Decision.Choose -> {
            val open = decision.options.filter { bankApp(it) == null }
            when {
                open.size == decision.options.size -> decision
                open.isEmpty() -> Decision.Say(phrases.bankBlocked(bankApp(decision.options.first())!!.label))
                open.size == 1 && open.single() is Action.OpenApp -> Decision.Act(open.single(), certain = false)
                else -> Decision.Choose(open)
            }
        }
        else -> decision
    }

    /** The bank / payment app [action] would open or use; null when none. */
    private fun bankApp(action: Action): InstalledApp? {
        val app = when (action) {
            is Action.OpenApp -> action.app
            is Action.SendPhoto -> action.app
            is Action.MessageContact -> (action.channel as? MessageChannel.WhatsApp)?.app
            else -> null
        }
        return app?.takeIf { apps.verdict(it.packageName, it.label) == AppVerdict.BANK_BLOCKED }
    }

    /** FG-06: one question per turn; a job never asks more than [MAX_QUESTIONS] in a row. */
    private fun limited(decision: Decision): Decision = when (decision) {
        is Decision.Ask, is Decision.Choose -> if (questions >= MAX_QUESTIONS) Decision.CannotDo else decision
        else -> decision
    }

    /** The action decided for [requestId], handed out once; null if none or already taken. */
    @Synchronized
    fun takeAction(requestId: Int): Action? {
        if (decidedId != requestId) return null
        return decidedAction.also {
            decidedId = null
            decidedAction = null
            if (it != null) {
                context?.executed(it)
                toLearn?.let { (said, meaning) -> context?.learn(said, meaning) }
                toLearn = null
            }
        }
    }

    /**
     * "Neden?" from outside a decision (G-17 fixed command): layered explanation of the last answer;
     * null when the G-39 context is off.
     */
    @Synchronized
    fun explainLast(detail: Boolean = false): String? = context?.explain(detail)

    /**
     * Forget the open question and pending action; call when a new session starts. The short-term
     * G-39 context is kept on purpose (each bubble tap is a new session) and expires by itself.
     */
    @Synchronized
    fun reset() {
        pendingChoice = null
        pendingQuestion = null
        decidedId = null
        decidedAction = null
    }

    private companion object {
        const val SETTINGS_APP = "com.android.settings"
        const val TAG = "Coordinator"
        const val MAX_QUESTIONS = 5

        /** Not understood this often in a row, the assistant stops waiting for the next sentence. */
        const val MAX_LOST = 3
        const val WRONG = "Kusura bakmayın, yanlış anlamışım. Ne yapmamı istersiniz?"
    }

    private fun toEvent(requestId: Int, decision: Decision, partialOnly: Boolean): DialogEvent = when (decision) {
        is Decision.Act -> {
            decidedId = requestId
            decidedAction = decision.action
            val level = risk.assess(decision.action)
            val askFirst = level.needsConfirmation || (!decision.certain || partialOnly) && isHardToUndo(decision.action)
            if (askFirst) {
                DialogEvent.Understood(requestId, decision.readback ?: readback(decision.action), lowRisk = level == Risk.LOW)
            } else {
                DialogEvent.Proceeding(requestId, decision.announcement ?: announcement(decision.action))
            }
        }
        is Decision.Choose -> {
            pendingChoice = decision.options
            val text = if (decision.options.size > maxSpokenOptions) {
                phrases.tooManyMatches()
            } else {
                phrases.chooseApp(decision.options.map { it.spokenName })
            }
            DialogEvent.Replied(requestId, text, expectsAnswer = true)
        }
        is Decision.Ask -> {
            pendingQuestion = decision.pending
            DialogEvent.Replied(requestId, decision.text, expectsAnswer = true)
        }
        is Decision.Say -> DialogEvent.Replied(requestId, decision.text, expectsAnswer = false).also { context?.talk?.done(decision.text) }
        is Decision.Means -> if (decision.meant == Meant.NOT_FOR_ME) DialogEvent.NotForMe(requestId, phrases.cannotDoYet()) else notUnderstood(requestId)
        Decision.CannotDo -> notUnderstood(requestId)
    }

    /**
     * Harmless jobs are done at once, also when the words were not quite sure: "hayır, şunu aç" puts them right faster
     * than a question every time. A wrong alarm is noticed only when it is too late, so an unsure one is still read back.
     */
    private fun isHardToUndo(a: Action) = a is DailyAction.SetAlarm || a is DailyAction.MoveAlarm || a is DailyAction.CancelAlarm || a is Action.SendPhoto

    private fun counted(command: Command, d: Decision): Decision {
        val act = d as? Decision.Act ?: return d
        val action = tr.yasliasistan.core.context.SpokenAmounts.counted(command, act.action)
        return if (action == act.action) d else Decision.Act(action, act.certain, act.readback, act.announcement)
    }

    /** The user is never left alone after one sentence that was not understood: the next one is waited for. */
    private fun notUnderstood(requestId: Int) = DialogEvent.Replied(requestId, phrases.cannotDoYet(), expectsAnswer = false, followUp = lost < MAX_LOST)

    // Other actions always carry their own sentences (Decision.Act init check).
    private fun readback(action: Action) = phrases.confirmOpenApp(action.spokenName)

    private fun announcement(action: Action) = phrases.openingApp(action.spokenName)
}
