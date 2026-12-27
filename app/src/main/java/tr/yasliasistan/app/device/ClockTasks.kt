package tr.yasliasistan.app.device

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import tr.yasliasistan.app.accessibility.ScreenActionRunner
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.StepProblem
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.guide.AlarmOff
import tr.yasliasistan.core.guide.CancelTimer
import tr.yasliasistan.core.guide.SeenOnPage
import tr.yasliasistan.core.guide.TimerFace
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.screen.ScreenSnapshot
import java.time.Instant
import java.time.ZoneId

/** The timer the assistant started last; memory only. */
internal object RunningTimer {
    @Volatile var endsAt = 0L
    @Volatile var label: String? = null

    fun started(t: DailyAction.StartTimer) {
        endsAt = SystemClock.elapsedRealtime() + t.seconds * 1000L
        label = t.label
    }

    /** Found running on the clock's own page. */
    fun set(leftSeconds: Int) {
        endsAt = SystemClock.elapsedRealtime() + leftSeconds * 1000L
        label = null
    }

    /** Seconds to go; null = none is known to run. */
    fun left(): Int? = if (endsAt == 0L) null else ((endsAt - SystemClock.elapsedRealtime()) / 1000).toInt().takeIf { it > 0 }
}

/**
 * Turning alarms and timers off in the phone's own clock app. The user has asked for exactly this switch, so
 * it is touched without another question. What is said at the end comes from what was found.
 */
internal class ClockTasks(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    fun cancelAlarm(a: DailyAction.CancelAlarm, done: (DeviceResult) -> Unit) {
        val next = nextAlarm()
        // No alarm of the phone is on: nothing has to be opened to know that.
        if (next == null) return done(DeviceResult.Done("Açık alarmınız yok."))
        // "Alarmı kapat" without an hour: the one that rings next.
        val wanted = if (a.hour == null && !a.all) DailyAction.CancelAlarm(next.first, next.second) else a
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        if (!open(AlarmClock.ACTION_SHOW_ALARMS)) return done(DeviceResult.Failed("Saat uygulamasını açamadım."))
        main.postDelayed({ search(Search(wanted), runner, done) }, OPEN_MS)
    }

    /** How far one search has come: the list may open in its middle, so it is looked through downwards, then upwards. */
    private class Search(val alarm: DailyAction.CancelAlarm) {
        var switched = 0
        var rounds = 0
        var direction = ScrollDirection.DOWN
        var seenOff = false
        private var last: List<String?>? = null

        /** Nothing moved since the last look: this end of the list is reached (the list itself always claims more). */
        fun atEnd(screen: ScreenSnapshot?): Boolean {
            val now = screen?.elements?.map { it.label }
            return (now == last).also { last = now }
        }
    }

    private fun search(s: Search, runner: ScreenActionRunner, done: (DeviceResult) -> Unit) {
        val a = s.alarm
        val off = AlarmOff(a.hour, a.minute)
        val step = TaskStep(off, explore = s.direction, name = "alarm", verify = false, approved = true, told = false, patienceMs = if (s.rounds == 0 && s.switched == 0 && s.direction == ScrollDirection.DOWN) 1_200 else 250)
        runner.runTask(listOf(step, TaskStep(StepPlanner.fixed(ScreenAction.Wait(REACT_MS)), explore = null))) { outcome ->
            SafeLog.event(TAG, "alarm off: $outcome ${s.direction} round=${s.rounds}")
            s.seenOff = s.seenOff || off.seenOff
            when {
                outcome is TaskOutcome.Completed -> {
                    s.switched++
                    s.rounds = 0
                    if (a.all && s.switched < MAX_ALARMS) search(s, runner, done) else finished(a, outcome, done)
                }
                outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                outcome is TaskOutcome.NeedsUser && outcome.problem == StepProblem.NOT_FOUND -> when {
                    a.all && nextAlarm() == null -> done(DeviceResult.Done(DailyTexts.alarmOff(a, already = s.switched == 0), back = true))
                    // The scroll limit of one task ended before the list did.
                    !s.atEnd(outcome.screen) && s.rounds < MAX_ROUNDS -> {
                        s.rounds++
                        search(s, runner, done)
                    }
                    s.direction == ScrollDirection.DOWN -> {
                        s.direction = ScrollDirection.UP
                        s.rounds = 0
                        search(s, runner, done)
                    }
                    a.all -> done(DeviceResult.Failed("Gördüğüm alarmları kapattım ama ${nextAlarm()?.let { DailyTexts.time(it.first, it.second) }} için hâlâ açık bir alarm var."))
                    s.seenOff -> done(DeviceResult.Done(DailyTexts.alarmOff(a, already = true), back = true))
                    else -> done(DeviceResult.Failed(DailyTexts.noSuchAlarm(a), final = true))
                }
                else -> done(DeviceResult.Failed(outcome.message ?: "Alarmı kapatamadım. Alarmlarınız ekranda."))
            }
        }
    }

    /** The switch was touched; the screen has to show it off before that is said. */
    private fun finished(a: DailyAction.CancelAlarm, outcome: TaskOutcome, done: (DeviceResult) -> Unit) {
        val stillOn = outcome.screen?.let { AlarmOff(a.hour, a.minute).plan(it) } != null
        done(if (stillOn) DeviceResult.Failed("Alarmın düğmesine dokundum ama kapanmadı. Alarmlarınız ekranda.") else DeviceResult.Done(DailyTexts.alarmOff(a, already = false), back = true))
    }

    fun cancelTimer(done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        if (!open(AlarmClock.ACTION_SHOW_TIMERS)) return done(DeviceResult.Failed("Saat uygulamasını açamadım."))
        val ours = RunningTimer.left()
        main.postDelayed({
            press(runner, { RunningTimer.left() }) { found ->
                when (found) {
                    true -> done(DeviceResult.Done("Zamanlayıcıyı kapattım.", back = true)).also { RunningTimer.endsAt = 0 }
                    // Ours is not there (the user changed it by hand): the one that is shown.
                    false -> if (ours == null) done(DeviceResult.Done("Çalışan bir zamanlayıcı yok.", back = true)) else press(runner, { null }) { any ->
                        RunningTimer.endsAt = 0
                        done(DeviceResult.Done(if (any == true) "Zamanlayıcıyı kapattım." else "Çalışan bir zamanlayıcı yok.", back = true))
                    }
                    null -> done(DeviceResult.Failed("Durdum.", final = true))
                }
            }
        }, OPEN_MS)
    }

    /** Presses "İptal et" of that timer and waits until the page shows it gone. true = gone, false = not found, null = stopped. */
    private fun press(runner: ScreenActionRunner, left: () -> Int?, done: (Boolean?) -> Unit) {
        val cancel = TaskStep(CancelTimer(left), explore = ScrollDirection.LEFT, name = "İptal et", verify = false, approved = true, told = false, patienceMs = 2_000)
        var before = 0
        val seen = TaskStep(SeenOnPage { s -> before = CancelTimer.buttons(s).size; true }, explore = null, verify = false, told = false)
        val gone = TaskStep(
            SeenOnPage(steadyMs = STEADY_MS) { s -> left()?.let { TimerFace.find(s, it) == null } ?: (CancelTimer.buttons(s).size < before || before == 0) },
            explore = null, verify = false, told = false, patienceMs = 3_000,
        )
        runner.runTask(listOf(seen, cancel, gone)) { outcome ->
            SafeLog.event(TAG, "timer off: $outcome")
            done(if (outcome is TaskOutcome.Completed) true else if (outcome is TaskOutcome.Stopped) null else false)
        }
    }

    /**
     * The clock app cannot change a running timer from outside: it is ended and started again with what is left. What is
     * said comes from the page: the old time has to be gone before the new one is asked for (One UI swallows both when
     * they follow each other at once), and the new time has to be there before "ekledim" is said.
     */
    fun extendTimer(a: DailyAction.ExtendTimer, run: (DailyAction) -> DeviceResult, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val known = RunningTimer.left()
        if (known != null && known + a.by !in MIN_LEFT_S..DailyAction.StartTimer.MAX_SECONDS) {
            return done(DeviceResult.Failed("O kadar kısaltamam, zaten ${DailyTexts.length(known)} kaldı.", final = true))
        }
        if (!open(AlarmClock.ACTION_SHOW_TIMERS)) return done(DeviceResult.Failed("Saat uygulamasını açamadım."))
        main.postDelayed({
            if (known != null) replace(a, runner, run, done) else {
                // Started by hand, or before the assistant was last closed: the page tells how much is left.
                var left: Int? = null
                val look = TaskStep(SeenOnPage { s -> TimerFace.only(s)?.also { left = it } != null }, explore = null, verify = false, told = false, patienceMs = 1_500)
                runner.runTask(listOf(look)) {
                    val now = left
                    when {
                        now != null -> { RunningTimer.set(now); replace(a, runner, run, done) }
                        a.by < 0 -> done(DeviceResult.Failed("Çalışan bir zamanlayıcı yok.", final = true))
                        else -> begin(a.by, runner, run, done) { "Süre dolmuştu. ${DailyTexts.length(it)} yeniden başladı." }
                    }
                }
            }
        }, OPEN_MS)
    }

    private fun replace(a: DailyAction.ExtendTimer, runner: ScreenActionRunner, run: (DailyAction) -> DeviceResult, done: (DeviceResult) -> Unit) {
        val end = RunningTimer.endsAt + a.by * 1000L
        press(runner, { RunningTimer.left() }) { gone ->
            if (gone == null) return@press done(DeviceResult.Failed("Durdum.", final = true))
            if (!gone) return@press done(DeviceResult.Failed("Süreyi değiştiremedim, zamanlayıcınız eski süresiyle ekranda.", final = true))
            begin(((end - SystemClock.elapsedRealtime()) / 1000).toInt().coerceAtLeast(1), runner, run, done) { DailyTexts.extended(a, it) }
        }
    }

    /** Starts a timer and looks at the page whether it really counts; once more when it does not. */
    private fun begin(seconds: Int, runner: ScreenActionRunner, run: (DailyAction) -> DeviceResult, done: (DeviceResult) -> Unit, again: Boolean = true, said: (Int) -> String) {
        val result = run(DailyAction.StartTimer(seconds, RunningTimer.label))
        if (result !is DeviceResult.Done) return done(result)
        main.postDelayed({
            open(AlarmClock.ACTION_SHOW_TIMERS)
            val counts = TaskStep(SeenOnPage { s -> RunningTimer.left()?.let { TimerFace.find(s, it) } != null }, explore = null, verify = false, told = false, patienceMs = 3_000)
            runner.runTask(listOf(counts)) { outcome ->
                SafeLog.event(TAG, "timer counts: $outcome")
                when {
                    outcome is TaskOutcome.Completed -> done(DeviceResult.Done(said(seconds)))
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    again && RunningTimer.left() != null -> begin(RunningTimer.left()!!, runner, run, done, again = false, said = said)
                    else -> done(DeviceResult.Failed("Zamanlayıcıyı yeniden başlattım ama ekranda göremedim. Bir bakar mısınız?", final = true))
                }
            }
        }, REACT_MS)
    }

    /** The new alarm first, so that in no case none is left. */
    fun moveAlarm(m: DailyAction.MoveAlarm, run: (DailyAction) -> DeviceResult, done: (DeviceResult) -> Unit) {
        val set = run(m.to)
        if (set !is DeviceResult.Done) return done(set)
        main.postDelayed({
            cancelAlarm(DailyAction.CancelAlarm(m.from.hour, m.from.minute)) { off -> done(DeviceResult.Done(DailyTexts.moved(m, oldIsOff = off is DeviceResult.Done), back = true)) }
        }, REACT_MS)
    }

    private fun nextAlarm(): Pair<Int, Int>? {
        val info = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
        val at = Instant.ofEpochMilli(info.triggerTime).atZone(ZoneId.systemDefault())
        return at.hour to at.minute
    }

    private fun open(action: String): Boolean = try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val TAG = "ClockTasks"
        const val OPEN_MS = 900L
        const val REACT_MS = 500L
        const val MIN_LEFT_S = 3
        const val STEADY_MS = 600L
        const val MAX_ROUNDS = 6
        const val MAX_ALARMS = 30
    }
}
