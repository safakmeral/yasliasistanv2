package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionExecutor
import tr.yasliasistan.core.action.ActionFixtures.SETTINGS
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ActionPerformer
import tr.yasliasistan.core.action.PackageGate
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskRunner
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/**
 * B2 / B7: switches are found by name on fake Settings pages of Samsung, Google, Xiaomi and Oppo and
 * brought to the wanted state. Wi-Fi, mobile data and airplane mode are tested only here (and by the
 * student on the phone), because the computer's internet comes from that phone.
 */
class SwitchRecipesTest {

    /** One Settings list: [rows] name -> on; tapping a switch or its row flips it. */
    private class FakePage(private val rows: LinkedHashMap<String, Boolean>, private val mainBar: Boolean = false, private val reacts: Boolean = true) : ActionPerformer {
        val taps = mutableListOf<String>()

        fun shot(): ScreenSnapshot {
            var id = 0
            val els = rows.entries.flatMapIndexed { i, (name, on) ->
                val top = 200 + i * 150
                val row = el(++id, if (mainBar && i == 0) (if (on) "Açık" else "Kapalı") else name, Bounds(0, top, 1080, top + 140), role = ElementRole.LIST_ITEM)
                val sw = el(++id, null, Bounds(900, top + 30, 1040, top + 110), role = ElementRole.SWITCH, clickable = false)
                    .copy(checkable = true, checked = on, viewId = if (mainBar && i == 0) "$SETTINGS:id/sesl_switchbar_switch" else if (mainBar) "$SETTINGS:id/auto_on_switch" else "android:id/switch_widget")
                listOf(row, sw)
            }
            return screen(*els.toTypedArray())
        }

        override fun tap(target: ScreenElement): Boolean {
            val i = (target.bounds.top - 200) / 150
            val name = rows.keys.elementAt(i)
            taps += name
            if (reacts) rows[name] = !rows.getValue(name)
            return true
        }

        override fun longPress(target: ScreenElement) = false
        override fun scroll(target: ScreenElement, direction: ScrollDirection, length: ScrollLength) = false
        override fun type(target: ScreenElement, text: String) = false
        override fun back() = false
        override fun home() = false
        override fun openApp(app: InstalledApp) = false
        override fun cancel() = Unit
    }

    private fun run(page: FakePage, toggle: PhoneToggle, on: Boolean, at: SettingsPage): Pair<TaskOutcome, Boolean> {
        var now = 0L
        val executor = ActionExecutor({ page.shot() }, page, PackageGate { true }, { now += it }, { now })
        val outcome = TaskRunner(executor, { page.shot() }, tr.yasliasistan.core.action.FakeStepTexts, { now }).run(SwitchRecipes.steps(toggle, on, at))
        return outcome to SwitchRecipes.reached(toggle, on, at, outcome.screen)
    }

    private fun page(vararg rows: Pair<String, Boolean>, mainBar: Boolean = false, reacts: Boolean = true) = FakePage(linkedMapOf(*rows), mainBar, reacts)

    @Test
    fun turnsOnOnceAndChecks() {
        val p = page("Wi-Fi" to false, "Bluetooth" to true, "Uçuş modu" to false)
        val (outcome, reached) = run(p, PhoneToggle.WIFI, true, SettingsPage.WIRELESS)
        assertTrue(outcome is TaskOutcome.Completed && reached)
        assertEquals(listOf("Wi-Fi"), p.taps)
    }

    @Test
    fun alreadyInTheStateIsNeverTouched() {
        for (toggle in listOf(PhoneToggle.WIFI, PhoneToggle.MOBILE_DATA, PhoneToggle.AIRPLANE)) for (state in listOf(true, false)) {
            val name = SwitchFinder.NAMES.getValue(toggle).first()
            val p = page(name to state)
            val (outcome, reached) = run(p, toggle, state, SettingsPage.WIRELESS)
            assertTrue(reached)
            assertEquals(0, outcome.stepsDone)
            assertEquals(emptyList<String>(), p.taps)
        }
    }

    @Test
    fun samsungOwnPageUsesTheMainBarNotTheScheduleSwitch() {
        val p = page("Bluetooth" to false, "Yarın tekrar aç" to false, mainBar = true)
        val (_, reached) = run(p, PhoneToggle.BLUETOOTH, true, SettingsPage.BLUETOOTH)
        assertTrue(reached)
        assertEquals(listOf("Bluetooth"), p.taps)
    }

    @Test
    fun aDeadSwitchIsReportedNotTappedAgainAndAgain() {
        val p = page("Mobil veri" to true, reacts = false)
        val (_, reached) = run(p, PhoneToggle.MOBILE_DATA, false, SettingsPage.DATA)
        assertFalse(reached)
        assertEquals(1, p.taps.size)
    }

    @Test
    fun namesOfOtherBrands() {
        val menus = mapOf(
            "Google" to listOf(PhoneToggle.WIFI to "Wi-Fi kullan", PhoneToggle.AIRPLANE to "Uçak modu", PhoneToggle.DARK_MODE to "Koyu tema", PhoneToggle.ROTATION to "Ekranı otomatik döndür", PhoneToggle.LOCATION to "Konumu kullan", PhoneToggle.MOBILE_DATA to "Mobil veri", PhoneToggle.DO_NOT_DISTURB to "Rahatsız Etmeyin"),
            "Xiaomi" to listOf(PhoneToggle.WIFI to "WLAN", PhoneToggle.AIRPLANE to "Uçak modu", PhoneToggle.DARK_MODE to "Koyu mod", PhoneToggle.LOCATION to "Konum erişimi", PhoneToggle.MOBILE_DATA to "Mobil veri", PhoneToggle.DO_NOT_DISTURB to "Rahatsız etmeyin modu"),
            "Oppo" to listOf(PhoneToggle.WIFI to "Wi-Fi", PhoneToggle.AIRPLANE to "Uçuş Modu", PhoneToggle.DARK_MODE to "Koyu mod", PhoneToggle.ROTATION to "Otomatik döndür", PhoneToggle.LOCATION to "Konum", PhoneToggle.MOBILE_DATA to "Mobil Veri"),
            "English" to listOf(PhoneToggle.WIFI to "Use Wi-Fi", PhoneToggle.AIRPLANE to "Airplane mode", PhoneToggle.DARK_MODE to "Dark theme", PhoneToggle.ROTATION to "Use auto-rotate", PhoneToggle.LOCATION to "Use location", PhoneToggle.MOBILE_DATA to "Mobile data", PhoneToggle.DO_NOT_DISTURB to "Do Not Disturb"),
        )
        for ((brand, names) in menus) for ((toggle, name) in names) {
            val p = page("Diğer ayar" to true, name to false, "Uyku" to false)
            val (_, reached) = run(p, toggle, true, SettingsPage.MAIN)
            assertTrue("$brand $toggle", reached)
            assertEquals("$brand $toggle", listOf(name), p.taps)
        }
    }

    @Test
    fun aSimilarNameIsNotTheSwitch() {
        val s = page("Wi-Fi araması" to false, "Bluetooth taraması" to false, "Konum geçmişi ve paylaşımı ayarları" to false).shot()
        for (t in listOf(PhoneToggle.WIFI, PhoneToggle.BLUETOOTH, PhoneToggle.LOCATION)) assertNull(SwitchFinder(t).find(s, ownPage = false))
    }

    @Test
    fun samsungDarkModeIsTwoPictures() {
        fun shot(dark: Boolean) = screen(
            el(1, "Aydınlık", Bounds(0, 300, 500, 700)).copy(checkable = true, checked = !dark),
            el(2, "Karanlık", Bounds(540, 300, 1080, 700)).copy(checkable = true, checked = dark),
        )
        fun target(dark: Boolean, on: Boolean) = SwitchTo(SwitchFinder(PhoneToggle.DARK_MODE), on, false).plan(shot(dark))
        assertEquals(2, (target(dark = false, on = true) as ScreenAction.Tap).target.id)
        assertEquals(1, (target(dark = true, on = false) as ScreenAction.Tap).target.id)
        assertEquals(ScreenAction.Done, target(dark = true, on = true))
    }

    @Test
    fun everyToggleHasNamesAndPages() {
        for (t in PhoneToggle.entries) {
            assertTrue(SwitchFinder.NAMES.getValue(t).size >= 3)
            assertEquals(SettingsPage.MAIN, SwitchFinder.PAGES.getValue(t).last())
        }
    }

    /** One UI asks "how long?" before Do Not Disturb goes on (seen on the A15). */
    @Test
    fun aQuestionAboutTheSwitchIsAnsweredWithTheSameWish() {
        fun shot(vararg buttons: String) = screen(
            el(1, "Rahatsız etmeyin", Bounds(0, 200, 1080, 340)),
            el(2, null, Bounds(900, 230, 1040, 310), role = ElementRole.SWITCH).copy(checkable = true),
            *buttons.mapIndexed { i, l -> el(3 + i, l, Bounds(100 + 400 * i, 2000, 400 + 400 * i, 2100)).copy(viewId = "android:id/button${2 - i}") }.toTypedArray(),
        )
        val third = { on: Boolean -> SwitchRecipes.steps(PhoneToggle.DO_NOT_DISTURB, on, SettingsPage.DO_NOT_DISTURB)[2].planner }
        assertEquals(4, (third(true).plan(shot("İptal", "Aç")) as ScreenAction.Tap).target.id)
        assertTrue(third(true).plan(shot("İptal", "Sil")) is ScreenAction.Wait)
        assertTrue(third(true).plan(shot()) is ScreenAction.Wait)
    }
}
