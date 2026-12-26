package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionExecutor
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.FakeStepTexts
import tr.yasliasistan.core.action.PackageGate
import tr.yasliasistan.core.action.RecordingPerformer
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskRunner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenSnapshot

/** B2: the call / send button is pressed only for what the user said yes to. Fake screens, made-up data. */
class ApprovedPressTest {
    private val sms = "com.example.messages"
    private val wa = "com.whatsapp"
    private val phone = "com.example.dialer"
    private val performer = RecordingPerformer()

    /** The confirmer always says no: a press can only come from the earlier spoken "evet". */
    private fun run(steps: List<TaskStep>, s: ScreenSnapshot): TaskOutcome {
        var now = 0L
        val executor = ActionExecutor({ s }, performer, PackageGate { true }, { now += it }, { now })
        return TaskRunner(executor, { s }, FakeStepTexts, { now }).run(steps)
    }

    private fun chat(text: String, title: String? = null, pkg: String = wa, send: String = "Gönder") = screen(
        el(1, title, Bounds(150, 60, 800, 160), pkg = pkg).copy(viewId = "$pkg:id/conversation_contact_name"),
        el(2, text, Bounds(20, 2000, 900, 2120), role = ElementRole.TEXT_FIELD, editable = true, pkg = pkg),
        el(3, send, Bounds(920, 2000, 1060, 2120), pkg = pkg).copy(viewId = "$pkg:id/send"),
        pkg = pkg,
    )

    private fun dialer(shown: String) = screen(
        el(1, "Ara", Bounds(20, 60, 900, 160), pkg = phone),
        el(2, shown, Bounds(20, 900, 1060, 1000), role = ElementRole.TEXT_FIELD, editable = true, pkg = phone),
        el(3, "Ara", Bounds(440, 2000, 640, 2200), pkg = phone).copy(viewId = "$phone:id/dialButton"),
        pkg = phone,
    )

    @Test
    fun sendsTheApprovedText() {
        val o = runSending(ApprovedPress.steps(PressTarget.Send("Geç kalacağım", "Zeynep Örnek"), wa), chat("Geç kalacağım", "Zeynep Örnek"), chat("", "Zeynep Örnek"))
        assertTrue(o is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
        performer.calls.clear()
        assertTrue(runSending(ApprovedPress.steps(PressTarget.Send("Geç kalacağım", null), sms), chat("Geç kalacağım", pkg = sms), chat("", pkg = sms)) is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
    }

    /** The box empties once the button has been pressed [presses] times. */
    private fun runSending(steps: List<TaskStep>, full: ScreenSnapshot, empty: ScreenSnapshot, presses: Int = 1): TaskOutcome {
        var now = 0L
        val source = { if (performer.calls.size >= presses) empty else full }
        val executor = ActionExecutor(source, performer, PackageGate { true }, { now += it }, { now })
        return TaskRunner(executor, source, FakeStepTexts, { now }).run(steps)
    }

    @Test
    fun aPressThatDidNothingIsRepeatedOnceAndNeverCalledSent() {
        val steps = ApprovedPress.steps(PressTarget.Send("Geç kalacağım", "Zeynep Örnek"), wa)
        val full = chat("Geç kalacağım", "Zeynep Örnek")
        assertTrue(runSending(steps, full, chat("", "Zeynep Örnek"), presses = 2) is TaskOutcome.Completed)
        assertEquals(2, performer.calls.size)
        performer.calls.clear()
        assertTrue(run(steps, full) is TaskOutcome.HandedOver) // still in the box: the user is told to press
        assertEquals(2, performer.calls.size)
    }

    @Test
    fun theTouchedCallNeedsTheApprovedNumberToo() {
        val steps = ApprovedPress.touchCall(PressTarget.Call("0555 000 11 22"), phone)
        assertTrue(run(steps, dialer("0555 999 11 22")) is TaskOutcome.HandedOver)
        assertEquals(emptyList<String>(), performer.calls)
        assertTrue(run(steps, dialer("0555 000 11 22")) is TaskOutcome.Completed)
        assertEquals(1, performer.calls.size)
    }

    @Test
    fun anotherTextOrPersonIsNeverSent() {
        val steps = ApprovedPress.steps(PressTarget.Send("Geç kalacağım", "Zeynep Örnek"), wa)
        assertTrue(run(steps, chat("Başka bir yazı", "Zeynep Örnek")) is TaskOutcome.HandedOver)
        assertTrue(run(steps, chat("Geç kalacağım", "Mehmet Test")) is TaskOutcome.HandedOver)
        assertTrue(run(steps, chat("Geç kalacağım", "Zeynep Örnek", pkg = "com.example.other")) !is TaskOutcome.Completed)
        assertEquals(emptyList<String>(), performer.calls)
    }

    @Test
    fun callsOnlyTheApprovedNumber() {
        val steps = ApprovedPress.steps(PressTarget.Call("0555 000 11 22"), phone)
        assertTrue(run(steps, dialer("0555 000 11 22")) is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls) // the green button, not the search field "Ara"
        performer.calls.clear()
        assertTrue(run(steps, dialer("0555 999 11 22")) is TaskOutcome.HandedOver)
        assertTrue(run(ApprovedPress.steps(PressTarget.Call("112"), phone), dialer("112")) is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
    }

    private fun callChat(title: String?, vararg buttons: Pair<String, String?>) = screen(
        *(listOf(el(1, title, Bounds(150, 60, 500, 160), pkg = wa).copy(viewId = "$wa:id/conversation_contact_name")) +
            buttons.mapIndexed { i, (id, label) -> el(i + 2, label, Bounds(600 + 150 * i, 60, 740 + 150 * i, 160), pkg = wa).copy(viewId = "$wa:id/$id") } +
            el(buttons.size + 2, "Mesaj", Bounds(20, 2000, 900, 2120), role = ElementRole.TEXT_FIELD, editable = true, pkg = wa)).toTypedArray(),
        pkg = wa,
    )

    @Test
    fun whatsAppCallPressesOnlyTheAskedKindInTheRightChat() {
        val both = arrayOf<Pair<String, String?>>("action_videocall" to "Görüntülü arama", "action_call" to "Sesli arama")
        fun steps(video: Boolean) = ApprovedPress.steps(PressTarget.AppCall("Zeynep Örnek", video), wa)
        assertTrue(run(steps(true), callChat("Zeynep Örnek", *both)) is TaskOutcome.Completed)
        assertEquals(listOf("tap:2"), performer.calls)
        performer.calls.clear()
        assertTrue(run(steps(false), callChat("Zeynep Örnek", *both)) is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
        performer.calls.clear()
        for (other in listOf("Zeynep Başka", null)) assertTrue(run(steps(true), callChat(other, *both)) is TaskOutcome.HandedOver)
        assertTrue(run(steps(true), callChat("Zeynep Örnek", "menu" to "Diğer seçenekler")) is TaskOutcome.HandedOver)
        assertEquals(emptyList<String>(), performer.calls)
    }

    @Test
    fun oneCallButtonOpensAListFirst() {
        // The list never shows: the button is pressed once, then the user is told, nothing else is touched.
        val o = run(ApprovedPress.steps(PressTarget.AppCall("Zeynep Örnek", true), wa), callChat("Zeynep Örnek", "action_unified_call" to "Ara"))
        assertTrue(o is TaskOutcome.HandedOver)
        assertEquals(listOf("tap:2"), performer.calls)
    }

    @Test
    fun approvalDoesNotCoverARiskierButton() {
        val pay = chat("Geç kalacağım", "Zeynep Örnek", send = "Para gönder")
        val o = run(ApprovedPress.steps(PressTarget.Send("Geç kalacağım", "Zeynep Örnek"), wa), pay)
        assertTrue(o is TaskOutcome.Declined) // asked again (High), and nobody said yes
        assertEquals(emptyList<String>(), performer.calls)
    }

    @Test
    fun withoutApprovalTheSameStepStillAsks() {
        val s = chat("Geç kalacağım", "Zeynep Örnek")
        val tap = TaskStep(StepPlanner { ScreenAction.Tap(ElementRef.of(s.elements[2])) }, explore = null)
        assertTrue(run(listOf(tap), s) is TaskOutcome.Declined)
        assertEquals(emptyList<String>(), performer.calls)
    }
}
