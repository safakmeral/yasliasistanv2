package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole

class ListTapTest {
    private val list = el(1, null, Bounds(0, 500, 1080, 2000), pkg = "c").copy(role = ElementRole.LIST, clickable = false)
    private val close = el(2, "Kapat", Bounds(900, 510, 1000, 560), pkg = "c")
    private val news = el(3, "Yarın okullar tatil mi, valilik açıkladı", Bounds(20, 600, 1000, 900), pkg = "c")
    private val page = screen(list, close, news, pkg = "c")

    @Test
    fun theFirstEntryIsMeant() = assertEquals(3, ListTap.into(ScreenAction.Tap(ElementRef.of(list)), page).target.id)

    @Test
    fun aNamedElementStays() = assertEquals(2, ListTap.into(ScreenAction.Tap(ElementRef.of(close)), page).target.id)
}
