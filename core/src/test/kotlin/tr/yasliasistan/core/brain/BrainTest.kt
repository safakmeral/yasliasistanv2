package tr.yasliasistan.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ExecutionCode
import tr.yasliasistan.core.action.ExecutionResult
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.contacts.ContactName
import tr.yasliasistan.core.screen.*

class BrainTest {
    private val people = listOf("Emir Can", "Ozan", "Ozan Site", "Nurcan Hala", "Ayşe Yılmaz", "Mehmet Usta", "Emre", "Selim").mapIndexed { i, n -> ContactName("$i", n) }
    private fun first(said: String) = NameSearch.find(said, people).firstOrNull()?.contact?.displayName

    @Test fun namesInOneWordOrTwoAndMisheard() {
        listOf("emircan", "emir can", "emre can", "emir jan", "emin can", "emircem", "amircan", "Emircan'ı").forEach { assertEquals(it, "Emir Can", first(it)) }
        assertEquals("Nurcan Hala", first("nur can"))
        assertEquals("Ayşe Yılmaz", first("Ayşe teyze"))
    }

    @Test fun theSameNameComesFirstAndTheOthersAreSeen() {
        val hits = NameSearch.find("Ozan", people)
        assertEquals(listOf("Ozan", "Ozan Site"), hits.map { it.contact.displayName }.take(2))
        assertEquals(1.0, hits[0].closeness, 0.0)
        assertTrue(hits[1].closeness < 1.0)
        assertEquals("Ozan Site", first("Ozan Site"))
        assertTrue(NameSearch.find("Kübra", people).isEmpty())
        // Phone, 28.12.2026: a surname that only sounds a little like a word of another entry brought that one.
        assertTrue(NameSearch.find("Kerem Demirci", listOf(ContactName("9", "Mavi Kort Tenisi"))).isEmpty())
    }

    @Test fun numbersAreHiddenAndComparable() {
        val n = PrivateNumbers()
        assertEquals("Numaram [TEL_1], yaz", n.hide("Numaram 0555 111 22 33, yaz"))
        assertEquals("[TEL_1]", n.hide("555 111 22 33"))
        assertEquals("555", n.hide("555"))
        assertEquals("0[TEL_1]".replace("[TEL_1]", "5551112233"), n.show("0[TEL_1]"))
        assertEquals("[KART_1]", n.hide("4111 1111 1111 1111"))
        assertEquals("12,4 GB, 28 Aralık 2026, 444 0 332", n.hide("12,4 GB, 28 Aralık 2026, 444 0 332"))
    }

    private fun el(id: Int, role: ElementRole, label: String?, editable: Boolean = false, secret: Boolean = false, pkg: String = "app", top: Int = id * 100) = ScreenElement(
        id, role, label, LabelSource.TEXT, TextKind.UI_LABEL, clickable = role != ElementRole.TEXT, longClickable = false, scrollable = false, editable = editable,
        checkable = false, checked = false, enabled = true, selected = false, focused = false, heading = false, inListItem = false, secret = secret, unlabeledIcon = false,
        bounds = Bounds(0, top, 500, top + 80), windowId = 1, packageName = pkg,
    )
    private fun screen(vararg e: ScreenElement) = ScreenSnapshot(listOf(ScreenWindow(1, WindowKind.APPLICATION, e.first().packageName, true)), e.toList(), false)

    /** A phone whose number box swallows all but the first three digits the first time. */
    private inner class Phone(private val thoughts: MutableList<String>, var page: ScreenSnapshot) : AgentWorld {
        val asked = ArrayList<String>()
        val done = ArrayList<ScreenAction>()
        val pressed = ArrayList<String>()
        var yes = false
        var bank: String? = null
        var typings = 0
        val said = ArrayList<String>()

        /** So many looks until the user has pressed in the window that is kept from us. */
        var sealedFor = 0
        override fun look() = if (sealedFor > 0) page.copy(sealed = "İzin verilsin mi?").also { sealedFor-- } else page
        override fun say(text: String) { said += text }
        override fun act(action: ScreenAction): ExecutionResult {
            done += action
            if (action is ScreenAction.TypeText) page = screen(el(1, ElementRole.TEXT_FIELD, if (typings++ == 0) action.text.take(3) else action.text, editable = true, top = 100))
            return ExecutionResult(ExecutionCode.SUCCESS, screenChanged = true, screen = page)
        }
        override fun appNamed(name: String): InstalledApp? = null
        override fun nameOf(packageName: String?) = "Deneme"
        override fun closed(packageName: String?) = if (packageName == bank) "kapalı" else null
        override fun think(system: String, user: String): AgentThought? { asked += user; return AgentThought.read(thoughts.removeAt(0)) }
        override fun ask(question: String) = "0555 999 88 77"
        override fun mayPress(button: String): Boolean { pressed += button; return yes }
        override val stopped = false
        override fun now() = 0L
        override fun sleep(ms: Long) = Unit
    }
    private fun move(ne: String, no: Int? = null, metin: String? = null) = """{"durum":"d","eylemler":[{"ne":"$ne","no":$no,"metin":${metin?.let { "\"$it\"" }}}]}"""

    @Test fun aWindowOnlyTheUserMayPressIsWaitedForWithoutAskingTheModel() {
        val phone = Phone(mutableListOf(move("bitti", metin = "Oldu.")), screen(el(1, ElementRole.BUTTON, "Devam")))
        phone.sealedFor = 4
        assertTrue(ScreenAgent(phone).run("İzin ver, sonra devam et") is AgentResult.Done)
        assertEquals(1, phone.said.size)
        assertEquals(1, phone.asked.size)
        assertTrue("kullanıcı kendisi bastı" in phone.asked.single())
    }

    @Test fun halfANumberIsNoticedAndTypedAgain() {
        val p = Phone(mutableListOf(move("yaz", 1, "[TEL_1]"), move("yaz", 1, "[TEL_1]"), move("bitti", metin = "Yazdım")), screen(el(1, ElementRole.TEXT_FIELD, null, editable = true)))
        val r = ScreenAgent(p).run("numaramı yaz: 0555 111 22 33") as AgentResult.Done
        assertEquals("Yazdım", r.text)
        assertTrue(p.asked[1], "kutuda şimdi \"555\" yazıyor" in p.asked[1])
        assertTrue("→ yazıldı" in p.asked[2] && "\"[TEL_1]\"" in p.asked[2])
        assertTrue(p.asked.none { "111 22" in it || "1112233" in it })
        assertEquals("5551112233", (p.done.last() as ScreenAction.TypeText).text)
    }

    @Test fun sendingNeedsAYesUnlessTheJobHasIt() {
        val page = screen(el(1, ElementRole.BUTTON, "Gönder"))
        fun phone() = Phone(mutableListOf(move("dokun", 1), move("bitti")), page)
        phone().let { assertEquals(AgentResult.Stopped, ScreenAgent(it).run("mesaj")); assertEquals(listOf("Gönder"), it.pressed); assertTrue(it.done.isEmpty()) }
        phone().let { ScreenAgent(it).run("mesaj", approved = true); assertTrue(it.pressed.isEmpty()); assertEquals(1, it.done.size) }
    }

    /** Phone, 28.12.2026: "ekran koruyucu ayarını aç" also switched the screen saver on. */
    @Test fun aPageThatIsOnlyWantedOpenIsNotChanged() {
        val page = screen(el(1, ElementRole.SWITCH, "Ekran koruyucuyu kullan"))
        fun phone() = Phone(mutableListOf(move("dokun", 1), move("bitti")), page)
        phone().let { assertTrue(ScreenAgent(it).run("ayarı aç", showOnly = true) is AgentResult.Done); assertTrue(it.done.isEmpty()) }
        phone().let { ScreenAgent(it).run("etkinleştir"); assertEquals(1, it.done.size) }
    }

    @Test fun aNumberNobodyGaveIsNotTyped() {
        val p = Phone(mutableListOf(move("yaz", 1, "[TEL_1]"), move("bitti")), screen(el(1, ElementRole.TEXT_FIELD, null, editable = true)))
        ScreenAgent(p).run("izin ver")
        assertTrue(p.done.isEmpty())
        assertTrue("böyle bir numara vermedi" in p.asked[1])
    }

    @Test fun ordinaryButtonsAreNotAskedAbout() {
        val g = PressGuard()
        listOf("İzin ver", "Devam Et", "Kaydet", "Kodu gönder", "Sırala", "Kabul et", "Yeni hesap oluştur", "Ara").forEach { assertFalse(it, g.needsYes(el(1, ElementRole.BUTTON, it), screen(el(1, ElementRole.BUTTON, it)))) }
        listOf("Gönder", "Satın al", "Hesabı sil", "Paylaş", "Sesli arama").forEach { assertTrue(it, g.needsYes(el(1, ElementRole.BUTTON, it), screen(el(1, ElementRole.BUTTON, it)))) }
    }

    @Test fun secretsAndClosedAppsStayOnThePhone() {
        val p = Phone(mutableListOf(move("yaz", 1, "x"), move("bitti")), screen(el(1, ElementRole.PASSWORD_FIELD, "gizlisöz", editable = true, secret = true)))
        ScreenAgent(p).run("giriş yap")
        assertTrue(p.done.isEmpty() && p.asked.none { "gizlisöz" in it })
        val b = Phone(mutableListOf(move("bitti")), screen(el(1, ElementRole.TEXT, "Bakiye 100 TL", pkg = "banka"))).also { it.bank = "banka" }
        ScreenAgent(b).run("bak")
        assertTrue(b.asked.none { "Bakiye" in it })
    }

    @Test fun messagesOfTheLiveLine() {
        val call = LiveWire.read("""{"toolCall":{"functionCalls":[{"id":"7","name":"ara","args":{"kisi":"k1"}}]}}""").single() as LiveEvent.Call
        assertEquals("k1", call.args["kisi"])
        assertEquals(listOf(LiveEvent.Heard("feneri"), LiveEvent.Interrupted, LiveEvent.TurnOver), LiveWire.read("""{"serverContent":{"inputTranscription":{"text":"feneri"},"interrupted":true,"turnComplete":true}}"""))
        assertTrue(LiveWire.read("bozuk").isEmpty())
        assertTrue("\"handle\":\"h\"" in LiveWire.setup("s", LivePrompt.TOOLS, "h"))
        assertNull(AgentThought.read("""{"eylemler":[]}"""))
    }
}
