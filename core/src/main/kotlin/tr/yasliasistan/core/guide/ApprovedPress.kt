package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** What the user said "evet" to; toString never shows it. */
sealed interface PressTarget {
    class Call(val number: String) : PressTarget {
        override fun toString() = "Call"
    }

    /** [person]: the name the open chat must carry (WhatsApp); null = not checked by name (SMS form). */
    class Send(val text: String, val person: String?) : PressTarget {
        override fun toString() = "Send"
    }
}

/**
 * Presses the call or send button for exactly what was read back (B2). The button is pressed only
 * when the approved number or text is on the screen in the right app; otherwise the task goes to the
 * user and nothing is pressed.
 */
object ApprovedPress {

    fun steps(target: PressTarget, pkg: String): List<TaskStep> {
        val wait = TaskStep(StepPlanner.fixed(ScreenAction.Wait(LOAD_MS)), explore = null)
        // A slow phone may still be opening the app: look a few times before giving up.
        val ready = TaskStep(StepPlanner { s -> ScreenAction.Wait(if (find(target, s, pkg) != null) 1 else LOAD_MS) }, explore = null)
        val press = TaskStep(
            StepPlanner { s -> find(target, s, pkg) ?: ScreenAction.HandOver(HandOverReason.USER_CHOICE) },
            inPackage = pkg,
            explore = null,
            verify = false,
            approved = true,
            told = false,
        )
        return listOf(wait, ready, ready, press)
    }

    private fun find(target: PressTarget, screen: ScreenSnapshot, pkg: String): ScreenAction? = when (target) {
        is PressTarget.Call ->
            if (CallButtonLocator.showsNumber(screen, pkg, target.number)) CallButtonLocator.find(screen, pkg) else null
        is PressTarget.Send ->
            if (showsText(screen, pkg, target.text) && !wrongChat(screen, target.person)) SendButtonLocator.find(screen, pkg)?.element else null
    }?.let { ScreenAction.Tap(ElementRef.of(it)) }

    /** The message box holds the approved text (the screen reader cuts long texts, so the start counts). */
    private fun showsText(screen: ScreenSnapshot, pkg: String, text: String): Boolean {
        val want = TurkishText.normalize(text).take(COMPARE)
        return screen.elements.any { e -> e.packageName == pkg && e.editable && !e.secret && e.label != null && TurkishText.normalize(e.label).startsWith(want) }
    }

    private fun wrongChat(screen: ScreenSnapshot, person: String?): Boolean =
        person != null && PhotoGuideScreens.isOtherChat(screen, person.trim().split(' ').first())

    private const val LOAD_MS = 1_500L
    private const val COMPARE = 60
}
