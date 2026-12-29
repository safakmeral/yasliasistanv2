package tr.yasliasistan.core.action

import tr.yasliasistan.core.metrics.ScreenMetrics
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.SearchField
import tr.yasliasistan.core.screen.ScreenSnapshot

/** Plans one step from the current screen; null = the needed element is not there. */
fun interface StepPlanner {
    fun plan(screen: ScreenSnapshot): ScreenAction?

    companion object {
        fun fixed(action: ScreenAction) = StepPlanner { action }
    }
}

/**
 * Runs [ScreenAction]s safely in "Sen yap" mode (PLAN G-20; FG-20, FG-23, NFG-38, TK-14).
 *
 * Before every screen action a fresh snapshot is read (never a stale one) and:
 * - the planned element must still be the same element (role, label, app, window, bounds; NFG-38);
 * - its app must pass the [gate] (FG-60) and, when given, be the expected app;
 * - password/sensitive fields are refused for every action (FG-78), typing only into editable fields;
 * - without an open task nothing is read or done (NFG-53).
 * After an action the screen is polled briefly until it reacts and settles (capped), so there is
 * no fixed delay between steps. [stop] ("Dur") cancels a running gesture and no later step starts (FG-23).
 *
 * Blocking: call [execute] from one worker thread; [stop] from any thread.
 * Risk confirmation (G-25/G-26) happens before a step reaches the executor.
 */
class ActionExecutor(
    private val screen: ScreenSource,
    private val performer: ActionPerformer,
    private val gate: PackageGate,
    private val pause: Pause,
    private val clock: () -> Long,
    private val metrics: ScreenMetrics = ScreenMetrics.NONE,
    private val timing: ExecutorTiming = ExecutorTiming(),
    private val targetCheck: TargetCheck = TargetCheck(),
) {
    @Volatile
    var stopped: Boolean = false
        private set

    /** A new task starts: forget an earlier "Dur". */
    fun newTask() {
        stopped = false
        performer.reset()
    }

    /** "Dur" (FG-23): nothing more starts and a running gesture is cancelled. */
    fun stop() {
        stopped = true
        performer.cancel()
    }

    /** Runs one step. [expectedPackage]: the app that must be in front (G-22 plans pass it). */
    fun execute(action: ScreenAction, expectedPackage: String? = null): ExecutionResult {
        if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
        when (action) {
            ScreenAction.Done -> return ExecutionResult.of(ExecutionCode.DONE)
            is ScreenAction.HandOver -> return ExecutionResult(ExecutionCode.HANDED_OVER, handOver = action.reason)
            is ScreenAction.Wait -> return waitFor(action.millis)
            else -> Unit
        }
        val before = screen.snapshot() ?: return ExecutionResult.refused(RefusalReason.NO_ACTIVE_TASK)
        if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
        // A search that began by itself has already left the page with the box: there is nothing to press "go" for.
        if (action is ScreenAction.Enter && before.elements.none { it.editable }) return waitFor(0)
        val step = prepare(action, before, expectedPackage)
        val run = when (step) {
            is Prepared.Blocked -> return step.result
            is Prepared.Ready -> step.run
        }
        val performed = run()
        if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
        if (!performed) return ExecutionResult.of(ExecutionCode.FAILED)
        return if (action is ScreenAction.OpenApp) {
            settle(before, timing.settleMaxMs * LAUNCH_FACTOR) { activePackage(it) == action.app.packageName }
        } else {
            settle(before, timing.settleMaxMs, null)
        }
    }

    private sealed interface Prepared {
        class Ready(val run: () -> Boolean) : Prepared
        class Blocked(val result: ExecutionResult) : Prepared
    }

    private fun prepare(action: ScreenAction, live: ScreenSnapshot, expectedPackage: String?): Prepared = when (action) {
        ScreenAction.Home -> Prepared.Ready(performer::home)
        is ScreenAction.OpenApp ->
            if (gate.allows(action.app.packageName)) Prepared.Ready { performer.openApp(action.app) } else refuse(gate.refusalFor(action.app.packageName))
        ScreenAction.Back -> {
            val front = activePackage(live)
            when {
                expectedPackage != null && front != expectedPackage -> blocked(ExecutionCode.SCREEN_CHANGED)
                front == null || !gate.allows(front) -> refuse(gate.refusalFor(front))
                else -> Prepared.Ready(performer::back)
            }
        }
        is ScreenAction.Scroll -> {
            val target = if (action.target == null) largestScrollable(live) else resolve(action.target, live)
            when (target) {
                is Resolved.Element -> checked(target.element, action, expectedPackage) {
                    performer.scroll(target.element, action.direction, action.length)
                }
                is Resolved.Missing -> target.prepared
            }
        }
        is ScreenAction.Enter -> {
            // The cursor's own field; its text (and so its label) changed when something was typed into it.
            val field = live.elements.firstOrNull { it.editable && it.focused && !it.secret }
                ?: action.target?.let { live.element(it.id) }?.takeIf { it.editable }
                ?: live.elements.singleOrNull { it.editable && !it.secret }
            if (field == null) blocked(ExecutionCode.ELEMENT_NOT_FOUND) else checked(field, action, expectedPackage) { performer.enter(field) }
        }
        is ScreenAction.Targeted -> when (val target = resolve(action.target, live)) {
            is Resolved.Element -> checked(target.element, action, expectedPackage) { perform(action, target.element, live) }
            is Resolved.Missing -> target.prepared
        }
        is ScreenAction.Wait, is ScreenAction.HandOver, ScreenAction.Done -> error("handled before")
    }

    private fun perform(action: ScreenAction.Targeted, element: ScreenElement, on: ScreenSnapshot): Boolean = when (action) {
        is ScreenAction.Tap -> if (action.above) performer.touch(element.copy(bounds = tr.yasliasistan.core.guide.PlayBar.pictureOver(element.bounds))) else if (action.touch) performer.touch(element) else performer.tap(element)
        is ScreenAction.LongPress -> performer.longPress(element)
        is ScreenAction.TypeText -> performer.type(element, action.text) && (!SearchField.isField(element, on) || submit(element))
        is ScreenAction.SetSlider -> performer.setSlider(element, action.to, action.by, action.touch)
    }

    /**
     * A search is not done by typing alone: the search key follows by itself. When the app has no such key
     * the text stays in the box (many boxes show results while typing), so this never fails the step.
     */
    private fun submit(field: ScreenElement): Boolean {
        pause.sleep(timing.typedMs)
        if (!stopped) performer.enter(field)
        return true
    }

    private sealed interface Resolved {
        class Element(val element: ScreenElement) : Resolved
        class Missing(val prepared: Prepared) : Resolved
    }

    private fun resolve(ref: ElementRef, live: ScreenSnapshot): Resolved = when (val match = targetCheck.check(ref, live)) {
        is TargetMatch.Same -> Resolved.Element(match.element)
        TargetMatch.Changed -> {
            tr.yasliasistan.core.log.SafeLog.content("ActionExecutor") {
                "changed ref=${ref.id}/${ref.role}/${ref.label}/${ref.bounds}/w${ref.windowId} live=" +
                    live.elements.filter { it.label == ref.label }.joinToString { "${it.id}/${it.role}/${it.bounds}/w${it.windowId}" }
            }
            Resolved.Missing(blocked(ExecutionCode.SCREEN_CHANGED))
        }
        TargetMatch.Gone -> {
            metrics.elementNotFound()
            Resolved.Missing(blocked(ExecutionCode.ELEMENT_NOT_FOUND))
        }
    }

    /** Untargeted scroll: the biggest scrollable area of the app in front. */
    private fun largestScrollable(live: ScreenSnapshot): Resolved {
        val front = activePackage(live)
        val best = live.elements
            .filter { it.scrollable && !it.secret && it.packageName == front }
            .maxByOrNull { it.bounds.width.toLong() * it.bounds.height }
        if (best != null) return Resolved.Element(best)
        metrics.elementNotFound()
        return Resolved.Missing(blocked(ExecutionCode.ELEMENT_NOT_FOUND))
    }

    /** Safety rules on the live element, in order of importance. */
    private fun checked(e: ScreenElement, action: ScreenAction, expectedPackage: String?, run: () -> Boolean): Prepared {
        val pkg = e.packageName
        return when {
            e.secret -> refuse(RefusalReason.SECRET_FIELD)
            pkg == null || !gate.allows(pkg) -> refuse(gate.refusalFor(pkg))
            expectedPackage != null && pkg != expectedPackage -> blocked(ExecutionCode.SCREEN_CHANGED)
            !e.enabled -> refuse(RefusalReason.DISABLED)
            action is ScreenAction.TypeText && !e.editable -> refuse(RefusalReason.NOT_EDITABLE)
            else -> Prepared.Ready(run)
        }
    }

    private fun refuse(reason: RefusalReason) = Prepared.Blocked(ExecutionResult.refused(reason))

    private fun blocked(code: ExecutionCode) = Prepared.Blocked(ExecutionResult.of(code))

    /**
     * Polls until the screen changed and then stayed the same for one poll (and [until] holds),
     * or [maxMs] passed. No fixed delay: a quick screen continues after two short polls.
     */
    private fun settle(before: ScreenSnapshot, maxMs: Long, until: ((ScreenSnapshot) -> Boolean)?): ExecutionResult {
        val start = clock()
        val base = signature(before)
        var lastSig = base
        var last: ScreenSnapshot? = null
        var changed = false
        var inGap = false
        // G-38K (device log 01.12.2026, Galaxy A15): the window gap of a Settings sub-page lasted past
        // [maxMs]; the gap read was then taken as the result ("unexpected page", the step was undone).
        // While the last read is such a gap, waiting goes on up to [maxMs] once more.
        while (clock() - start < (if (inGap) maxMs * 2 else maxMs)) {
            if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
            pause.sleep(timing.pollMs)
            val now = screen.snapshot() ?: break
            val sig = signature(now)
            if (sig != base) changed = true
            // U-5 (device finding, Galaxy A15): a Settings sub-page opens in a new window; between the
            // two there are reads with no app window at all. That gap is not a settled screen.
            val between = activePackage(now) == null && activePackage(before) != null
            val stable = changed && sig == lastSig && !between
            inGap = between
            lastSig = sig
            last = now
            if (stable && (until == null || until(now))) break
        }
        if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
        return ExecutionResult(ExecutionCode.SUCCESS, screenChanged = changed, screen = last)
    }

    private fun waitFor(millis: Long): ExecutionResult {
        val end = clock() + millis
        while (true) {
            if (stopped) return ExecutionResult.of(ExecutionCode.STOPPED)
            val left = end - clock()
            if (left <= 0) return ExecutionResult.of(ExecutionCode.SUCCESS)
            pause.sleep(minOf(left, timing.waitSliceMs))
        }
    }

    private companion object {
        /** Opening an app takes longer than an in-app reaction. */
        const val LAUNCH_FACTOR = 3

        fun activePackage(s: ScreenSnapshot): String? = s.frontPackage()

        /** Content fingerprint of a screen, compared in memory only. */
        fun signature(s: ScreenSnapshot): Int {
            var h = s.windows.hashCode()
            for (e in s.elements) {
                h = 31 * h + listOf(e.role, e.label, e.bounds, e.checked, e.selected, e.focused, e.enabled, e.windowId).hashCode()
            }
            return h
        }
    }
}
