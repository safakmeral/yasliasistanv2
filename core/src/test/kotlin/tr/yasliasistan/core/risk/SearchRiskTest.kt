package tr.yasliasistan.core.risk

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.LabelSource
import tr.yasliasistan.core.screen.ScreenElement

/** "Ara" is search or call: only a tab of the bottom bar or the wide bar at the top is taken as search. */
class SearchRiskTest {
    private fun risk(e: ScreenElement, vararg others: ScreenElement) =
        RiskClassifier.DEFAULT.assess(ScreenAction.Tap(ElementRef.of(e)), screen(*(listOf(e) + others).toTypedArray(), pkg = e.packageName!!)).level

    private fun tabs(pkg: String) = arrayOf(
        el(2, "Ana sayfa", Bounds(0, 2000, 270, 2200), pkg = pkg), el(3, "Sepetim", Bounds(540, 2000, 810, 2200), pkg = pkg),
        el(4, "Hesabım", Bounds(810, 2000, 1080, 2200), pkg = pkg),
    )

    @Test
    fun searchTabsAndBarsNeedNoYes() {
        val shop = "trendyol.com"
        assertEquals(Risk.LOW, risk(el(1, "Ara", Bounds(270, 2000, 540, 2200), pkg = shop), *tabs(shop)))
        assertEquals(Risk.LOW, risk(el(1, "Ürün, kategori veya marka ara", Bounds(40, 100, 1040, 220), pkg = shop), *tabs(shop)))
    }

    @Test
    fun callButtonsKeepTheQuestion() {
        val shop = "trendyol.com"
        assertEquals(Risk.MEDIUM, risk(el(1, "Ara", Bounds(270, 1200, 540, 1400), pkg = shop), *tabs(shop)))
        assertEquals(Risk.MEDIUM, risk(el(1, "Ara", Bounds(40, 2000, 1040, 2200), pkg = shop)))
        val phone = "com.samsung.android.dialer"
        assertEquals(Risk.MEDIUM, risk(el(1, "Ara", Bounds(270, 2000, 540, 2200), pkg = phone), *tabs(phone)))
        assertEquals(Risk.MEDIUM, risk(el(1, "Ara", Bounds(270, 2000, 540, 2200), pkg = "com.whatsapp"), *tabs("com.whatsapp")))
    }

    @Test
    fun aNamelessBoxAtTheTopIsTheSearch() {
        fun typing(pkg: String, top: Int, vararg more: ScreenElement): Risk {
            val box = el(1, null, Bounds(157, top, 923, top + 135), pkg = pkg, editable = true)
            return RiskClassifier.DEFAULT.assess(ScreenAction.TypeText(ElementRef.of(box), "sudoku"), screen(box, *tabs(pkg), *more, pkg = pkg)).level
        }
        assertEquals(Risk.LOW, typing("com.android.vending", 91))
        assertEquals(Risk.HIGH, typing("com.android.vending", 900))
        val inner = el(1, "Uygulamalar ve oyunlarda arayın", Bounds(157, 900, 923, 1000), pkg = "com.android.vending", editable = true).copy(labelSource = LabelSource.CHILD_TEXT)
        assertEquals(Risk.LOW, RiskClassifier.DEFAULT.assess(ScreenAction.TypeText(ElementRef.of(inner), "sudoku"), screen(inner, pkg = "com.android.vending")).level)
        assertEquals(Risk.HIGH, typing("com.whatsapp", 91))
        assertEquals(Risk.HIGH, typing("com.android.vending", 91, el(5, "Adınız", Bounds(0, 400, 900, 500), pkg = "com.android.vending", editable = true)))
    }

    @Test
    fun aShopsInAppPurchaseNoteIsNoPaymentWarning() {
        val store = "com.android.vending"
        val tab = el(1, "Ara", Bounds(270, 2000, 540, 2200), pkg = store)
        val app = Bounds(0, 900, 1080, 1000)
        assertEquals(Risk.LOW, risk(tab, el(2, "Uygulama içi satın alma", app, pkg = store)))
        assertEquals(Risk.HIGH, risk(tab, el(2, "Satın alma işlemini tamamlayın", app, pkg = store)))
        assertEquals(Risk.HIGH, risk(el(1, "Satın al", app, pkg = store), el(2, "Uygulama içi satın alma", app, pkg = store)))
    }
}
