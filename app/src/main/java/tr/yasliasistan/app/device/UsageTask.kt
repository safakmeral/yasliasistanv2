package tr.yasliasistan.app.device

import android.os.Handler
import android.os.Looper
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhonePage
import tr.yasliasistan.core.guide.UsageReading

/** Pages that hold an answer are not only opened: what stands there is read on the phone and said. */
internal class UsageTask(private val scrollDown: ((DeviceResult) -> Unit) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    /** [opened] is the result of opening the page; it is what is said when nothing can be read there. */
    fun run(a: DailyAction.OpenPage, opened: DeviceResult, done: (DeviceResult) -> Unit) {
        val read: ((List<String>) -> String?)? = when (a.page) {
            PhonePage.BATTERY_USE -> { t -> UsageReading.batterySaid(UsageReading.battery(t).filter { it.percent < WHOLE }) }
            PhonePage.DATA_USAGE -> { t -> UsageReading.dataUsed(t)?.let(UsageReading::dataSaid) }
            else -> null
        }
        if (read == null || opened !is DeviceResult.Done || ScreenActions.pageTexts == null) return done(opened)
        look(read, opened, 0, 0, done)
    }

    private fun look(read: (List<String>) -> String?, opened: DeviceResult.Done, tries: Int, scrolls: Int, done: (DeviceResult) -> Unit) {
        main.postDelayed({
            val said = ScreenActions.pageTexts?.invoke()?.let(read)
            when {
                said != null -> done(opened.copy(text = said))
                tries < TRIES -> look(read, opened, tries + 1, scrolls, done)
                scrolls < SCROLLS -> scrollDown { r -> if (r is DeviceResult.Done) look(read, opened, TRIES - 1, scrolls + 1, done) else done(if ((r as? DeviceResult.Failed)?.text == "Durdum.") r else opened) }
                else -> done(opened)
            }
        }, POLL_MS)
    }

    private companion object {
        const val POLL_MS = 450L
        const val TRIES = 2
        const val SCROLLS = 2

        /** The scale of a graph, not the share of an app. */
        const val WHOLE = 99.9
    }
}
