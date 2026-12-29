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

    /** A phone whose box changes what is typed into it as [box] says. */
    private inner class Phone(private val thoughts: MutableList<String>, var page: ScreenSnapshot, private val box: (String) -> String = { it }) : AgentWorld {
        val asked = ArrayList<String>()
        val done = ArrayList<ScreenAction>()
        val pressed = ArrayList<String>()
        var yes = false
        var bank: String? = null
        val lookedUp = ArrayList<String>()
        val said = ArrayList<String>()

        /** So many looks until the user has pressed in the window that is kept from us. */
        var sealedFor = 0
        override fun look() = if (sealedFor > 0) page.copy(sealed = "İzin verilsin mi?").also { sealedFor-- } else page
        override fun say(text: String) { said += text }
        override fun act(action: ScreenAction): ExecutionResult {
            done += action
            if (action is ScreenAction.TypeText) page = screen(el(1, ElementRole.TEXT_FIELD, box(action.text), editable = true, top = 100))
            return ExecutionResult(ExecutionCode.SUCCESS, screenChanged = action !is ScreenAction.LongPress, screen = page)
        }
        override fun appNamed(name: String): InstalledApp? = null
        override val settingPages = listOf("Ekran", "Ekran koruyucu", "Yazı tipi ve boyutu", "Yazı tipi stili").map { InstalledApp(it, "com.android.settings", it) }
        override val people = setOf("ayse", "yilmaz")
        override fun research(question: String) = "Önce Profil, sonra Dil".also { lookedUp += question }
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

    /** Phone, 29.12.2026: the same row was tapped for 40 seconds before the way was looked up. */
    @Test fun theSameThingOnTheSameScreenAgainIsBeingLost() {
        val p = Phone(mutableListOf(move("dokun", 1), move("dokun", 1), move("dokun", 1), move("bitti")), screen(el(1, ElementRole.BUTTON, "Profil")))
        assertTrue(ScreenAgent(p).run("dil ayarını bul") is AgentResult.Done)
        assertTrue("takıldın" !in p.asked[2])
        assertTrue("takıldın" in p.asked[3])
    }

    /** What the internet said is tried before the job is given up, but only once. */
    @Test fun aFoundWayIsNotGivenUpUntried() {
        val page = screen(el(1, ElementRole.BUTTON, "Profil"))
        val p = Phone(mutableListOf(move("arastir", metin = "dil nasıl değişir"), move("olmadi", metin = "yok"), move("dokun", 1), move("bitti")), page)
        assertTrue(ScreenAgent(p).run("dili değiştir") is AgentResult.Done)
        assertTrue("yolu denemedin" in p.asked[2])
        val q = Phone(mutableListOf(move("arastir", metin = "dil nasıl değişir"), move("olmadi", metin = "yok"), move("olmadi", metin = "telefonda yapılamıyor")), page)
        assertEquals("telefonda yapılamıyor", (ScreenAgent(q).run("dili değiştir") as AgentResult.Failed).text)
    }

    @Test fun halfANumberIsNoticedAndTypedAgain() {
        var typings = 0
        val p = Phone(mutableListOf(move("yaz", 1, "[TEL_1]"), move("yaz", 1, "[TEL_1]"), move("bitti", metin = "Yazdım")), screen(el(1, ElementRole.TEXT_FIELD, null, editable = true))) { t -> if (++typings <= 3) t.take(3) else t }
        val r = ScreenAgent(p).run("numaramı yaz: 0555 111 22 33") as AgentResult.Done
        assertEquals("Yazdım", r.text)
        assertTrue(p.asked[1], "kutuda şimdi \"+90\" yazıyor" in p.asked[1])
        assertTrue("→ yazıldı" in p.asked[2] && "\"[TEL_1]\"" in p.asked[2])
        assertTrue(p.asked.none { "111 22" in it || "1112233" in it })
        assertEquals("5551112233", (p.done.last() as ScreenAction.TypeText).text)
    }

    /** The box of a card app: +90 is printed beside it, it takes ten digits and puts its own spaces in. */
    @Test fun aNumberFitsTheBoxAndIsNeverTypedTheSameWayAfterARefusal() {
        val tenDigits = { t: String -> t.filter(Char::isDigit).take(10).let { "${it.take(3)} ${it.drop(3).take(3)} ${it.drop(6)}" } }
        val p = Phone(mutableListOf(move("yaz", 1, "05551112233"), move("bitti")), screen(el(1, ElementRole.TEXT_FIELD, null, editable = true)), tenDigits)
        ScreenAgent(p).run("numaramı yaz: 0555 111 22 33")
        assertEquals(listOf("05551112233", "5551112233"), p.done.map { (it as ScreenAction.TypeText).text })
        assertTrue("→ yazıldı" in p.asked[1])
        val again = Phone(mutableListOf(move("yaz", 1, "[TEL_1]"), move("yaz", 1, "05[TEL_1]"), move("yaz", 1, "[TEL_1]")).also { it += move("bitti") }, screen(el(1, ElementRole.TEXT_FIELD, null, editable = true)))
        ScreenAgent(again).run("numaramı yaz: 0555 111 22 33")
        assertEquals(listOf("5551112233", "05551112233", "+905551112233"), again.done.map { (it as ScreenAction.TypeText).text })
    }

    @Test fun aNumberThatIsADigitShortIsNoticed() {
        assertEquals(10, PrivateNumbers.misheard("numaramı yaz: 0555 111 22 3"))
        assertEquals(12, PrivateNumbers.misheard("0555 111 222 33"))
        assertEquals(4, PrivateNumbers.misheard("0555 numarasını yaz"))
        assertEquals(3, PrivateNumbers.misheard("numaramı yaz 055"))
        listOf("0555 111 22 33", "555 111 22 33", "+90 555 111 22 33", "444 0 332", "5000 lira", "28.12.2026", "0212 555 11 22", "05.01.2027 saat 14.30", "550 lira", "saat 05").forEach { assertNull(it, PrivateNumbers.misheard(it)) }
    }

    @Test fun anUnknownWayIsLookedUpWithoutNamesAndRemembered() {
        val p = Phone(mutableListOf(move("arastir", metin = "Örnek uygulamasında Ayşe'ye 0555 111 22 33 ile a@b.com nasıl eklenir"), move("dokun", 1), move("bitti")), screen(el(1, ElementRole.BUTTON, "Profil")))
        val r = ScreenAgent(p).run("Ayşe Yılmaz'ı ekle") as AgentResult.Done
        assertEquals(listOf("Örnek uygulamasında (kişi) (numara) ile (adres) nasıl eklenir"), p.lookedUp)
        assertTrue("Önce Profil" in p.asked[1])
        assertEquals("(kişi) (kişi) ekle", r.goal)
        assertEquals(listOf("dokun Profil"), r.way)
    }

    /** Nobody is told "yapamadım" before the way was looked up; a job that goes well is not held up. */
    @Test fun theAgentIsSentToLookItUpBeforeItGivesUp() {
        val p = Phone(mutableListOf(move("olmadi", metin = "Bilmiyorum"), move("olmadi", metin = "Yok")), screen(el(1, ElementRole.BUTTON, "Profil")))
        assertEquals(AgentResult.Failed("Yok", lost = true), ScreenAgent(p).run("dili değiştir"))
        assertTrue("arastir" in p.asked[1].substringAfter("ADIMLAR"))
        val stuck = Phone(MutableList(3) { move("uzun_bas", 1) }.also { it += move("bitti") }, screen(el(1, ElementRole.BUTTON, "Profil")))
        ScreenAgent(stuck).run("dili değiştir")
        assertTrue("takıldın" !in stuck.asked[2] && "takıldın" in stuck.asked[3])
    }

    @Test fun aSettingsPageIsOpenedByItsOwnName() {
        val p = Phone(mutableListOf(move("ayar_ac", metin = "Yazı tipi ve boyutu"), move("ayar_ac", metin = "Yazı"), move("bitti")), screen(el(1, ElementRole.BUTTON, "Geri")))
        val r = ScreenAgent(p).run("yazı tipi boyutu sayfasını göster", showOnly = true) as AgentResult.Done
        assertTrue("AYAR SAYFALARI: Yazı tipi ve boyutu, Yazı tipi stili" in p.asked[0])
        assertEquals("Yazı tipi ve boyutu", (p.done.single() as ScreenAction.OpenApp).app.label)
        assertTrue("yakın adlar" in p.asked[2])
        assertEquals(listOf("ayar_ac Yazı tipi ve boyutu"), r.way)
        assertTrue(SettingPages.like("Emir Can'dan bir şarkı aç", p.settingPages).isEmpty())
    }

    @Test fun theRememberedWayHasNoDetoursAndNoContents() {
        val page = screen(el(1, ElementRole.BUTTON, "Menü"), el(2, ElementRole.BUTTON, "Yanlış yer"), el(3, ElementRole.TEXT_FIELD, null, editable = true))
        val p = Phone(mutableListOf(move("dokun", 1), move("dokun", 2), move("geri"), move("yaz", 3, "akşama gelirim"), move("bitti")), page)
        val r = ScreenAgent(p).run("nota akşama gelirim yaz") as AgentResult.Done
        assertEquals(listOf("dokun Menü", "yaz (kutuya)"), r.way)
        assertEquals("nota (metin) yaz", r.goal)
    }

    /** Once the model takes a known way the next buttons need no thinking; a switch is looked at first. */
    @Test fun aKnownWayIsFollowedWithoutAskingAtEveryStep() {
        val page = screen(el(1, ElementRole.BUTTON, "Menü"), el(2, ElementRole.BUTTON, "Dil, Türkçe"), el(3, ElementRole.SWITCH, "Gece"))
        val known = Notes(ways = listOf(listOf("dokun Menü", "dokun Dil", "dokun Gece", "dokun Dil")))
        val p = Phone(mutableListOf(move("dokun", 1), move("bitti")), page)
        ScreenAgent(p).run("dili göster", known)
        assertEquals(2, p.done.size)
        assertEquals(2, p.asked.size)
        val other = Phone(mutableListOf(move("dokun", 2), move("bitti")), page)
        ScreenAgent(other).run("dili göster", known)
        assertEquals(1, other.done.size)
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
