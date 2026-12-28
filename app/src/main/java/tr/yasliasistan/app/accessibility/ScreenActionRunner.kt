package tr.yasliasistan.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import tr.yasliasistan.app.BuildConfig
import tr.yasliasistan.app.overlay.TouchIndicator
import tr.yasliasistan.core.action.ActionExecutor
import tr.yasliasistan.core.action.Narrator
import tr.yasliasistan.core.action.PackageGate
import tr.yasliasistan.core.action.Pause
import tr.yasliasistan.core.action.ScreenSource
import tr.yasliasistan.core.action.StepTexts
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskRunner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.llm.PlanExecutor
import tr.yasliasistan.core.risk.AppPolicy
import tr.yasliasistan.core.risk.BlockingStepConfirmer
import tr.yasliasistan.core.risk.StepConfirmer
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.metrics.ScreenMetrics
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Runs "Sen yap" steps on one worker thread (PLAN G-20). The same thread is the only caller of
 * the [ScreenReader] (its node queries are blocking IPC) and of the gestures, which wait for their
 * callbacks on the main thread. Results come back on the main thread.
 *
 * [stop] ("Dur", FG-23) is safe from the main thread: the queue empties, a running swipe ends
 * after its current piece and no later step starts. Only codes and counts are logged.
 *
 * G-21/G-22/G-23: [runTask] runs verified, narrated steps ([TaskRunner]); touches show a dot or an
 * arrow through [indicator]; [narrator] must return at once (it is called on the worker thread).
 */
class ScreenActionRunner internal constructor(
    private val service: AccessibilityService,
    private val reader: ScreenReader,
    gate: PackageGate,
    metrics: ScreenMetrics,
    private val texts: StepTexts,
    narrator: Narrator,
    private val indicator: TouchIndicator = TouchIndicator.NONE,
    /** G-26: asks before Medium/High steps; null = such steps are never done. */
    private val confirmer: BlockingStepConfirmer? = null,
) {
    private val thread: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "assistant-act") }
    private val main = Handler(Looper.getMainLooper())

    val executor = ActionExecutor(
        screen = ScreenSource(reader::snapshot),
        performer = AndroidActionPerformer(service, indicator),
        gate = gate,
        pause = Pause(::sleep),
        clock = SystemClock::elapsedRealtime,
        metrics = metrics,
    )

    private val tasks = TaskRunner(
        executor = executor,
        screen = ScreenSource(reader::snapshot),
        texts = texts,
        clock = SystemClock::elapsedRealtime,
        narrator = narrator,
        metrics = metrics,
        confirmer = confirmer ?: StepConfirmer.DENY,
        pause = ::sleep,
    )

    /**
     * Debug builds only: a fixed sequence started from the debug screen opens its own short task, so
     * the screen may be read without a spoken command (G-20 device check). Always false in release.
     */
    @Volatile
    var debugTaskOpen: Boolean = false
        private set

    /** B2: the short task opened by the user's own press on the "112'yi ara" button (no session is open then). */
    @Volatile
    var pressTaskOpen: Boolean = false
        private set

    /** Runs [steps] for a press the user has just made on our own screen; the screen is read only until it ends. */
    fun runPressTask(steps: List<TaskStep>, onDone: (TaskOutcome) -> Unit) {
        pressTaskOpen = true
        startTask(steps, debug = false) { outcome ->
            pressTaskOpen = false
            onDone(outcome)
        }
    }

    // UD-3: the ungated `run(List<StepPlanner>)` sequence path was removed; every "Sen yap" step goes
    // through [TaskRunner] (risk gate + confirmation). ActionExecutor.runSequence itself only runs Low steps.

    /**
     * G-22/G-23: runs [steps] as a new task, each verified and narrated; [onDone] gets the outcome
     * on the main thread (its message is the one sentence to say then).
     */
    fun runTask(steps: List<TaskStep>, onDone: (TaskOutcome) -> Unit) = startTask(steps, debug = false, onDone)

    /**
     * Like [runTask]; with [switchable] a "ben yapayım" ([switchToGuide]) may stop it so the caller
     * can show the rest as a guide (G-42, FG-39); the caller checks [takeGuideSwitch] in [onDone].
     */
    fun runTask(steps: List<TaskStep>, switchable: Boolean, onDone: (TaskOutcome) -> Unit) {
        guideSwitch = false
        this.switchable = switchable
        startTask(steps, debug = false) { outcome ->
            this.switchable = false
            onDone(outcome)
        }
    }

    @Volatile
    private var switchable = false

    @Volatile
    private var guideSwitch = false

    /** G-42 (FG-39): "ben yapayım" while a switchable task runs: it stops after the current step. */
    fun switchToGuide(): Boolean {
        if (!switchable) return false
        guideSwitch = true
        stop()
        return true
    }

    /** True once after a task was stopped by [switchToGuide]. */
    fun takeGuideSwitch(): Boolean = guideSwitch.also { guideSwitch = false }

    /** G-22 device check from the debug screen; ignored in release builds. */
    fun runTaskDebug(steps: List<TaskStep>, onDone: (TaskOutcome) -> Unit) {
        if (BuildConfig.DEBUG) startTask(steps, debug = true, onDone)
    }

    /** G-38: the language-model plan's steps go through the same task runner (risk gate, step checks). */
    val planExecutor: PlanExecutor = PlanExecutor.of(tasks)

    /**
     * G-38: runs a confirmed model plan ([work] = `LanguageModelLayer.run`) on the "assistant-act"
     * thread as one task (newTask once, so one "Dur" ends all its re-plans); [onDone] gets the
     * sentence to say, on the main thread.
     */
    fun runPlan(work: () -> String, stopped: () -> String, onDone: (String) -> Unit) = launch(
        debug = false,
        work = work,
        crashed = stopped,
        describe = { "plan finished" }, // content-free
        onDone = onDone,
    )

    /**
     * DEBUG BUILDS ONLY (G-29 security measurement): runs [work] on the "assistant-act" thread as a
     * debug task with a [TaskRunner] that has its own app [gate] (the fake test apps added to the
     * normal policy) and a scripted [stepConfirmer]. Same screen reader, gestures, risk classifier
     * and step checks as a real task; metrics are not recorded. Ignored in release builds.
     */
    internal fun runSecurityProbe(
        gate: PackageGate,
        stepConfirmer: StepConfirmer,
        work: (TaskRunner, ScreenSource) -> String,
        onDone: (String) -> Unit,
    ) {
        if (!BuildConfig.DEBUG) return
        val source = ScreenSource(reader::snapshot)
        val probeExecutor = ActionExecutor(
            screen = source,
            performer = AndroidActionPerformer(service, indicator),
            gate = gate,
            pause = Pause(::sleep),
            clock = SystemClock::elapsedRealtime,
        )
        val probe = TaskRunner(
            executor = probeExecutor,
            screen = source,
            texts = texts,
            clock = SystemClock::elapsedRealtime,
            confirmer = stepConfirmer,
        )
        probeExecutor.newTask()
        launch(debug = true, work = { work(probe, source) }, crashed = { "crashed" }, describe = { "probe finished" }, onDone = onDone)
    }

    /** Looks through the launcher ([tr.yasliasistan.app.device.HomeScan]): only pages, folders and the app list are opened. */
    internal fun runScan(work: (AndroidActionPerformer, () -> tr.yasliasistan.core.screen.ScreenSnapshot?) -> Int, onDone: (Int) -> Unit) {
        val hands = AndroidActionPerformer(service, TouchIndicator.NONE)
        launch(debug = false, work = { work(hands, reader::snapshot) }, crashed = { -1 }, describe = { "scan finished" }, onDone = onDone)
    }

    /** The executor of the agent's job, with its own [PackageGate]; "Dur" ends it like the others. */
    @Volatile
    private var agentHands: ActionExecutor? = null

    /** One job of [tr.yasliasistan.core.brain.ScreenAgent]: [work] gets the hands and whether it was stopped. */
    internal fun <T> runAgent(
        gate: PackageGate,
        work: ((tr.yasliasistan.core.action.ScreenAction) -> tr.yasliasistan.core.action.ExecutionResult, () -> Boolean) -> T,
        crashed: T,
        onDone: (T) -> Unit,
    ) {
        val hands = ActionExecutor(
            screen = ScreenSource(reader::snapshot), performer = AndroidActionPerformer(service, indicator), gate = gate,
            pause = Pause(::sleep), clock = SystemClock::elapsedRealtime,
        )
        launch(debug = false, work = {
            agentHands = hands
            try {
                if (executor.stopped) hands.stop()
                work({ hands.execute(it) }) { hands.stopped || executor.stopped }
            } finally {
                agentHands = null
            }
        }, crashed = { crashed }, describe = { "agent finished" }, onDone = onDone)
    }

    /** "Baştan anlat" (FG-12): the finished steps are said again from the first one. */
    fun retell() = tasks.retell()

    private fun startTask(steps: List<TaskStep>, debug: Boolean, onDone: (TaskOutcome) -> Unit) = launch(
        debug,
        work = { tasks.run(steps) },
        crashed = { TaskOutcome.Stopped(0) },
        describe = { "task $it" }, // content-free toString
        onDone = onDone,
    )

    private fun <T> launch(debug: Boolean, work: () -> T, crashed: () -> T, describe: (T) -> String, onDone: (T) -> Unit) {
        val id = started.incrementAndGet()
        thread.execute {
            if (debug) debugTaskOpen = true
            val result = try {
                // Only here, when the task before has really ended: lifted earlier, its "Dur" was forgotten and it went on.
                if (id > stoppedUpTo) {
                    executor.newTask()
                    confirmer?.newTask() // UD-3: a "Dur" stays in force for the rest of its own task only
                    if (id <= stoppedUpTo) stopNow()
                    work()
                } else {
                    crashed()
                }
            } catch (e: RuntimeException) {
                SafeLog.event(TAG, "run crashed: ${e.javaClass.simpleName}", SafeLog.Level.ERROR)
                crashed()
            } finally {
                debugTaskOpen = false
            }
            SafeLog.event(TAG, describe(result))
            main.post { onDone(result) }
        }
    }

    private val started = java.util.concurrent.atomic.AtomicInteger()

    /** Tasks up to this one were stopped, also those that had not begun. */
    @Volatile
    private var stoppedUpTo = 0

    fun stop() {
        stoppedUpTo = started.get()
        stopNow()
    }

    private fun stopNow() {
        executor.stop()
        agentHands?.stop()
        confirmer?.cancel() // an open or about-to-open step question ends with "no" (FG-23, UD-3)
    }

    fun shutdown() {
        stop()
        thread.shutdownNow()
    }

    private fun sleep(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (_: InterruptedException) {
            executor.stop() // service shutting down
            Thread.currentThread().interrupt()
        }
    }

    private companion object {
        const val TAG = "ScreenActions"
    }
}

/** The running service's action runner (null while the service is off); used by the debug screen. */
object ScreenActions {
    @Volatile
    var runner: ScreenActionRunner? = null
        internal set

    /** System moves (home, back, notifications, screenshot) of the running service; null while it is off (B2). */
    @Volatile
    var global: ((Int) -> Boolean)? = null

    /** The app plays on in a small floating window: opened anew it would stay in there, so it is brought back to full size first. */
    @Volatile
    var floating: ((String) -> Boolean)? = null
        internal set

    /** The package of the app in front; null = no service. */
    @Volatile
    var front: (() -> String?)? = null
        internal set

    /** The home screen is in front; null = no service. */
    @Volatile
    var onHome: (() -> Boolean)? = null
        internal set

    /** Everything the page in front says, also below its visible part; used only for a public page the assistant itself opened. */
    @Volatile
    var pageTexts: (() -> List<String>)? = null
        internal set

    /** What is written in front to be read, without buttons and the browser's own bars; null = no service. */
    @Volatile
    var readable: (() -> List<tr.yasliasistan.core.guide.PageReading.Piece>)? = null
        internal set

    /** The site the browser in front shows, as its own address bar tells it ("eczaneler.gen.tr"); null = not known. */
    @Volatile
    var pageHost: (() -> String?)? = null
        internal set

    /** Screen reader of the running service, for the "Ben yapayım" guide (reads only while a task or guide runs). */
    @Volatile
    var reader: ScreenReader? = null
        internal set

    /** "Ben yapayım" ring overlay of the running service (null while the service is off). */
    @Volatile
    var guide: tr.yasliasistan.app.overlay.TouchTraceOverlay? = null
        internal set
}

/**
 * The app gate of "Sen yap": every app except banks, protected system windows and the apps the user
 * turned off (FG-60, FG-78, KD-02). A bank is recognized by its package and by its own name.
 */
internal val AssistantAppPolicy = AppPolicy(
    labelOf = tr.yasliasistan.app.apps.AllowedApps::labelOf,
    removedNow = { tr.yasliasistan.app.apps.AllowedApps.removed.value },
)
