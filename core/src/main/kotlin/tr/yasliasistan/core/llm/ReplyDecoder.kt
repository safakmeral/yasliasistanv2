package tr.yasliasistan.core.llm

import tr.yasliasistan.core.action.ActionKind
import tr.yasliasistan.core.action.ActionSchema
import tr.yasliasistan.core.action.WireResult
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.masking.MaskedScreen
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.masking.UnmaskResult
import tr.yasliasistan.core.screen.ScreenSnapshot

/**
 * Turns a parsed, still-masked answer into device values (PLAN G-35):
 * - every text field is unmasked with this task's [MaskingSession]; an unknown placeholder rejects
 *   the whole answer (docs/MASKELEME.md §8);
 * - every step must name an element that was in the summary actually sent ([sentScreen]) and pass
 *   [ActionSchema.parse] against the planning [snapshot] and the allowed [apps] (no secret fields,
 *   no unknown apps). One bad step rejects the whole plan: a partial plan is never run (NFG-32).
 */
class ReplyDecoder(
    private val masking: MaskingSession,
    private val snapshot: ScreenSnapshot,
    private val sentScreen: MaskedScreen?,
    private val apps: List<InstalledApp>,
) {
    fun decode(reply: ModelReply): DecodedReply = try {
        when (reply) {
            is ModelReply.Question -> DecodedReply.Question(unmask(reply.text))
            is ModelReply.Means -> DecodedReply.Means(reply.command?.let(::unmask), reply.meant, reply.otherwise?.let { decode(it) as? DecodedReply.Plan })
            is ModelReply.Answer -> DecodedReply.Answer(unmask(reply.text))
            is ModelReply.CannotDo -> DecodedReply.CannotDo(unmask(reply.reason))
            is ModelReply.Plan -> DecodedReply.Plan(
                PlannedTask(unmask(reply.readback), reply.confident, knownPart(reply.steps).map(::step), reply.goesBack),
            )
        }
    } catch (e: Invalid) {
        DecodedReply.Rejected(e.error)
    }

    /**
     * B5: steps after "open app", "back", "home" or a scroll are guesses about a screen nobody has seen yet. They
     * are left out (also a "done"); the task goes on with a new plan on the real page. Everything up to
     * there is still checked, and one bad step rejects the whole plan.
     */
    private fun knownPart(all: List<WireStep>): List<WireStep> {
        // Typing into a button ("Yorum ekleyin..."): touching it opens the real text box; the rest follows on that page.
        val shut = all.indexOfFirst { it.action.kind == ActionKind.TYPE.wireName && snapshot.element(it.action.element ?: -1)?.let { e -> !e.editable && !e.secret && e.clickable } == true }
        // "Tap Ara, type into Ara": the first touch opens it already; on the new page the same number is another thing.
        val opened = shut > 0 && all[shut - 1].action.let { it.kind == ActionKind.TAP.wireName && it.element == all[shut].action.element }
        // The box itself is on the next page: written there right after the touch.
        val typed = all.getOrNull(shut)?.let { it.copy(action = it.action.copy(element = null)) }
        val shown = when {
            shut < 0 -> all
            opened -> all.take(shut) + listOfNotNull(typed)
            else -> all.take(shut) + all[shut].let { it.copy(action = it.action.copy(kind = ActionKind.TAP.wireName, text = null)) } + listOfNotNull(typed)
        }
        // Touches by name need no page: they may follow one another, but nothing else follows them.
        // Scrolling there first is not needed: the name is looked for down the whole list.
        val steps = shown.filterIndexed { i, s -> s.action.kind !in WAITS || shown.drop(i).firstOrNull { it.action.kind !in WAITS }?.let(::isNamed) != true }
        val leaves = steps.indexOfFirst { it.action.kind in LEAVES_PAGE || isNamed(it) || isTyping(it) }
        if (leaves < 0) return steps
        val seen = steps.take(if (isNamed(steps[leaves]) || isTyping(steps[leaves])) leaves else leaves + 1)
        return seen + steps.drop(seen.size).takeWhile { isNamed(it) && usable(it) || isTyping(it) }
    }

    private fun isNamed(s: WireStep) = s.action.kind == ActionKind.TAP.wireName && s.action.element == null && !s.action.text.isNullOrBlank()
    private fun isTyping(s: WireStep) = s.action.kind == ActionKind.TYPE.wireName && s.action.element == null && !s.action.text.isNullOrBlank()
    private fun usable(s: WireStep) = NamedTap.allows(unmask(s.action.text.orEmpty()))

    private fun step(step: WireStep): PlannedStep {
        val wire = step.action
        if (isNamed(step)) return PlannedStep(NamedTap.action(unmask(wire.text!!)), unmask(step.expected), named = wire.text)
        if (isTyping(step)) return PlannedStep(NamedTap.typing(unmask(wire.text!!).take(MAX_TYPED)), unmask(step.expected), named = wire.text)
        val sentIds = sentScreen?.elements?.mapTo(HashSet()) { it.id }.orEmpty()
        if (wire.element != null && wire.element !in sentIds) throw Invalid(ReplyError.ELEMENT_NOT_SENT)
        val unmasked = wire.copy(text = wire.text?.let(::unmask))
        val action = when (val r = ActionSchema.parse(unmasked, snapshot, apps)) {
            is WireResult.Ok -> r.action
            is WireResult.Invalid -> throw Invalid(ReplyError.INVALID_ACTION)
        }
        return PlannedStep(action, unmask(step.expected))
    }

    private fun unmask(text: String): String = when (val r = masking.unmask(text)) {
        is UnmaskResult.Restored -> r.text
        is UnmaskResult.Rejected -> throw Invalid(ReplyError.UNKNOWN_PLACEHOLDER)
    }

    private companion object {
        const val MAX_TYPED = 200
        val WAITS = setOf(ActionKind.SCROLL, ActionKind.WAIT).map { it.wireName }
        val LEAVES_PAGE = setOf(ActionKind.OPEN_APP, ActionKind.BACK, ActionKind.HOME, ActionKind.SCROLL).map { it.wireName }
    }

    private class Invalid(val error: ReplyError) : Exception(null, null, false, false)
}
