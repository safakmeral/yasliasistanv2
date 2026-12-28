package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenSnapshot

/** The pages are the ones YouTube shows on the phone (28.12.2026). */
class PlayerMenuTest {
    private val yt = "com.google.android.youtube"
    private val bar = el(4, "1 dakika 43 saniye / 6 dakika 45 saniye", Bounds(0, 635, 1080, 736), pkg = yt, role = ElementRole.SLIDER)
    private val under = el(15, "Diğer işlemler", Bounds(965, 884, 1080, 1019), pkg = yt)
    private val watching = screen(bar, under, pkg = yt)
    private val withButtons = screen(
        bar, under, el(28, "Diğer seçenekler", Bounds(945, 86, 1080, 221), pkg = yt), el(30, "Videoyu duraklat", Bounds(460, 304, 618, 462), pkg = yt), pkg = yt,
    )

    private fun tapped(a: ScreenAction?) = (a as? ScreenAction.Tap)?.target?.label

    @Test
    fun theButtonsAreBroughtOutByTouchingThePictureOverTheBar() {
        val show = PlayBar.buttons.plan(watching) as ScreenAction.Tap
        assertTrue(show.above)
        val spot = PlayBar.pictureOver(bar.bounds)
        assertTrue(spot.top >= 0 && spot.bottom < bar.bounds.top)
        assertTrue(PlayBar.buttons.plan(withButtons) is ScreenAction.Wait)
    }

    @Test
    fun theMenuOnThePictureIsOpenedNotTheOneUnderIt() {
        val m = PlayerMenu(DailyAction.SetPlayer(speed = 150))
        assertNull(m.menu.plan(watching))
        assertEquals("Diğer seçenekler", tapped(m.menu.plan(withButtons)))
        val sheet = screen(el(4, "Kalite Otomatik (720p)", Bounds(23, 1349, 1057, 1484), pkg = yt), el(7, "Oynatma hızı 1x", Bounds(23, 1484, 1057, 1619), pkg = yt), pkg = yt)
        assertEquals("Oynatma hızı 1x", tapped(m.row.plan(sheet)))
        assertEquals("Kalite Otomatik (720p)", tapped(PlayerMenu(DailyAction.SetPlayer(sharper = true)).row.plan(sheet)))
    }

    private fun speeds(now: String): ScreenSnapshot = screen(
        el(6, "Oynatma hızını azalt", Bounds(42, 1800, 156, 1913), pkg = yt), el(7, now, Bounds(164, 1831, 918, 1882), pkg = yt, role = ElementRole.SLIDER),
        el(8, "Oynatma hızını artır", Bounds(924, 1800, 1038, 1913), pkg = yt), el(9, "1,0, Normal,", Bounds(45, 1981, 225, 2136), pkg = yt),
        el(13, "1,5,", Bounds(450, 1981, 630, 2136), pkg = yt), el(15, "2,0,", Bounds(652, 1981, 833, 2136), pkg = yt), pkg = yt,
    )

    @Test
    fun aSpeedIsPickedOrReachedStepByStep() {
        assertEquals("1,5,", tapped(PlayerMenu(DailyAction.SetPlayer(speed = 150)).value.plan(speeds("1.00x"))))
        assertEquals("1,0, Normal,", tapped(PlayerMenu(DailyAction.SetPlayer(speed = 100)).value.plan(speeds("1.50x"))))
        val slow = PlayerMenu(DailyAction.SetPlayer(speed = 75))
        assertEquals("Oynatma hızını azalt", tapped(slow.value.plan(speeds("0.80x"))))
        assertTrue(slow.value.plan(speeds("0.75x")) is ScreenAction.Wait)
    }

    @Test
    fun videosAreCountedAcrossThePageWithoutAdverts() {
        fun page(vararg names: String) = screen(*names.mapIndexed { i, n -> el(i + 1, n, Bounds(0, 200 + i * 400, 1080, 560 + i * 400), pkg = yt) }.toTypedArray(), pkg = yt)
        val first = page("Reklam - Terlik - 30 saniye - videoyu oynat", "Pilav - 6 dakika 4 saniye - Usta - videoyu oynat", "Çorba, 5 milyon görüntüleme - kısa videoyu oynat")
        assertEquals("Çorba, 5 milyon görüntüleme - kısa videoyu oynat", tapped(VideoPick.Nth(1).plan(first)))
        val third = VideoPick.Nth(2)
        assertNull(third.plan(first))
        assertEquals("Börek - 9 dakika - videoyu oynat", tapped(third.plan(page("Çorba, 5 milyon görüntüleme - kısa videoyu oynat", "Börek - 9 dakika - videoyu oynat"))))
    }
}
