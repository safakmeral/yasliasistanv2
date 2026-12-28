package tr.yasliasistan.app.device

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.ScreenDeed
import tr.yasliasistan.core.guide.DeedButton
import tr.yasliasistan.core.guide.LabelTap
import tr.yasliasistan.core.log.SafeLog

/** Presses one button of the app in front ("beğen", "tam ekran yap"); [onMissing] when the page shows no such button. */
internal class PressTask {
    private val main = Handler(Looper.getMainLooper())

    fun run(a: DailyAction.Press, done: (DeviceResult) -> Unit, onMissing: () -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        // The home screen has no video to like and no comments to close: said at once, nothing is looked for.
        if (a.deed.ofThePage && a.deed != ScreenDeed.CLOSE_POPUP && ScreenActions.onHome?.invoke() == true) return done(DeviceResult.Failed(ON_HOME, final = true))
        val button = DeedButton(a.deed)
        fun press(last: Boolean) {
            val step = TaskStep(button, explore = null, name = "düğme", verify = false, approved = true, told = false, patienceMs = if (last) 1_500 else 400)
            runner.runTask(listOf(step)) { outcome ->
                SafeLog.event(TAG, "press ${a.deed}: $outcome already=${button.already}")
                when {
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    outcome is TaskOutcome.Completed -> done(DeviceResult.Done(if (button.already) "Bu zaten yapılmış." else DailyTexts.pressed(a.deed)))
                    !last && DeedButton.hidesButtons(a.deed) -> runner.runTask(listOf(TaskStep(tr.yasliasistan.core.guide.PlayBar.buttons, explore = null, verify = false, approved = true, told = false))) { press(last = true) }
                    !last -> press(last = true)
                    else -> onMissing()
                }
            }
        }
        press(last = false)
    }

    fun nth(a: DailyAction.OpenNth, done: (DeviceResult) -> Unit, onMissing: () -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val picture = a.kind == tr.yasliasistan.core.decision.NthKind.PICTURE
        val result = a.kind == tr.yasliasistan.core.decision.NthKind.RESULT
        val pick = if (picture) tr.yasliasistan.core.guide.PicturePick(a.index) else if (result) tr.yasliasistan.core.guide.ResultPick(a.index) else tr.yasliasistan.core.guide.VideoPick.Nth(a.index)
        val step = TaskStep(pick, explore = if (picture || result) null else tr.yasliasistan.core.action.ScrollDirection.DOWN, name = if (picture) "resim" else if (result) "sonuç" else "video", verify = false, told = false, patienceMs = if (a.kind == tr.yasliasistan.core.decision.NthKind.VIDEO) 700 else 2_000)
        // The front page of a channel mixes old and new; its list of videos begins with the newest.
        if (a.kind == tr.yasliasistan.core.decision.NthKind.NEWEST_VIDEO) {
            val tab = TaskStep(LabelTap(listOf("Videolar", "Videos")), explore = null, name = "Videolar", verify = false, approved = true, told = false, patienceMs = 1_200)
            return runner.runTask(listOf(tab)) { first ->
                if (first is TaskOutcome.Stopped) done(DeviceResult.Failed("Durdum.", final = true))
                else main.postDelayed({ nth(DailyAction.OpenNth(0), done, onMissing) }, SWITCH_MS)
            }
        }
        runner.runTask(listOf(step)) { outcome ->
            when (outcome) {
                is TaskOutcome.Completed -> { if (result) Reading.opened(); done(DeviceResult.Done("Açıldı.")) }
                is TaskOutcome.Stopped, is TaskOutcome.Declined -> done(DeviceResult.Failed("Durdum.", final = true))
                else -> onMissing()
            }
        }
    }

    /** The speed or the picture quality of the video in front; [onMissing] when its player has no such menu. */
    fun player(a: DailyAction.SetPlayer, done: (DeviceResult) -> Unit, onMissing: () -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val m = tr.yasliasistan.core.guide.PlayerMenu(a)
        fun step(p: StepPlanner, patience: Long) = TaskStep(p, explore = null, name = "video", verify = false, approved = true, told = false, patienceMs = patience)
        val steps = listOf(step(tr.yasliasistan.core.guide.PlayBar.buttons, 300), step(m.menu, 900), step(m.row, 1_500)) + List(m.turns) { step(m.value, 1_500) } + step(m.close, 0)
        runner.runTask(steps) { outcome ->
            SafeLog.event(TAG, "player ${outcome::class.java.simpleName} done=${outcome.stepsDone}")
            when {
                outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                outcome is TaskOutcome.Completed -> done(DeviceResult.Done(DailyTexts.playerDone(a)))
                else -> onMissing()
            }
        }
    }

    /** Everything the list of open apps offers to end at once; the assistant itself goes on. */
    fun closeApps(done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_RECENTS)
        val all = LabelTap(listOf("Tümünü kapat", "Tümünü temizle", "Hepsini kapat", "Hepsini temizle", "Temizle", "Close all", "Clear all"))
        main.postDelayed({
            runner.runTask(listOf(TaskStep(all, explore = tr.yasliasistan.core.action.ScrollDirection.LEFT, name = "Tümünü kapat", verify = false, approved = true, told = false, patienceMs = 2_000))) { outcome ->
                SafeLog.event(TAG, "close apps: $outcome")
                if (outcome is TaskOutcome.Completed) done(DeviceResult.Done("Açık uygulamaları kapattım."))
                else {
                    ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_HOME)
                    done(DeviceResult.Done("Kapatılacak açık uygulama yok."))
                }
            }
        }, OPEN_MS)
    }

    /** The list of open apps opened twice goes back to the one before. */
    fun previousApp(done: (DeviceResult) -> Unit) {
        val global = ScreenActions.global ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        main.postDelayed({
            global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            done(DeviceResult.Done("Önceki uygulamaya döndüm."))
        }, SWITCH_MS)
    }

    /** The video's own bar first (YouTube does not listen to the forward key); a player that is not on the screen gets the key. */
    fun seek(seconds: Int?, key: tr.yasliasistan.core.decision.MediaKey, done: (DeviceResult) -> Unit, byKey: () -> DeviceResult) {
        val pressed = { byKey().let { if (it is DeviceResult.Done && it.text == DailyTexts.mediaDone(key)) DeviceResult.Done(DailyTexts.seekTried()) else it } }
        val runner = ScreenActions.runner ?: return done(pressed())
        fun step(p: tr.yasliasistan.core.action.StepPlanner, patience: Long) = TaskStep(p, explore = null, name = "çubuk", verify = false, approved = true, told = false, patienceMs = patience)
        fun attempt(hidden: Boolean) {
            val bar = tr.yasliasistan.core.guide.PlayBar.Seek(seconds)
            val show = if (hidden) listOf(step(tr.yasliasistan.core.guide.PlayBar.show, 0)) else emptyList()
            runner.runTask(show + listOf(step(bar.first, 700), step(bar.second, 700), step(bar.check, 1_200))) { outcome ->
                SafeLog.event(TAG, "seek hidden=$hidden ${outcome::class.java.simpleName}")
                when {
                    outcome is TaskOutcome.Completed -> done(DeviceResult.Done(DailyTexts.mediaDone(key)))
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed(null, final = true))
                    outcome.stepsDone == 0 && !hidden -> attempt(hidden = true)
                    else -> done(pressed())
                }
            }
        }
        attempt(hidden = false)
    }

    companion object {
        private const val ON_HOME = "Şu an ana ekrandasınız. Önce ilgili sayfayı ya da videoyu açalım."
        const val TAG = "PressTask"
        private const val OPEN_MS = 700L
        private const val SWITCH_MS = 450L
    }
}
