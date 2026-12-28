package tr.yasliasistan.core.context

import tr.yasliasistan.core.Defaults
import tr.yasliasistan.core.clarify.IndirectPhrases
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DefaultRiskAssessor
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.risk.RiskAssessor

/**
 * Short-term context of the conversation (PLAN G-39; FG-08, FG-09, FG-15, NFG-09), used by the
 * decision coordinator:
 * - [explanation]: "neden?" -> one line; asked again or "biraz daha anlat" -> the grounds;
 * - [prepare]: "tekrar / aynısını yap" -> the last action again; "onu da ara", "bunu aç" -> the
 *   command with the person / app / screen element filled in;
 * - [record] / [executed]: what was decided and done, for the next command.
 *
 * Privacy: everything stays in RAM and is forgotten [ttlMs] after the last command; logs carry
 * only reason codes (NFG-46, KVKK). Calls are serialized by the coordinator.
 */
class ConversationContext(
    private val phrases: ExplainPhrases,
    private val focus: ScreenFocusSource = ScreenFocusSource.NONE,
    risk: RiskAssessor = DefaultRiskAssessor,
    clock: () -> Long = { System.nanoTime() / 1_000_000 },
    ttlMs: Long = Defaults.CONTEXT_TTL_MS,
    /** The user's own ways of saying things, learned earlier; null = nothing is learned. */
    private val book: PhraseBook? = null,
    /** Something plays on the phone right now, whoever started it. */
    private val soundOn: () -> Boolean = { false },
) {
    /** What was said and done lately, for the cloud (masked there). */
    val talk = TalkLog(clock, ttlMs)
    private val memory = ConversationMemory(clock, ttlMs)
    private val explainer = Explainer(phrases, risk)

    /** A command prepared for the decision engine. */
    internal sealed interface Prepared {
        /** Decide [command] as usual; [rewritten] = references were filled in (rules only, see coordinator). */
        class Decide(val command: Command, val reason: Reason, val rewritten: Boolean, /** By a phrase learned from the cloud. */ val learned: Boolean = false) : Prepared

        /** "Tekrar": the decision is already known. */
        class Ready(val decision: Decision, val reason: Reason) : Prepared
    }

    /** The answer to "neden?" / "biraz daha anlat"; null when [command] is not such a question. */
    internal fun explanation(command: Command): String? {
        val tokens = command.tokens
        val why = ContextWords.isWhy(tokens)
        val detail = !why && ContextWords.isDetail(tokens)
        if (!why && !detail) return null
        return explain(detail = detail)
    }

    /**
     * Layered explanation of the last answer: layer 1 first, the grounds when [detail] is asked or
     * "neden?" comes again. Entry point for the fixed "neden" command of G-17 as well.
     */
    fun explain(detail: Boolean = false): String {
        val turn = memory.turn()
        val level = if (detail || memory.explainLevel >= 1) 2 else 1
        if (turn != null) memory.explainLevel = level
        SafeLog.event(TAG, "why level=$level reason=${turn?.reason?.code ?: "NONE"}")
        return if (level == 1) explainer.layer1(turn) else explainer.layer2(turn)
    }

    internal fun prepare(command: Command): Prepared {
        val job = memory.lastJob()
        if (stopsSound(command)) {
            SafeLog.event(TAG, "stops what is playing")
            return Prepared.Ready(Relations.media(tr.yasliasistan.core.decision.MediaKey.PAUSE), Reason.Direct)
        }
        if (ContextWords.isRepeat(command.tokens) && !memory.planWasLast) {
            val last = memory.lastExecuted()
            SafeLog.event(TAG, "repeat found=${last != null}")
            return Prepared.Ready(last ?: Decision.Say(phrases.nothingRecent()), Reason.Repeat)
        }
        AmountShift.of(command, job, book?.softWords().orEmpty())?.let {
            SafeLog.event(TAG, "a little more or less time")
            return Prepared.Ready(it, Reason.Direct)
        }
        AlarmShift.of(command, job)?.let {
            SafeLog.event(TAG, "alarm shifted")
            return Prepared.Ready(it, Reason.Direct)
        }
        if (!FollowUpCommands.takesBack(command, job) && FollowUpCommands.takesBack(command, memory.player())) {
            return Prepared.Ready(Relations.media(tr.yasliasistan.core.decision.MediaKey.PAUSE), Reason.Direct)
        }
        FollowUpCommands.of(command, job, book?.softWords().orEmpty())?.let {
            SafeLog.event(TAG, "goes on with the last job")
            return Prepared.Ready(it, Reason.Direct)
        }
        MessageFollowUp.of(command, job)?.let {
            SafeLog.event(TAG, "another message to the same person")
            return Prepared.Ready(it, Reason.Direct)
        }
        MessageFollowUp.toAnother(command, job)?.let { return Prepared.Decide(it, Reason.Direct, rewritten = true) }
        when (val known = book?.find(command)) {
            is Meaning.Related -> Relations.apply(known.relation, job)?.let {
                SafeLog.event(TAG, "learned phrase: ${known.relation}")
                return Prepared.Ready(it, Reason.Direct)
            }
            is Meaning.Same -> {
                SafeLog.event(TAG, "learned phrase: command")
                return Prepared.Decide(Command(known.command), Reason.Direct, rewritten = true, learned = true)
            }
            null -> Unit
        }
        val rewrite = References.rewrite(command, focus::current, memory.lastContact(), memory.lastApp())
        if (rewrite != null) {
            SafeLog.event(TAG, "reference=${rewrite.reason.code}")
            return Prepared.Decide(rewrite.command, rewrite.reason, rewritten = true)
        }
        val indirect = IndirectPhrases.match(command.tokens)
        if (indirect != null) SafeLog.event(TAG, "indirect=$indirect")
        return Prepared.Decide(command, indirect?.let(Reason::Indirect) ?: Reason.Direct, rewritten = false)
    }

    internal fun record(decision: Decision, reason: Reason) {
        val fitting = if (reason is Reason.Indirect && !isSettingsAction(decision)) Reason.Direct else reason
        memory.record(Turn(decision, fitting))
    }

    // G-38: a model plan is never repeated from memory: its elements belong to a screen that is gone.
    internal fun executed(action: Action) {
        if (action is Action.RunPlan) memory.planExecuted() else memory.executed(action)
    }

    /** "Hayır, Ezel'i aç": the sentence that was really wanted; null when [text] is no correction. */
    internal fun corrected(text: String): String? = Corrections.of(text, memory.lastJob())

    /** What [relation] to the last job stands for; null when that job has nothing of the kind. */
    internal fun related(relation: Relation): Decision.Act? = Relations.apply(relation, memory.lastJob())

    /**
     * "Durdur", "kapat", "sus" while something plays, also a video the user opened alone: that is stopped, not the
     * assistant. Only the job done last has a better claim: "kapat" right after the lamp is the lamp's.
     */
    internal fun stopsSound(command: Command): Boolean {
        if (!FollowUpCommands.stopsSound(command) || !soundOn()) return false
        val job = memory.lastJob()
        val timer = job is tr.yasliasistan.core.decision.DailyAction.StartTimer || job is tr.yasliasistan.core.decision.DailyAction.ExtendTimer
        return !FollowUpCommands.takesBack(command, job) || (FollowUpCommands.saysStop(command) && !timer)
    }

    internal fun answerMeant(command: Command): Boolean? = book?.answer(command)

    internal fun learnAnswer(command: Command, yes: Boolean) {
        if (book?.learnAnswer(command, yes) == true) SafeLog.event(TAG, "learned an answer")
    }

    /** "İptal et", "kapat" right after a job that can be taken back. */
    internal fun takesBack(command: Command): Boolean = stopsSound(command) || FollowUpCommands.takesBack(command, memory.lastJob()) || FollowUpCommands.takesBack(command, memory.player())

    internal fun goesOn(command: Command): Boolean = !takesBack(command) && (
        FollowUpCommands.of(command, memory.lastJob(), book?.softWords().orEmpty()) != null || AlarmShift.of(command, memory.lastJob()) != null || MessageFollowUp.of(command, memory.lastJob()) != null
        )

    /** Something the assistant started is playing: words in the room may belong to it. */
    internal fun playing(): Boolean = memory.player() != null

    internal fun learn(command: Command, meaning: Meaning) {
        if (book?.learn(command, meaning) == true) SafeLog.event(TAG, "learned a phrase: ${meaning::class.simpleName}")
    }

    internal fun forgetLearned() = book?.forgetLast() ?: false

    private fun isSettingsAction(decision: Decision): Boolean {
        val action = (decision as? Decision.Act)?.action
        return action is Action.AdjustVolume || action is Action.OpenSystemScreen
    }

    private companion object {
        const val TAG = "Context"
    }
}
