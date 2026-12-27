package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.Looper
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.app.voice.AssistantVoice
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.StoreDeed
import tr.yasliasistan.core.guide.StoreSteps
import tr.yasliasistan.core.log.SafeLog

/**
 * Fetches or renews an app from the phone's own store. The store's search link opens the results at once; the app is
 * found by its name there and its own button is pressed. Nothing that costs money is ever pressed.
 */
internal class StoreTask(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    fun run(a: DailyAction.StoreJob, done: (DeviceResult) -> Unit) {
        val link = "market://search?c=apps&q=" + Uri.encode(a.name)
        if (!open(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(StoreSteps.STORE)) && !open(Intent(Intent.ACTION_VIEW, Uri.parse(link)))) {
            return done(DeviceResult.Failed("Bu telefonda uygulama mağazasını açamadım.", final = true))
        }
        val runner = ScreenActions.runner ?: return done(DeviceResult.Done("${a.name} mağazada açık. Yükle düğmesine dokunun."))
        val steps = StoreSteps(a.name, a.deed)
        // The button, or first the card and then the button of its page.
        fun step() = TaskStep(steps, inPackage = StoreSteps.STORE, explore = ScrollDirection.DOWN, name = "Yükle", verify = false, approved = true, told = false, patienceMs = 7_000)
        fun look(left: Int) {
            runner.runTask(listOf(step(), TaskStep(StepPlanner.fixed(ScreenAction.Wait(REACT_MS)), explore = null))) { outcome ->
                SafeLog.event("StoreTask", "$outcome found=${steps.found}")
                when {
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    steps.found == StoreSteps.Found.INSTALLED -> done(DeviceResult.Done(if (a.deed == StoreDeed.UPDATE) "${a.name} zaten güncel." else "${a.name} telefonunuzda zaten yüklü."))
                    steps.found == StoreSteps.Found.COSTS -> done(DeviceResult.Failed("${a.name} ücretli bir uygulama. Satın alma işini sizin yapmanız gerekiyor.", final = true))
                    outcome is TaskOutcome.Completed && steps.found == StoreSteps.Found.READY -> {
                        tellWhenReady()
                        done(DeviceResult.Done(if (a.deed == StoreDeed.UPDATE) "${a.name} güncelleniyor." else "${a.name} iniyor. Bitince haber veririm."))
                    }
                    // The card was opened; its page has the button.
                    outcome is TaskOutcome.Completed && left > 0 -> look(left - 1)
                    else -> done(DeviceResult.Failed("Mağazada ${a.name} adında bir uygulama göremedim. Çıkanlar ekranda.", final = true))
                }
            }
        }
        main.postDelayed({ look(1) }, OPEN_MS)
    }

    /** The phone itself says when a new app is there; its own name is said then. */
    private fun tellWhenReady() {
        val app = context.applicationContext
        val added = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                val pkg = i.data?.schemeSpecificPart ?: return
                val label = runCatching { app.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } }.getOrNull() ?: return
                forget(app, this)
                SafeLog.event("StoreTask", "the new app is there")
                AssistantVoice.sayNow("$label yüklendi.")
            }
        }
        waiting?.let { forget(app, it) }
        waiting = added
        app.registerReceiver(added, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") })
        main.postDelayed({ if (waiting === added) forget(app, added) }, WAIT_MS)
    }

    private fun forget(app: Context, r: BroadcastReceiver) {
        runCatching { app.unregisterReceiver(r) }
        if (waiting === r) waiting = null
    }

    /** The phone's own window asks once more before anything is removed; that last touch stays the user's. */
    fun remove(a: DailyAction.RemoveApp): DeviceResult =
        if (open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.app.packageName, null)))) DeviceResult.Done("Son onay sizde: ekrandaki Kaldır ya da Tamam düğmesine dokunun.")
        else DeviceResult.Failed("Bu uygulamayı silemedim.")

    private fun open(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val OPEN_MS = 900L
        const val REACT_MS = 900L
        const val WAIT_MS = 15 * 60_000L
        var waiting: BroadcastReceiver? = null
    }
}
