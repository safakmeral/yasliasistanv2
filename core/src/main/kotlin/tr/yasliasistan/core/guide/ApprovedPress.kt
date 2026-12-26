package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** What the user said "evet" to; toString never shows it. */
sealed interface PressTarget {
    class Call(val number: String) : PressTarget {
        override fun toString() = "Call"
    }

    /** A WhatsApp call from the chat of [person], whose name the chat must carry. */
    class AppCall(val person: String, val video: Boolean) : PressTarget {
        override fun toString() = "AppCall"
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
        if (target is PressTarget.AppCall) return callSteps(target, pkg)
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
        if (target !is PressTarget.Send) return listOf(wait, ready, ready, press)
        // Still in the box a moment later: the button took the press but did nothing. Once more, with a touch.
        val settle = TaskStep(StepPlanner.fixed(ScreenAction.Wait(SENT_MS)), explore = null)
        val again = TaskStep(
            StepPlanner { s -> (find(target, s, pkg) as? ScreenAction.Tap)?.copy(touch = true) ?: ScreenAction.Wait(1) },
            explore = null, verify = false, approved = true, told = false,
        )
        val sent = TaskStep(StepPlanner { s -> if (find(target, s, pkg) == null) ScreenAction.Wait(1) else ScreenAction.HandOver(HandOverReason.USER_CHOICE) }, explore = null)
        return listOf(wait, ready, ready, press, settle, again, settle, sent)
    }

    /** The call button once more, with a finger's touch; only for a call that has not begun. */
    fun touchCall(target: PressTarget.Call, pkg: String): List<TaskStep> = listOf(
        TaskStep(
            StepPlanner { s -> (find(target, s, pkg) as? ScreenAction.Tap)?.copy(touch = true) ?: ScreenAction.HandOver(HandOverReason.USER_CHOICE) },
            inPackage = pkg, explore = null, verify = false, approved = true, told = false,
        ),
    )

    private fun find(target: PressTarget, screen: ScreenSnapshot, pkg: String): ScreenAction? = when (target) {
        is PressTarget.Call ->
            if (CallButtonLocator.showsNumber(screen, pkg, target.number)) CallButtonLocator.find(screen, pkg) else null
        is PressTarget.AppCall -> callButton(target, screen, pkg)
        is PressTarget.Send ->
            if (showsText(screen, pkg, target.text) && !wrongChat(screen, target.person)) SendButtonLocator.find(screen, pkg)?.element else null
    }?.let { ScreenAction.Tap(ElementRef.of(it)) }

    /**
     * WhatsApp shows a camera and a phone button at the top of the chat; newer versions one button that opens a small
     * list, and some ask "Aramayı başlat?" once more. Every press belongs to the call the user said yes to; without
     * the right person's name at the top nothing is pressed.
     */
    private fun callSteps(target: PressTarget.AppCall, pkg: String): List<TaskStep> {
        var listOpened = false
        val look = TaskStep(StepPlanner { s -> ScreenAction.Wait(if (callButton(target, s, pkg) != null) 1 else LOAD_MS) }, explore = null)
        fun press(find: (ScreenSnapshot) -> ScreenAction) =
            TaskStep(StepPlanner(find), explore = null, verify = false, approved = true, told = false)
        return listOf(
            look, look, look,
            press { s ->
                val button = callButton(target, s, pkg)
                listOpened = button != null && viewName(button) == BOTH_ID
                button?.let { ScreenAction.Tap(ElementRef.of(it)) } ?: ScreenAction.HandOver(HandOverReason.USER_CHOICE)
            },
            press { s ->
                if (!listOpened) {
                    ScreenAction.Wait(1)
                } else {
                    s.elements.firstOrNull { it.packageName == pkg && it.clickable && viewName(it) != BOTH_ID && says(it, target.video) }
                        ?.let { ScreenAction.Tap(ElementRef.of(it)) } ?: ScreenAction.HandOver(HandOverReason.USER_CHOICE)
                }
            },
            press { s ->
                s.elements.firstOrNull { it.packageName == pkg && it.clickable && viewName(it) == "button1" && TurkishText.normalize(it.label.orEmpty()) in START_WORDS }
                    ?.let { ScreenAction.Tap(ElementRef.of(it)) } ?: ScreenAction.Wait(1)
            },
        )
    }

    private fun callButton(t: PressTarget.AppCall, s: ScreenSnapshot, pkg: String): ScreenElement? {
        val title = PhotoGuideScreens.chatTitle(s, pkg) ?: return null
        if (TurkishText.tokens(title) != TurkishText.tokens(t.person)) return null
        val all = s.elements.filter { it.packageName == pkg && it.clickable && it.enabled && it.bounds.bottom <= s.elements.maxOf { e -> e.bounds.bottom } / 4 }
        return all.firstOrNull { viewName(it) == if (t.video) VIDEO_ID else VOICE_ID } ?: all.firstOrNull { says(it, t.video) } ?: all.firstOrNull { viewName(it) == BOTH_ID }
    }

    private fun viewName(e: ScreenElement) = e.viewId?.substringAfterLast('/')

    private fun says(e: ScreenElement, video: Boolean) =
        TurkishText.normalize(e.label.orEmpty().substringBefore(',')).trim() in if (video) VIDEO_WORDS else VOICE_WORDS

    /** The message box holds the approved text (the screen reader cuts long texts, so the start counts). */
    private fun showsText(screen: ScreenSnapshot, pkg: String, text: String): Boolean {
        val want = TurkishText.normalize(text).take(COMPARE)
        return screen.elements.any { e -> e.packageName == pkg && e.editable && !e.secret && e.label != null && TurkishText.normalize(e.label).startsWith(want) }
    }

    private fun wrongChat(screen: ScreenSnapshot, person: String?): Boolean =
        person != null && PhotoGuideScreens.isOtherChat(screen, person.trim().split(' ').first())

    private const val VIDEO_ID = "action_videocall"
    private const val VOICE_ID = "action_call"
    private const val BOTH_ID = "action_unified_call"
    private val VIDEO_WORDS = setOf("goruntulu arama", "goruntulu ara", "video call")
    private val VOICE_WORDS = setOf("sesli arama", "sesli ara", "voice call", "audio call")
    private val START_WORDS = setOf("ara", "baslat", "aramayi baslat", "call", "start call")
    private const val LOAD_MS = 1_500L
    private const val COMPARE = 60
    private const val SENT_MS = 900L
}
