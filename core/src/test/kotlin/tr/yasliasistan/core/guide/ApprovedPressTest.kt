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
        val o = run(ApprovedPress.steps(PressTarget.Send("Geç kalacağım", "Zeynep Örnek"), wa), chat("Geç kalacağım", "Zeynep Örnek"))
        assertTrue(o is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
        performer.calls.clear()
        assertTrue(run(ApprovedPress.steps(PressTarget.Send("Geç kalacağım", null), sms), chat("Geç kalacağım", pkg = sms)) is TaskOutcome.Completed)
        assertEquals(listOf("tap:3"), performer.calls)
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
