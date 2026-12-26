package tr.yasliasistan.core.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.screen.Bounds

/** A page that is still loading is waited for; only then does the search by scrolling begin. */
class TaskPatienceTest {
    private val time = FakeTime()
    private val performer = RecordingPerformer()
    private val empty = ActionFixtures.screen(ActionFixtures.el(1, "Yükleniyor", Bounds(0, 100, 1080, 200)))
    private val loaded = ActionFixtures.screen(ActionFixtures.el(1, "Video", Bounds(0, 100, 1080, 200)))
    private val find = StepPlanner { s -> s.elements.firstOrNull { it.label == "Video" }?.let { ScreenAction.Tap(ElementRef.of(it)) } }

    private fun run(appearsAt: Long): TaskOutcome {
        val source = ScreenSource { if (time.now >= appearsAt) loaded else empty }
        val executor = ActionExecutor(screen = source, performer = performer, gate = { true }, pause = time, clock = { time.now })
        return TaskRunner(executor, source, FakeStepTexts, clock = { time.now }, confirmer = { true }, pause = { time.now += it })
            .run(listOf(TaskStep(find, explore = null, verify = false, patienceMs = 3_000)))
    }

    @Test
    fun aSlowPageIsWaitedFor() {
        assertTrue(run(2_000) is TaskOutcome.Completed)
        assertEquals(listOf("tap:1"), performer.calls)
    }

    /** Device: the YouTube results were still filling in; the chosen row slid down just before the touch. */
    @Test
    fun aRowThatSlidesAwayIsLookedForAgain() {
        var reads = 0
        val source = ScreenSource { reads++; ActionFixtures.screen(ActionFixtures.el(1, "Video", Bounds(0, if (reads < 4) 100 + 300 * reads else 1600, 1080, if (reads < 4) 200 + 300 * reads else 1700))) }
        val executor = ActionExecutor(screen = source, performer = performer, gate = { true }, pause = time, clock = { time.now })
        val o = TaskRunner(executor, source, FakeStepTexts, clock = { time.now }, confirmer = { true }, pause = { time.now += it })
            .run(listOf(TaskStep(find, explore = null, verify = false)))
        assertTrue(o.toString(), o is TaskOutcome.Completed)
        assertEquals(listOf("tap:1"), performer.calls)
    }

    @Test
    fun butNotForEver() {
        assertEquals(StepProblem.NOT_FOUND, (run(60_000) as TaskOutcome.NeedsUser).problem)
        assertTrue(time.now < 5_000)
    }
}
