package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.screen.Bounds

class ChannelPickTest {
    private fun row(id: Int, label: String) = el(id, label, Bounds(0, id * 500, 1080, id * 500 + 450), pkg = "yt")
    private val page = screen(
        row(1, "TRT Haber Spikeri - Haber Bülten Arşivi"),
        row(2, "TRT Haber, @trthaber1119, 72 abone • 1 video"),
        row(3, "TRT Haber, @trthaber, 1,49 milyon abone • 43 B video"),
        row(4, "TRT Haber Spor, @trthaberspor, 2 milyon abone"),
        pkg = "yt",
    )

    @Test
    fun theOneMostPeopleFollow() = assertEquals(3, ChannelPick("trt haber").pick(page)?.id)

    @Test
    fun anotherNameIsNotTaken() = assertEquals(null, ChannelPick("barış özcan").pick(page)?.id)
}
