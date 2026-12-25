package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepExpectation
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** Settings pages (intent actions, resolved in `:app`) where a switch is looked for, best first. */
enum class SettingsPage { WIFI, BLUETOOTH, WIRELESS, DISPLAY, AIRPLANE, LOCATION, DATA, ROTATION, DO_NOT_DISTURB, SOUND, MAIN }

/** The switch found on a page: what to tap and its state now. */
class FoundSwitch(val element: ScreenElement, val on: Boolean)

/**
 * "Bring to the wanted state" (final plan, B2): finds a phone switch by its name, never by place.
 * [LabelTap] skips switches on purpose; this looks only for them. Nothing is tapped when the switch
 * already has the wanted state, so "Wi-Fi'yi aç" can never turn an open Wi-Fi off.
 *
 * Names of Samsung (One UI), Google (Pixel / AOSP), Xiaomi (MIUI / HyperOS) and Oppo / Realme
 * (ColorOS) menus in Turkish and English; only Samsung was seen on a real phone (docs/SAPMALAR.md).
 */
class SwitchFinder(val toggle: PhoneToggle) {
    private val names = NAMES.getValue(toggle).map { TurkishText.normalize(it) }

    /** Names of two or more words may be followed by a short tail ("Karanlık mod ayarları"); "Wi-Fi" may not. */
    private val longNames = NAMES.getValue(toggle).filter { ' ' in it }.map { TurkishText.normalize(it) }.toSet()

    val shownName: String = NAMES.getValue(toggle).first()

    /** [ownPage]: the page belongs to this switch alone, so its nameless main bar is the switch. */
    fun find(screen: ScreenSnapshot, ownPage: Boolean): FoundSwitch? {
        val els = screen.elements.filter { GuideRecipes.isSettings(it.packageName) || it.packageName == screen.frontPackage() }.filter { it.enabled && !it.secret }
        if (toggle == PhoneToggle.DARK_MODE) darkChoice(els)?.let { return it }
        els.firstOrNull { isSwitch(it) && named(it) }?.let { return FoundSwitch(it, it.checked) }
        for (row in els.filter { named(it) && !isSwitch(it) }) {
            els.firstOrNull { isSwitch(it) && !isOther(it) && sameRow(row, it) }?.let { return FoundSwitch(it, it.checked) }
            if (row.checkable) return FoundSwitch(row, row.checked)
        }
        if (!ownPage) return null
        return els.firstOrNull { isSwitch(it) && inMainBar(it) }?.let { FoundSwitch(it, it.checked) }
            ?: els.filter { isSwitch(it) && !isOther(it) }.singleOrNull()?.let { FoundSwitch(it, it.checked) }
    }

    /** One UI shows two pictures, "Aydınlık" and "Karanlık", instead of a switch: tap the wanted one. */
    private fun darkChoice(els: List<ScreenElement>): FoundSwitch? {
        fun pick(vararg n: String) = els.firstOrNull { e -> e.clickable && !isSwitch(e) && first(e) in n.toSet() && (e.checkable || e.role == ElementRole.RADIO) }
        val dark = pick("karanlik", "koyu", "dark") ?: return null
        val light = pick("aydinlik", "acik", "light") ?: return null
        return FoundSwitch(if (dark.checked) light else dark, dark.checked)
    }

    private fun first(e: ScreenElement) = TurkishText.normalize(e.label.orEmpty().substringBefore(','))

    private fun named(e: ScreenElement): Boolean {
        val label = e.label ?: return false
        val first = TurkishText.normalize(label.substringBefore(','))
        return names.any { first == it || (it in longNames && first.startsWith("$it ") && first.length <= it.length + MAX_TAIL) }
    }

    private fun isSwitch(e: ScreenElement) = e.role == ElementRole.SWITCH || (e.role == ElementRole.CHECKBOX && e.checkable)

    /** A second switch of the page with another meaning ("Yarın tekrar aç", schedules). */
    private fun isOther(e: ScreenElement) = e.viewId?.substringAfterLast('/')?.let { id -> OTHER_IDS.any { it in id } } == true

    private fun inMainBar(e: ScreenElement) = e.viewId?.substringAfterLast('/')?.let { id -> MAIN_BAR_IDS.any { it in id } } == true

    private fun sameRow(row: ScreenElement, s: ScreenElement) =
        row.windowId == s.windowId && s.bounds.centerY in row.bounds.top..row.bounds.bottom ||
            (row.bounds.centerY in s.bounds.top..s.bounds.bottom)

    companion object {
        private const val MAX_TAIL = 14
        private val MAIN_BAR_IDS = listOf("switchbar", "main_switch", "switch_bar", "switch_widget", "switch_text")
        private val OTHER_IDS = listOf("auto_on", "schedule")

        val NAMES: Map<PhoneToggle, List<String>> = mapOf(
            PhoneToggle.WIFI to listOf("Wi-Fi", "Wi-Fi kullan", "Use Wi-Fi", "WLAN", "Kablosuz ağ", "Kablosuz bağlantı"),
            PhoneToggle.BLUETOOTH to listOf("Bluetooth", "Bluetooth kullan", "Bluetooth'u kullan", "Use Bluetooth"),
            PhoneToggle.DARK_MODE to listOf("Karanlık mod", "Karanlık tema", "Koyu tema", "Koyu tema kullan", "Koyu mod", "Karanlık mod ayarları", "Dark theme", "Dark mode", "Use Dark theme"),
            PhoneToggle.AIRPLANE to listOf("Uçak modu", "Uçuş modu", "Airplane mode", "Flight mode", "Aeroplane mode"),
            PhoneToggle.LOCATION to listOf("Konum", "Konum bilgisi", "Konum erişimi", "Konumu kullan", "Konum hizmetleri", "Location", "Use location", "Location access"),
            PhoneToggle.MOBILE_DATA to listOf("Mobil veri", "Hücresel veri", "Mobil veri kullan", "Mobil internet", "Mobile data", "Cellular data"),
            PhoneToggle.ROTATION to listOf("Otomatik döndür", "Ekranı otomatik döndür", "Otomatik döndürmeyi kullan", "Otomatik döndürme", "Ekranı döndür", "Auto-rotate screen", "Use auto-rotate", "Auto-rotate", "Auto rotate"),
            PhoneToggle.DO_NOT_DISTURB to listOf("Rahatsız etmeyin", "Rahatsız Etme", "Rahatsız etme modu", "Rahatsız etmeyin modu", "DND", "Do Not Disturb", "Do not disturb"),
        )

        /** Where to look, best first; the first page is the switch's own page on most phones. */
        val PAGES: Map<PhoneToggle, List<SettingsPage>> = mapOf(
            PhoneToggle.WIFI to listOf(SettingsPage.WIFI, SettingsPage.WIRELESS, SettingsPage.MAIN),
            PhoneToggle.BLUETOOTH to listOf(SettingsPage.BLUETOOTH, SettingsPage.WIRELESS, SettingsPage.MAIN),
            PhoneToggle.DARK_MODE to listOf(SettingsPage.DISPLAY, SettingsPage.MAIN),
            PhoneToggle.AIRPLANE to listOf(SettingsPage.WIRELESS, SettingsPage.AIRPLANE, SettingsPage.MAIN),
            PhoneToggle.LOCATION to listOf(SettingsPage.LOCATION, SettingsPage.MAIN),
            PhoneToggle.MOBILE_DATA to listOf(SettingsPage.DATA, SettingsPage.WIRELESS, SettingsPage.MAIN),
            PhoneToggle.ROTATION to listOf(SettingsPage.ROTATION, SettingsPage.DISPLAY, SettingsPage.MAIN),
            PhoneToggle.DO_NOT_DISTURB to listOf(SettingsPage.DO_NOT_DISTURB, SettingsPage.SOUND, SettingsPage.MAIN),
        )

        private val OWN = mapOf(
            PhoneToggle.WIFI to SettingsPage.WIFI, PhoneToggle.BLUETOOTH to SettingsPage.BLUETOOTH,
            PhoneToggle.AIRPLANE to SettingsPage.AIRPLANE, PhoneToggle.LOCATION to SettingsPage.LOCATION,
            PhoneToggle.ROTATION to SettingsPage.ROTATION,
        )

        fun isOwnPage(toggle: PhoneToggle, page: SettingsPage) = OWN[toggle] == page
    }
}

/** Taps the switch only while it is not in the wanted state; [ScreenAction.Done] once it is. */
class SwitchTo(private val finder: SwitchFinder, private val on: Boolean, private val ownPage: Boolean) : StepPlanner {
    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val found = finder.find(screen, ownPage) ?: return null
        return if (found.on == on) ScreenAction.Done else ScreenAction.Tap(ElementRef.of(found.element).copy(rowName = finder.shownName))
    }
}

object SwitchRecipes {
    /**
     * Steps on an opened Settings page: tap once, let the phone react, look again. The last step taps
     * only if a slow switch still shows the old state; a [ScreenAction.Done] ends the task earlier.
     * The task counts as reached only after [reached] says so on the last screen.
     */
    fun steps(toggle: PhoneToggle, on: Boolean, page: SettingsPage): List<TaskStep> {
        val to = SwitchTo(SwitchFinder(toggle), on, SwitchFinder.isOwnPage(toggle, page))
        fun look(explore: ScrollDirection?, planner: StepPlanner = to) =
            TaskStep(planner, expect = StepExpectation(), explore = explore, name = SwitchFinder(toggle).shownName, verify = false, told = false)
        fun wait(ms: Long) = TaskStep(StepPlanner { s -> if (to.plan(s) == ScreenAction.Done) ScreenAction.Done else ScreenAction.Wait(ms) }, explore = null)
        return listOf(
            look(ScrollDirection.DOWN),
            TaskStep(StepPlanner.fixed(ScreenAction.Wait(REACT_MS)), explore = null),
            // Some phones ask once more ("Rahatsız etmeyin: ... İptal / Aç"): the same wish, so its own button is pressed.
            look(null) { s -> confirmButton(s, on)?.let { ScreenAction.Tap(ElementRef.of(it)) } ?: if (to.plan(s) == ScreenAction.Done) ScreenAction.Done else ScreenAction.Wait(REACT_MS) },
            wait(REACT_MS),
            wait(SLOW_MS),
            wait(SLOW_MS), // Bluetooth goes off only seconds after the tap
            TaskStep(StepPlanner { ScreenAction.Done }, explore = null),
        )
    }

    /** The positive button of a small question about this switch: "Aç" when turning on, "Kapat" when turning off. */
    internal fun confirmButton(screen: ScreenSnapshot, on: Boolean): ScreenElement? = screen.elements.firstOrNull { e ->
        e.clickable && e.enabled && e.role == ElementRole.BUTTON && e.viewId?.endsWith("id/button1") == true &&
            TurkishText.normalize(e.label.orEmpty()) in (if (on) ON_WORDS else OFF_WORDS)
    }

    private val ON_WORDS = setOf("ac", "etkinlestir", "turn on", "tamam", "ok", "kabul et")
    private val OFF_WORDS = setOf("kapat", "devre disi birak", "turn off", "tamam", "ok")

    fun reached(toggle: PhoneToggle, on: Boolean, page: SettingsPage, screen: ScreenSnapshot?): Boolean =
        screen != null && SwitchTo(SwitchFinder(toggle), on, SwitchFinder.isOwnPage(toggle, page)).plan(screen) == ScreenAction.Done

    private const val REACT_MS = 700L
    private const val SLOW_MS = 1_800L
}

/** Moves a Settings slider: to a share of its range ([to]) or by a share ([by]) (B2, brightness and text size). */
class SliderSet(private val slider: SliderAdjust, private val to: Float?, private val by: Float) : StepPlanner {
    override fun plan(screen: ScreenSnapshot): ScreenAction? =
        slider.find(screen)?.let { ScreenAction.SetSlider(ElementRef.of(it).copy(rowName = "çubuk"), to, if (to == null) by else 0f, touch = slider.kind == SliderKind.BRIGHTNESS) }
}
