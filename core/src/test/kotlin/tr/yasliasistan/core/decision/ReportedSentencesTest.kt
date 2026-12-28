package tr.yasliasistan.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.clarify.DailyRule
import tr.yasliasistan.core.clarify.PhoneFacts
import tr.yasliasistan.core.context.ConversationContext
import tr.yasliasistan.core.context.FollowUpCommands
import tr.yasliasistan.core.context.SpokenAmounts
import tr.yasliasistan.core.context.BothPhrases
import tr.yasliasistan.core.guide.DutyPharmacies
import java.time.LocalDateTime

/** The sentences the user reported as misunderstood on 27-28.12.2026, word for word. */
class ReportedSentencesTest {
    private var home: String? = null
    private var duty = emptyList<String>()
    private val facts = object : PhoneFacts {
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 12, 28, 14, 30)
        override fun battery() = PhoneFacts.Battery(60, false)
        override fun district() = home
        override fun duty() = duty
    }
    private val apps = listOf(InstalledApp("Play Store", "com.android.vending", ""), InstalledApp("YouTube", "com.google.android.youtube", ""), InstalledApp("Candy Crush Saga", "com.king.candy", ""))
    private val rule = DailyRule(facts, InstalledAppsSource { apps })

    private fun act(s: String) = (rule.apply(Command(s)) as? Decision.Act)?.action
    private fun said(s: String) = (rule.apply(Command(s)) as? Decision.Say)?.text

    @Test
    fun dayAndTimeInOneSentence() {
        val both = listOf("Saat öğleden sonra 2:30.", "Bugün 28 Aralık 2026, pazartesi.")
        for (s in listOf("saat kaç ve bugün günlerden ne", "bugün günlerden ne ve saat kaç", "saat kaç bugün günlerden ne", "günü ve saati söyler misin", "bugün günlerden ne saat kaç")) {
            val text = said(s)
            assertTrue("$s -> $text", text != null && both.all { it in text })
        }
        assertTrue(said("saat kaç")!!.startsWith("Saat"))
        assertNull(rule.apply(Command("ayşe saat kaçta gelecek")))
    }

    /** A question said instead of the address must not be written down as one. */
    @Test
    fun onlyAnAddressIsTakenForTheHome() {
        val ask = rule.apply(Command("eve nasıl giderim")) as Decision.Ask
        for (s in listOf("wifi açık mı bir de atatürk kaç yılında doğdu", "saat kaç", "feneri aç", "hava nasıl")) assertNull(s, ask.pending.answer(Command(s)))
        assertEquals(DailyAction.GoHome("Yukarı Zaferiye Mahallesi Lale Sokak 5 Keşan", remember = true), (ask.pending.answer(Command("Yukarı Zaferiye Mahallesi Lale Sokak 5 Keşan")) as Decision.Act).action)
        assertEquals(DailyAction.SetHome(null), act("ev adresimi unut"))
        assertTrue(rule.apply(Command("ev adresimi değiştir")) is Decision.Ask)
        assertTrue(said("ev adresim ne")!!.startsWith("Ev adresinizi bilmiyorum"))
    }

    @Test
    fun sumsWithTheCalendar() {
        assertEquals("2003, 23 yıl önceydi.", said("2003 kaç sene önceydi"))
        assertEquals("2003, 23 yıl önceydi.", said("2003 yılı kaç yıl önceydi"))
        assertEquals("4 gün var. 1 Ocak 2027 cuma.", said("yılbaşına kaç gün var"))
        assertEquals("23 Nisan 2027 cuma.", said("23 nisan hangi güne geliyor"))
        assertTrue(said("1950 doğumluyum kaç yaşındayım")!!.contains("76"))
        assertTrue(said("saat sekize ne kadar var")!!.contains("5 saat 30 dakika"))
        // Knowledge is for the cloud.
        assertNull(rule.apply(Command("atatürk kaç yılında doğdu")))
    }

    @Test
    fun appsAreFetched() {
        assertEquals(DailyAction.StoreJob(StoreDeed.INSTALL, "Subway Surf"), act("Subway Surf indir"))
        assertEquals(DailyAction.StoreJob(StoreDeed.INSTALL, "Subway Surf"), act("Play Store'dan Subway Surf indir"))
        assertEquals(DailyAction.StoreJob(StoreDeed.INSTALL, "e-Devlet"), act("bana e-Devlet uygulamasını indirir misin"))
        assertEquals(Action.OpenApp(apps[2]), act("Candy Crush Saga indir"))
        assertEquals(DailyAction.RemoveApp(apps[2]), act("Candy Crush Saga'yı sil"))
        assertEquals(DailyAction.StoreJob(StoreDeed.UPDATE, "YouTube"), act("YouTube'u güncelle"))
        for (s in listOf("alarm kur", "ayşeyi sil", "fotoğrafı sil", "telefonu güncelle", "dosyayı indir")) assertTrue(s, act(s) !is DailyAction.StoreJob && act(s) !is DailyAction.RemoveApp)
    }

    @Test
    fun picturesAreSearchedAsPictures() {
        assertEquals(DailyAction.Search(SearchPlace.IMAGES, "gül"), act("Google'dan gül resmi göster"))
        assertEquals(DailyAction.Search(SearchPlace.IMAGES, "kedi"), act("kedi resimleri göster"))
        assertTrue(act("Ayşe'nin fotoğrafını göster") !is DailyAction.Search)
        assertTrue(act("fotoğraflarımı göster") !is DailyAction.Search)
    }

    @Test
    fun thePharmacyOnDuty() {
        assertTrue(rule.apply(Command("en yakın nöbetçi eczaneye yol tarifi ver")) is Decision.Ask)
        val asked = rule.apply(Command("en yakın nöbetçi eczaneyi bul")) as Decision.Ask
        assertEquals(DailyAction.FindPharmacy("Keşan", remember = true), (asked.pending.answer(Command("Keşan'dayım")) as Decision.Act).action)
        assertEquals(DailyAction.FindPharmacy("Keşan"), act("Keşan nöbetçi eczane"))
        assertEquals(DailyAction.FindPharmacy("Keşan"), act("Keşan'da nöbetçi eczane hangisi"))
        home = "Keşan"
        assertEquals(DailyAction.FindPharmacy("Keşan"), act("en yakın nöbetçi eczaneyi bul"))
        duty = listOf("Serap Eczanesi, Çetin Emeç Caddesi", "Pınar Eczanesi, Kurtuluş Caddesi")
        assertEquals(DailyAction.Search(SearchPlace.ROUTE, duty[1]), act("ikincisine git"))
        assertEquals(DailyAction.Search(SearchPlace.ROUTE, duty[0]), act("serap olana"))
        assertNull(rule.apply(Command("evet")))
    }

    /** What Chrome gave for the real page on 28.12.2026. */
    @Test
    fun thePharmacyPageIsRead() {
        val page = listOf(
            "Keşan Nöbetçi Eczaneleri (Edirne)", "Eczane adı Eczane Eczane adresi Adres Eczane telefonu Telefon",
            "Serap Eczanesi yol tarifi Yukarı Zaferiye Mahallesi, Çetin Emeç Caddesi, No:2 Keşan / Edirne 0 (284) 715-14-94", "Serap Eczanesi", "yol tarifi",
            "Yukarı Zaferiye Mahallesi, Çetin Emeç Caddesi, No:2 Keşan / Edirne\n", "0 (284) 715-14-94", "Bugün Keşan ilçesinde 1 nöbetçi eczane bulunuyor.", "Tüm Keşan eczaneleri", "İlçe Seç",
        )
        val one = DutyPharmacies.read(page).single()
        assertEquals("Serap Eczanesi", one.name)
        assertEquals("Yukarı Zaferiye Mahallesi, Çetin Emeç Caddesi, No:2 Keşan / Edirne", one.address)
        assertEquals("0 (284) 715-14-94", one.phone)
        assertTrue(DutyPharmacies.read(listOf("Keşan Nöbetçi Eczaneleri (Edirne)", "Tüm Keşan eczaneleri")).isEmpty())
    }

    @Test
    fun backToHowItWas() {
        for (s in listOf("ekran parlaklığını eski haline getir", "ekran parlaklığını eski haline döndür", "parlaklığı önceki haline getir")) assertEquals(s, DailyAction.Restore(Restorable.BRIGHTNESS), act(s))
        assertEquals(DailyAction.Restore(Restorable.SOUND), act("sesi eski haline getir"))
        assertEquals(DailyAction.Restore(Restorable.TEXT_SIZE), act("yazıları eski haline getir"))
    }

    @Test
    fun aFewOddLittleSteps() {
        val bigger = Action.OpenSystemScreen(SystemScreen.TEXT_SIZE, true)
        val s = Command("bir iki fiske kadar daha küçült")
        val step = FollowUpCommands.of(s, bigger)!!.action
        assertEquals(bigger.copy(raise = false), step)
        assertEquals(bigger.copy(raise = false, steps = 2), SpokenAmounts.counted(s, step))
        assertEquals(bigger, FollowUpCommands.of(Command("bi zerre daha büyüt"), bigger)!!.action)
        // "Bir" is one, and a time or a percentage is no number of steps.
        assertEquals(1, SpokenAmounts.steps(Command("bir tık daha").tokens))
        assertEquals(1, SpokenAmounts.steps(Command("beş dakika daha").tokens))
    }

    @Test
    fun beingPutRight() {
        val context = ConversationContext(BothPhrases)
        val c = DecisionCoordinator(DecisionEngine(RuleLayer(listOf(rule))), BothPhrases, context = context)
        assertTrue(c.decide(1, "kurtlar vadisi aç") is tr.yasliasistan.core.dialog.DialogEvent.Proceeding)
        assertEquals(DailyAction.Play("kurtlar vadisi"), c.takeAction(1))
        c.decide(2, "hayır onu değil Ezel'i")
        assertEquals(DailyAction.Play("Ezel"), c.takeAction(2))
        c.decide(3, "hayır feneri aç")
        assertEquals(DailyAction.Torch(true), c.takeAction(3))
    }
}
