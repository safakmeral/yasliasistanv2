package tr.yasliasistan.app.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.typing.TypedCommands
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep

/**
 * DEBUG BUILDS ONLY: what the assistant sees of the app in front (tag ScreenProbe); touches nothing. No page is
 * opened, or a video would shrink to its small window. With "b64" the command is typed instead.
 *   adb shell am broadcast -n tr.yasliasistan.app/.device.ScreenProbeReceiver
 */
class ScreenProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.hasExtra("dry")) CommentTask.dryRun = intent.getBooleanExtra("dry", true)
        // The scan of the home screen without a press on "Şimdi bak": --ez scan true
        if (intent.hasExtra("scan")) return Unit.also { HomeScan.start(context.applicationContext) }
        if (intent.hasExtra("wake")) return tr.yasliasistan.app.wake.WakeSettings.set(intent.getBooleanExtra("wake", true))
        if (intent.hasExtra("ear")) return tr.yasliasistan.core.consent.ConsentPurpose.VOICE_TRANSFER.let {
            if (intent.getBooleanExtra("ear", false)) tr.yasliasistan.app.privacy.AppConsents.grant(it) else tr.yasliasistan.app.privacy.AppConsents.refuse(it)
        }
        intent.getStringExtra("b64")?.let { return run { TypedCommands.submit(String(Base64.decode(it, Base64.DEFAULT), Charsets.UTF_8)) } }
        val step = TaskStep(StepPlanner { s ->
            s.elements.forEach { e ->
                val flags = listOfNotNull("tap".takeIf { e.clickable }, "edit".takeIf { e.editable }, "off".takeIf { !e.enabled }, "list".takeIf { e.inListItem }, "focus".takeIf { e.focused }, "head".takeIf { e.heading })
                Log.i("ScreenProbe", "${e.id} ${e.role} ${e.bounds.left},${e.bounds.top},${e.bounds.right},${e.bounds.bottom} $flags ${e.packageName?.substringAfterLast('.')} ${e.viewId?.substringAfterLast('/')} | ${e.labelSource} | ${e.label?.take(50)?.replace('\n', ' ')}")
            }
            Log.i("ScreenProbe", "END ${s.elements.size}")
            ScreenAction.Wait(1)
        }, explore = null, verify = false, told = false)
        ScreenActions.runner?.runTaskDebug(listOf(step)) { Log.i("ScreenProbe", "outcome $it") } ?: Log.i("ScreenProbe", "END no service")
    }
}
