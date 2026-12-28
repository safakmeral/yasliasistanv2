package tr.yasliasistan.app.device

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.guide.LabelTap
import tr.yasliasistan.core.log.SafeLog

/**
 * The alarm that rings now. The button the clock itself shows is pressed; where it cannot be found the clock is asked
 * through Android's own request. Whether it worked is heard: the alarm sound is over or it is not. Nothing is done when
 * nothing rings, so an alarm of another day is never touched.
 */
internal class RingingTask(private val context: Context, private val sound: SoundControl) {
    private val main = Handler(Looper.getMainLooper())

    fun run(a: DailyAction.Ringing, done: (DeviceResult) -> Unit) {
        if (!sound.alarmRings()) return done(DeviceResult.Done(DailyTexts.nothingRings()))
        press(if (a.snooze == null) STOP else SNOOZE) {
            whenQuiet(a, done) {
                ask(a)
                whenQuiet(a, done) { done(DeviceResult.Failed(if (a.snooze == null) "Alarmı susturamadım. Ekrandaki Kapat düğmesine dokunun." else "Alarmı erteleyemedim. Ekrandaki Ertele düğmesine dokunun.", final = true)) }
            }
        }
    }

    private fun whenQuiet(a: DailyAction.Ringing, done: (DeviceResult) -> Unit, otherwise: () -> Unit) {
        main.postDelayed({ if (sound.alarmRings()) otherwise() else done(DeviceResult.Done(DailyTexts.ringingDone(a))) }, SETTLE_MS)
    }

    private fun press(names: List<String>, then: () -> Unit) {
        val runner = ScreenActions.runner ?: return then()
        val button = LabelTap(names)
        // Only a button of the clock, or of its notification: "Kapat" may stand on any other page too.
        val planner = StepPlanner { s -> s.elements.firstOrNull { ofTheClock(it.packageName) && button.tappable(it) }?.let { ScreenAction.Tap(tr.yasliasistan.core.action.ElementRef.of(it)) } }
        runner.runTask(listOf(TaskStep(planner, explore = null, name = "alarm", verify = false, approved = true, told = false, patienceMs = LOOK_MS))) { outcome ->
            SafeLog.event("Ringing", "button: $outcome")
            then()
        }
    }

    private fun ask(a: DailyAction.Ringing) {
        if (!sound.alarmRings()) return
        val intent = if (a.snooze == null) Intent(AlarmClock.ACTION_DISMISS_ALARM) else Intent(AlarmClock.ACTION_SNOOZE_ALARM).apply { if (a.snooze!! > 0) putExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, a.snooze!!) }
        val sent = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        SafeLog.event("Ringing", "asked the clock: $sent")
    }

    private fun ofTheClock(p: String?) = p != null && (p == "com.android.systemui" || CLOCK.containsMatchIn(p))

    private companion object {
        val STOP = listOf("Kapat", "Alarmı kapat", "Durdur", "Sustur", "Bitir", "Dismiss", "Stop", "Turn off")
        val SNOOZE = listOf("Ertele", "Alarmı ertele", "Snooze")
        val CLOCK = Regex("clock|alarm", RegexOption.IGNORE_CASE)
        const val LOOK_MS = 900L
        const val SETTLE_MS = 900L
    }
}
