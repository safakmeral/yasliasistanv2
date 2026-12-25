package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.decision.TeachTopic
import tr.yasliasistan.core.guide.GuideFixtures.el
import tr.yasliasistan.core.guide.GuideFixtures.screen
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenSnapshot

/** B3: the lessons on fake screens shaped like the A15's, and on Google / Xiaomi menu names. */
class TeachRecipesTest {
    private val set = GuideRecipes.SETTINGS_PACKAGE
    private val sysui = GuideRecipes.SYSTEM_UI_PACKAGE
    private val clock = "clk"
    private val recipes = TeachRecipes { InstalledApp(it.name, if (it == HelperApp.CLOCK) clock else it.name.lowercase(), "A") }
    private var now = 0L

    private object Texts : GuideTexts {
        override fun tapNamed(name: String) = "TAP:$name"
        override fun tapIcon(description: String) = "ICON:$description"
        override fun tapHere() = "TAP_HERE"
        override fun longPress(words: String?) = "LONG"
        override fun type(text: String?) = "TYPE"
        override fun secretField() = "SECRET"
        override fun scroll(direction: ScrollDirection) = "SCROLL:$direction"
        override fun pressBack() = "BACK"
        override fun pressHome() = "HOME"
        override fun launcher(move: AppIconSearch.Move, app: String, firstFolder: Boolean) = "LAUNCHER"
        override fun wrongTap() = "WRONG"
        override fun wrongPage() = "WRONG_PAGE"
        override fun codeScreen(ringed: Boolean) = "CODE"
        override fun scamScreen() = "SCAM"
        override fun notHere() = "NOT_HERE"
        override fun stuck() = "STUCK"
        override fun done(finalLine: String?) = "DONE:$finalLine"
        override fun handOver(reason: HandOverReason) = "HANDOVER"
        override fun pullShade(again: Boolean) = "PULL:$again"
        override fun tapSettingsGear() = "GEAR"
        override fun slide(kind: SliderKind) = "SLIDE"
        override fun slideWrongWay(kind: SliderKind) = "SLIDE_WRONG"
        override fun slideDone(kind: SliderKind) = "SLIDE_DONE"
        override fun searchBack() = "SEARCH_BACK"
        override fun searchTap(word: String) = "SEARCH_TAP"
        override fun searchType(word: String) = "SEARCH_TYPE"
    }

    private fun lesson(task: Action? = null, topic: TeachTopic? = null) = recipes.lesson(DailyAction.Teach(task, topic))

    private fun guide(task: Action): GuideExecutor {
        val l = lesson(task) as Lesson.Steps
        return GuideExecutor(l.steps, Texts, l.finalLine, screenSize = { 1080 to 2340 }, alreadyLine = l.already)
    }

    private fun row(label: String, top: Int, pkg: String = set) = el(label, Bounds(28, top, 1052, top + 140), role = ElementRole.LIST_ITEM, pkg = pkg)
    private fun title(label: String, pkg: String = set) = el(label, Bounds(169, 100, 500, 200), role = ElementRole.TEXT, clickable = false, pkg = pkg)
    private fun switch(label: String, top: Int, on: Boolean, pkg: String = set) =
        el(label, Bounds(860, top, 990, top + 140), role = ElementRole.SWITCH, pkg = pkg).copy(checkable = true, checked = on)

    /** Two reads, as in the app: the ring waits until an element stood still. */
    private fun GuideExecutor.see(s: ScreenSnapshot): GuideOutput {
        now += 700
        val a = onScreen(s, now)
        now += 700
        return if (a.say != null || a.ended) a else onScreen(s, now).let { if (it.say != null || it.ended) it else a.copy(ring = it.ring) }
    }

    private fun GuideExecutor.tap(s: ScreenSnapshot, label: String, after: ScreenSnapshot): GuideOutput {
        now += 700
        val e = s.elements.first { it.label == label && it.clickable }
        val out = onTap(UserTap(e.packageName, e.bounds, e.label, e.viewId), after, now)
        return if (out.say != null || out.ended) out else see(after)
    }

    private val main = screen(row("Bağlantılar", 300), row("Bağlı cihazlar", 450), row("Konum", 600), row("Ekran", 750), pkg = set)
    private fun connections(bt: Boolean) = screen(title("Bağlantılar"), row("Wi-Fi", 300), switch("Wi-Fi", 300, false), row("Bluetooth", 450), switch("Bluetooth", 450, bt), pkg = set)

    @Test
    fun bluetoothFromTheMainListToTheSwitch() {
        val g = guide(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true))
        assertEquals("TAP:Bağlantılar", g.see(main).say)
        assertEquals("TAP:Bluetooth", g.tap(main, "Bağlantılar", connections(false)).say)
        val end = g.tap(connections(false), "Bluetooth", connections(true))
        assertTrue(end.ended)
        assertEquals("DONE:null", end.say)
    }

    @Test
    fun aWrongTapIsCorrectedAndShownAgain() {
        val g = guide(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true))
        g.see(main)
        val display = screen(title("Ekran"), row("Parlaklık", 400), pkg = set)
        val e = main.elements.first { it.label == "Ekran" }
        now += 700
        val out = g.onTap(UserTap(set, e.bounds, e.label, null), display, now)
        assertEquals("WRONG_PAGE", out.say)
        assertTrue(out.wrong)
        assertEquals("TAP:Bağlantılar", g.see(main).say)
    }

    @Test
    fun anOpenSwitchIsNotTouched() {
        val end = guide(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true)).let { g -> g.see(main); g.tap(main, "Bağlantılar", connections(true)) }
        assertTrue(end.ended)
        assertEquals("DONE:null", end.say) // the user walked there; the switch was right already
        assertEquals("Bluetooth zaten açık.", guide(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true)).see(connections(true)).say)
    }

    @Test
    fun aQuestionAfterTheSwitchIsShownToo() {
        fun page(on: Boolean) = screen(title("Rahatsız etmeyin"), row("Rahatsız etmeyin", 300), switch("Rahatsız etmeyin", 300, on), pkg = set)
        val ask = screen(el("Açılsın mı?", Bounds(100, 900, 900, 1000), role = ElementRole.TEXT, clickable = false, pkg = set), el("Aç", Bounds(600, 1500, 900, 1600), "android:id/button1", pkg = set), pkg = set)
            .let { s -> s.copy(elements = s.elements.map { if (it.label == "Aç") it.copy(viewId = "android:id/button1", role = ElementRole.BUTTON) else it }) }
        val g = guide(DailyAction.SetSwitch(PhoneToggle.DO_NOT_DISTURB, true))
        g.see(page(false))
        assertEquals(ask.elements[1].bounds, g.tap(page(false), "Rahatsız etmeyin", ask).ring)
        assertTrue(g.tap(ask, "Aç", page(true)).ended)
    }

    @Test
    fun otherMakersMenus() {
        // Google: "Ağ ve internet" -> "Uçak modu"; Xiaomi: "Bluetooth" stands in the main list.
        val google = screen(row("Ağ ve internet", 300), row("Bağlı cihazlar", 450), pkg = set)
        val net = screen(title("Ağ ve internet"), row("İnternet", 300), row("Uçak modu", 450), switch("Uçak modu", 450, false), pkg = set)
        val g = guide(DailyAction.SetSwitch(PhoneToggle.AIRPLANE, true))
        assertEquals("TAP:Ağ ve internet", g.see(google).say)
        assertEquals("TAP:Uçak modu", g.tap(google, "Ağ ve internet", net).say)
        val xiaomi = screen(row("WLAN", 300), row("Bluetooth", 450), pkg = set)
        val page = screen(title("Bluetooth"), switch("", 300, false), pkg = set)
        val x = guide(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true))
        assertEquals("TAP:Bluetooth", x.see(xiaomi).say)
        assertEquals(page.elements[1].bounds, x.tap(xiaomi, "Bluetooth", page).ring)
    }

    @Test
    fun alarmLessonSaysWhatToSetBeforeSaving() {
        val g = guide(DailyAction.SetAlarm(7, 0))
        val list = screen(el("Alarm ekle", Bounds(800, 100, 930, 260), pkg = clock), el("Alarm", Bounds(0, 2100, 270, 2200), pkg = clock), pkg = clock)
        val edit = screen(el("07", Bounds(200, 500, 400, 700), clickable = false, pkg = clock), el("Kaydet", Bounds(600, 2100, 1000, 2200), pkg = clock), pkg = clock)
        assertEquals("ICON:sağ üstteki artı işareti", g.see(list).say)
        assertEquals("Önce saati sabah 7 yapın. TAP:Kaydet", g.tap(list, "Alarm ekle", edit).say)
        val end = g.tap(edit, "Kaydet", list)
        assertTrue(end.ended)
        assertEquals("DONE:Alarmınız kuruldu.", end.say)
    }

    @Test
    fun timerStartIsRingedOnlyWhenReady() {
        val g = guide(DailyAction.StartTimer(600))
        val tabs = screen(el("Zamanlayıcı", Bounds(800, 2100, 1050, 2200), pkg = clock), pkg = clock)
        fun page(ready: Boolean) = screen(el("Başlat", Bounds(400, 1900, 700, 2050), pkg = clock).copy(enabled = ready), pkg = clock)
        assertEquals("TAP:Zamanlayıcı", g.see(tabs).say)
        assertEquals("Önce süreyi 10 dakika yapın.", g.tap(tabs, "Zamanlayıcı", page(false)).say)
        assertEquals("TAP:Başlat", g.see(page(true)).say)
    }

    @Test
    fun aTabThatReportsNoClickStillCounts() {
        val g = guide(DailyAction.ShowAlarms)
        fun tabs(on: Boolean) = screen(el("Alarm", Bounds(0, 2100, 270, 2200), clickable = !on, pkg = clock), el("Dünya saati", Bounds(270, 2100, 540, 2200), pkg = clock), pkg = clock)
        assertEquals("TAP:Alarm", g.see(tabs(false)).say)
        assertEquals("DONE:Alarmlarınız bu ekranda.", g.see(tabs(true)).say)
    }

    @Test
    fun torchIsShownInTheQuickPanel() {
        fun panel(on: Boolean) = screen(
            el("El feneri", Bounds(538, 622, 765, 792), "qs_button", pkg = sysui).copy(checkable = true, checked = on), pkg = sysui,
        )
        val g = guide(DailyAction.Torch(true))
        assertEquals("PULL:false", g.see(main).say)
        assertEquals("ICON:El feneri".substringAfter(':'), g.see(panel(false)).say?.substringAfter(':'))
        assertTrue(g.tap(panel(false), "El feneri", panel(true)).ended)
        assertEquals("Fener zaten açık.", guide(DailyAction.Torch(true)).see(panel(true)).say)
    }

    @Test
    fun everyEverydayJobHasALesson() {
        val jobs = listOf(
            DailyAction.SetAlarm(7, 0), DailyAction.ShowAlarms, DailyAction.StartTimer(60), DailyAction.Torch(false), DailyAction.Silence(true), DailyAction.Silence(false),
            DailyAction.SetVolumeLevel(50), Action.AdjustVolume(tr.yasliasistan.core.decision.VolumeChange.UP), DailyAction.OpenCamera(), DailyAction.ShowPhotos(true),
            DailyAction.ShowCalls, DailyAction.AddContact(null, null), DailyAction.CallNumber("0"), DailyAction.Emergency, Action.OpenApp(InstalledApp("X", "x", "X")),
        ) + PhoneMove.entries.map(DailyAction::Move) + PhoneToggle.entries.map { DailyAction.SetSwitch(it, true) } + SearchPlace.entries.map { DailyAction.Search(it, "x") }
        assertEquals(emptyList<Action>(), jobs.filter { lesson(it) == Lesson.Unknown })
        assertEquals(emptyList<TeachTopic>(), TeachTopic.entries.filter { lesson(topic = it) == Lesson.Unknown })
        val bare = TeachRecipes { null }
        assertEquals(Lesson.Unknown, bare.lesson(DailyAction.Teach(DailyAction.OpenCamera())))
        assertFalse(bare.lesson(DailyAction.Teach(DailyAction.Torch(true))) == Lesson.Unknown)
    }

    @Test
    fun aRouteAnswerBecomesALesson() {
        assertEquals(4, (recipes.route(listOf("Genel yönetim", "Dil")) as Lesson.Steps).steps.size)
        assertEquals(Lesson.Unknown, recipes.route(listOf("[X]")))
    }
}
