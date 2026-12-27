package tr.yasliasistan.app.device

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import tr.yasliasistan.app.BuildConfig
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.app.session.UNFLOAT_MS
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.guide.CommentSteps
import tr.yasliasistan.core.log.SafeLog

/**
 * "Bu videoya yorum yaz": the comments of what is open are opened, the approved text is typed and sent. When the
 * phone's own way does not lead to the box, [findWay] asks the cloud for it (never with the comment's text) and
 * remembers it for the next time.
 */
internal class CommentTask(private val context: Context, private val findWay: (String, () -> Unit) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    fun run(action: DailyAction.WriteComment, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed("Önce asistanın erişilebilirlik iznini açmanız gerekiyor."))
        // The video plays on in its small window: it is brought back to full size first.
        if (ScreenActions.floating?.invoke(YOUTUBE) == true) {
            context.packageManager.getLaunchIntentForPackage(YOUTUBE)?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            main.postDelayed({ open(CommentSteps(action.text), runner, done) }, UNFLOAT_MS)
        } else {
            open(CommentSteps(action.text), runner, done)
        }
    }

    private fun open(steps: CommentSteps, runner: tr.yasliasistan.app.accessibility.ScreenActionRunner, done: (DeviceResult) -> Unit) {
        runner.runTask(steps.open()) { outcome ->
            SafeLog.event("Comment", "open ${outcome::class.simpleName} closed=${steps.closed}")
            when {
                outcome is TaskOutcome.Completed -> write(steps, runner, done)
                outcome is TaskOutcome.Stopped || outcome is TaskOutcome.Declined -> done(STOPPED)
                steps.closed -> done(DeviceResult.Failed(DailyTexts.commentsClosed(), final = true))
                steps.unclear -> done(DeviceResult.Failed(DailyTexts.whichVideo(), final = true))
                // Not in an app at all: there is nothing to find a way in.
                outcome is TaskOutcome.HandedOver -> done(DeviceResult.Failed(DailyTexts.noCommentBox(), final = true))
                else -> findWay(WAY) { write(steps, runner, done) }
            }
        }
    }

    private fun write(steps: CommentSteps, runner: tr.yasliasistan.app.accessibility.ScreenActionRunner, done: (DeviceResult) -> Unit) {
        val dry = BuildConfig.DEBUG && dryRun
        val list = steps.write(dry) { b -> SafeLog.event("Comment", "send button at ${b.bounds.left},${b.bounds.top}") }
        runner.runTask(list) { outcome ->
            SafeLog.event("Comment", "write ${outcome::class.simpleName} written=${steps.written} dry=$dry")
            done(
                when {
                    outcome is TaskOutcome.Completed -> DeviceResult.Done(if (dry) "Deneme: gönder düğmesini buldum, basmadım." else DailyTexts.commented())
                    outcome is TaskOutcome.Stopped || outcome is TaskOutcome.Declined -> STOPPED
                    steps.written -> DeviceResult.Failed(DailyTexts.commentLeft(), final = true)
                    else -> DeviceResult.Failed(DailyTexts.noCommentBox(), final = true)
                },
            )
        }
    }

    companion object {
        private const val YOUTUBE = "com.google.android.youtube"
        private const val WAY = "Yorum yazma kutusunu aç"
        private val STOPPED = DeviceResult.Failed("Durdum.", final = true)

        /** Debug builds only: everything but the press on "send" (device tests never post anything). */
        @Volatile
        var dryRun = false
    }
}
