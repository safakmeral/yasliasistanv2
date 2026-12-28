package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.app.session.UNFLOAT_MS
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.guide.VideoPick
import tr.yasliasistan.core.guide.ChannelPick
import tr.yasliasistan.core.log.SafeLog

/**
 * "Müslüm Gürses dinlemek istiyorum": YouTube's own search link opens the results (nothing is typed, and an
 * earlier video left open does not matter), then the first fitting video is touched.
 */
internal class PlayTask(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    /** [onMissing]: this phone has no YouTube app. */
    fun run(action: DailyAction.Play, done: (DeviceResult) -> Unit, onMissing: () -> Unit, again: Boolean = false) {
        // An earlier video plays on in a small floating window: a new one would open inside it, unseen.
        if (!again && ScreenActions.floating?.invoke(YOUTUBE) == true) {
            context.packageManager.getLaunchIntentForPackage(YOUTUBE)?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            main.postDelayed({ run(action, done, onMissing, again = true) }, UNFLOAT_MS)
            return
        }
        val link = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(action.query) + if (action.channel) ONLY_CHANNELS else "")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, link).setPackage(YOUTUBE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        } catch (e: ActivityNotFoundException) {
            return onMissing()
        } catch (e: SecurityException) {
            return onMissing()
        }
        val runner = ScreenActions.runner ?: return done(DeviceResult.Done("Videolar ekranda."))
        main.postDelayed({
            runner.runTask(listOf(TaskStep(if (action.channel) ChannelPick(action.query) else VideoPick(action.query), inPackage = YOUTUBE, explore = ScrollDirection.DOWN, name = if (action.channel) "kanal" else "video", patienceMs = 9_000, told = false))) { outcome ->
                SafeLog.event("Play", "$outcome")
                done(
                    when (outcome) {
                        is TaskOutcome.Completed -> DeviceResult.Done(if (action.channel) "Kanal ekranda." else DailyTexts.played(action.watch))
                        is TaskOutcome.Stopped, is TaskOutcome.Declined -> DeviceResult.Failed("Durdum.", final = true)
                        else -> DeviceResult.Done(if (action.channel) "Kanallar ekranda, istediğinize dokunun." else "Sonuçlar ekranda ama istediğiniz videoyu seçemedim.")
                    },
                )
            }
        }, OPEN_MS)
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val OPEN_MS = 900L

        /** The filter YouTube itself puts into its address for "only channels". */
        const val ONLY_CHANNELS = "&sp=EgIQAg%253D%253D"
    }
}
