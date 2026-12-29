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
            if (action is ScreenAction.Tap) leads[action.target.label]?.let { page = it }
            if (action is ScreenAction.Back && leads.isNotEmpty()) page = first
            if (action is ScreenAction.SetSlider && !action.touch) page = screen(*page.elements.map { e -> if (e.id == action.target.id) e.copy(rangeShare = action.to) else e }.toTypedArray())
            return ExecutionResult(ExecutionCode.SUCCESS, screenChanged = action !is ScreenAction.LongPress, screen = page)
        }
        override fun appNamed(name: String): InstalledApp? = null
        override val settingPages = listOf("Ekran", "Ekran koruyucu", "Yazı tipi ve boyutu", "Yazı tipi stili").map { InstalledApp(it, "com.android.settings", it) }
        override val people = setOf("ayse", "yilmaz")
        override fun research(question: String) = "Önce Profil, sonra Dil".also { lookedUp += question }
        override fun nameOf(packageName: String?) = "Deneme"
        override fun closed(packageName: String?) = if (packageName == bank) "kapalı" else null
        override fun think(system: String, user: String): AgentThought? { asked += user; return AgentThought.read(thoughts.removeAt(0)) }
        override fun ask(question: String) = "0555 999 88 77".also { questions += question }
        val questions = ArrayList<String>()

        /** The answers of the one who thinks it over; none = nobody answers. */
        val advices = ArrayList<Advice>()
        val told = ArrayList<String>()
        override fun advise(system: String, user: String): Advice? { told += user; return advices.removeFirstOrNull() }

        /** Where a tap leads, and where "geri" leads back to; empty = everything stays on [page]. */
        val leads = HashMap<String, ScreenSnapshot>()
        private val first = page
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

    private val home = screen(el(1, ElementRole.BUTTON, "Bildirimler"), el(2, ElementRole.BUTTON, "Eğitim, Dersler ve notlar"), el(3, ElementRole.BUTTON, "Ulaşım"))
    private val news = screen(el(1, ElementRole.TEXT, "Bildirim yok"), el(2, ElementRole.BUTTON, "Tümünü oku"))
    private val school = screen(el(1, ElementRole.TEXT, "Ders programı"), el(2, ElementRole.BUTTON, "Yoklama"))

    /** Phone, 29.12.2026: a page was opened and left again seven times before the user was asked what to do. */
    @Test fun aLoopIsBrokenAndThoughtOverWithEverythingSeen() {
        val loop = MutableList(5) { if (it % 2 == 0) move("dokun", 1) else move("geri") }
        val p = Phone(loop.also { it += move("dokun", 2); it += move("bitti") }, home)
        p.leads += mapOf("Bildirimler" to news, "Eğitim, Dersler ve notlar" to school)
        p.advices += Advice("Yoklama derslerle ilgilidir", "Eğitim'e dokun", null, null)
        val r = ScreenAgent(p).run("Yoklamaya nasıl girilir, göster", talk = listOf("Kullanıcı: yoklamaya nasıl girilir"))
        assertTrue(r is AgentResult.Done)
        assertEquals(2, p.done.count { (it as? ScreenAction.Tap)?.target?.label == "Bildirimler" })
        val told = p.told.single()
        listOf("yoklamaya nasıl girilir", "Tümünü oku", "Dersler ve notlar", "dokun \"Bildirimler\" (2 kez) → \"Bildirim yok\"", "ŞU ANKİ EKRAN").forEach { assertTrue("$it: $told", it in told) }
        assertTrue("Eğitim'e dokun" in p.asked.last().substringAfter("NOTLAR"))
    }

    /** Phone, 29.12.2026: signing in took seconds; the user was asked for a password while the next page was already there. */
    @Test fun nobodyIsAskedAboutAScreenThatHasGone() {
        val login = screen(el(1, ElementRole.BUTTON, "Giriş Yap"))
        var looks = 0
        val phone = Phone(mutableListOf(move("sor", metin = "Şifreniz nedir?"), move("bitti")), login)
        val p = object : AgentWorld by phone { override fun look() = if (looks++ == 0) login else home }
        assertTrue(ScreenAgent(p).run("ana sayfayı göster") is AgentResult.Done)
        assertTrue(phone.questions.isEmpty())
        assertTrue("bu arada değişti" in phone.asked[1] && "Ulaşım" in phone.asked[1])
    }

    /** What is asked on the internet comes from the one who saw the screens; what only the user knows is asked of the user. */
    @Test fun theAdviserAsksTheInternetOrTheUser() {
        val p = Phone(mutableListOf(move("olmadi", metin = "yok"), move("dokun", 2), move("bitti")), home)
        p.advices += Advice("Bilinmiyor", null, "Kampüs uygulamasının ana ekranında Eğitim, Ulaşım var; Ayşe için yoklama nerede", "Hangi dersin yoklaması?")
        ScreenAgent(p).run("yoklamayı aç")
        assertEquals(listOf("Kampüs uygulamasının ana ekranında Eğitim, Ulaşım var; (kişi) için yoklama nerede"), p.lookedUp)
        assertEquals(listOf("Hangi dersin yoklaması?"), p.questions)
        assertTrue("[TEL_1]" in p.asked[1])
    }

    /** The same key pressed again and again is no loop as long as something comes of it. */
    @Test fun whatChangesTheScreenMayBeDoneAgain() {
        var n = 0
        val p = object : AgentWorld by Phone(MutableList(5) { move("dokun", 1) }.also { it += move("bitti") }, home) {
            override fun look() = screen(el(1, ElementRole.BUTTON, "Ekle"), *(0..n++).map { el(it + 2, ElementRole.TEXT, "satır " + "x".repeat(it)) }.toTypedArray())
        }
        assertTrue(ScreenAgent(p).run("beş satır ekle") is AgentResult.Done)
    }

    /** Phone, 29.12.2026: a volume bar was touched and let go, because there was no way to say "to 80". */
    @Test fun aBarIsSetAndReadBack() {
        val bar = el(2, ElementRole.SLIDER, "AI asistanı").copy(rangeShare = .53f, scrollable = true)
        val p = Phone(mutableListOf(move("dokun", 2), move("kaydir", 2, "sol"), move("ayarla", 2, "80"), move("bitti")), screen(el(1, ElementRole.TEXT, "Ses"), bar))
        val r = ScreenAgent(p).run("asistanın sesini aç") as AgentResult.Done
        assertTrue(p.asked[0], "2 çubuk \"AI asistanı\" (%53)" in p.asked[0])
        assertTrue("ayarla" in p.asked[1])
        // The finger did nothing here; the bar was then told its place.
        assertEquals(listOf(true, false), p.done.map { (it as ScreenAction.SetSlider).touch })
        assertTrue(p.asked[3], "çubuk şimdi %80, oldu" in p.asked[3])
        assertEquals(listOf("ayarla AI asistanı"), r.way)
        val q = Phone(mutableListOf(move("ayarla", 2, "80"), move("bitti")), screen(el(1, ElementRole.TEXT, "Ses"), bar))
        ScreenAgent(q).run("ses ayarlarını göster", showOnly = true)
        assertTrue(q.done.isEmpty())
        // 42 is the step nearest to 40: it was set four times over. Five more than before is still a change.
        val near = Phone(mutableListOf(move("ayarla", 2, "40"), move("bitti")), screen(el(1, ElementRole.TEXT, "Ses"), bar.copy(rangeShare = .416f)))
        assertTrue(ScreenAgent(near).run("yüzde kırka getir") is AgentResult.Done)
        assertTrue(near.asked[1], "çubuk şimdi %41, oldu" in near.asked[1])
        assertTrue(near.done.isEmpty())
        val little = Phone(mutableListOf(move("ayarla", 2, "45"), move("bitti")), screen(el(1, ElementRole.TEXT, "Ses"), bar.copy(rangeShare = .4f)))
        ScreenAgent(little).run("biraz aç")
        assertEquals(2, little.done.size)
    }

    @Test fun theTalkAndTheJobBeforeAreTold() {
        val p = Phone(mutableListOf(move("dokun", 3), move("bitti")), home)
        val a = ScreenAgent(p)
        a.run("0555 111 22 33 için ulaşımı aç", Notes(listOf("önceki")).with("bundan önce"), talk = listOf("Kullanıcı: hayır, ulaşımı aç, 0555 111 22 33"))
        assertTrue(listOf("KONUŞMA\nKullanıcı: hayır, ulaşımı aç, [TEL_1]", "İŞ BAŞLARKEN ÖNDE: Deneme", "bundan önce").all { it in p.asked[0] })
        assertTrue("dokun 3 \"Ulaşım\"" in a.story!! && "TEL_" !in a.story!!)
    }

    /** Phone, 29.12.2026: "güncellemeleri aç" in WhatsApp went to the settings. */
    @Test fun whatTheAppInFrontShowsIsMeant() {
        val tabs = listOf("Sohbetler, 3 yeni", "Güncellemeler", "Topluluklar", "Aramalar")
        assertTrue(SettingPages.shown("durum güncellemelerini aç", tabs))
        assertFalse(SettingPages.shown("telefonun güncellemelerini aç", tabs))
        assertFalse(SettingPages.shown("pil sayfasını aç", tabs))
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

    /** Measured 29.12.2026: a model wrote 555 123 45 67 instead of [TEL_1]. */
    @Test fun aNumberTheModelMadeUpIsNotTyped() {
        val p = Phone(mutableListOf(move("yaz", 1, "555 123 45 67"), move("yaz", 1, "555 111 22 33"), move("bitti")), screen(el(1, ElementRole.TEXT_FIELD, null, editable = true)))
        ScreenAgent(p).run("numaramı yaz: 0555 111 22 33")
        assertTrue("uydurma; verdiği numara [TEL_1]" in p.asked[1])
        assertEquals("5551112233", (p.done.single() as ScreenAction.TypeText).text)
    }

    /** Phone, 29.12.2026: the user was asked to type a name and a password that were already there. */
    @Test fun aFilledLoginPageIsSeen() {
        val password = el(2, ElementRole.PASSWORD_FIELD, null, editable = true, secret = true)
        assertTrue("önce giriş düğmesine bas" in ScreenText.of(screen(el(1, ElementRole.TEXT_FIELD, "ornek", editable = true), password), PrivateNumbers()))
        assertFalse("giriş düğmesine" in ScreenText.of(screen(el(1, ElementRole.TEXT_FIELD, "Kullanıcı adı", editable = true).copy(labelSource = LabelSource.HINT), password), PrivateNumbers()))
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
