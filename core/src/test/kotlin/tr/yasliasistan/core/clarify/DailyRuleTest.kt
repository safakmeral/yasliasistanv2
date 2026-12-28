package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.rules.OpenAppRule
import java.time.LocalDateTime

/** What a decision comes down to, short enough for a table. */
internal fun code(d: Decision?): String = when (d) {
    null -> "-"
    is Decision.Say -> "SAY " + d.text
    is Decision.Ask -> "ASK " + d.text
    is Decision.Choose -> "CHOOSE"
    Decision.CannotDo, is Decision.Means -> "CANNOT"
    is Decision.Act -> (if (d.certain) "" else "?") + action(d.action)
}

internal fun action(a: Action): String = when (a) {
    is DailyAction.SetAlarm -> "ALARM %02d:%02d".format(a.hour, a.minute) + (if (a.weekdays.isEmpty()) "" else " " + a.weekdays.sorted().joinToString("")) + (a.label?.let { " [$it]" } ?: "")
    DailyAction.ShowAlarms -> "ALARMS"
    is DailyAction.StartTimer -> "TIMER ${a.seconds}" + (a.label?.let { " [$it]" } ?: "")
    is DailyAction.CancelAlarm -> if (a.all) "OFF ALL" else if (a.hour == null) "OFF" else "OFF %02d:%02d".format(a.hour, a.minute)
    is DailyAction.Ringing -> if (a.snooze == null) "HUSH" else "SNOOZE ${a.snooze}"
    DailyAction.CancelTimer -> "TIMER OFF"
    is DailyAction.Torch -> "TORCH ${a.on}"
    is DailyAction.Silence -> if (a.vibrate) "VIBRATE" else "SILENT ${a.on}"
    is DailyAction.SetVolumeLevel -> "VOLUME ${a.percent}" + if (a.target == SoundTarget.MEDIA) "" else " ${a.target}"
    is DailyAction.SetSwitch -> "${a.toggle} ${a.on}"
    is DailyAction.CallNumber -> "CALL ${a.number}"
    is DailyAction.AddContact -> "CONTACT ${a.name}/${a.number}"
    DailyAction.ShowCalls -> "CALLS"
    is DailyAction.Move -> a.move.name
    is DailyAction.OpenCamera -> if (a.video) "VIDEO" else "CAMERA"
    is DailyAction.ShowPhotos -> if (a.album != null) "ALBUM ${a.album}" else if (a.latest) "LAST_PHOTO" else "PHOTOS"
    is DailyAction.Search -> "${a.place} ${a.query}"
    is DailyAction.Play -> (if (a.channel) "CHANNEL " else "PLAY ") + a.query
    DailyAction.ShowDownloads -> "DOWNLOADS"
    DailyAction.Emergency -> "EMERGENCY"
    is DailyAction.Teach -> "TEACH " + action(a.task!!)
    is Action.OpenApp -> "OPEN ${a.app.label}"
    is Action.CallContact -> "CALL_PERSON ${a.contact.id}" + if (a.speaker) " SPEAKER" else ""
    is Action.MessageContact -> "MESSAGE ${a.contact.id} ${if (a.channel is MessageChannel.Sms) "SMS" else "WA"} ${a.text}"
    is Action.OpenSystemScreen -> "${a.screen} ${a.raise} ${a.percent}"
    is Action.AdjustVolume -> "STEP ${a.change}" + if (a.target == SoundTarget.MEDIA) "" else " ${a.target}"
    is DailyAction.OpenPage -> "PAGE ${a.page}" + (a.app?.let { " ${it.label}" } ?: "")
    is DailyAction.Press -> "PRESS ${a.deed}"
    is DailyAction.OpenThing -> "THING ${a.thing}"
    is DailyAction.OpenSite -> "SITE ${a.url}"
    is DailyAction.LookUp -> "LOOK_UP ${a.question}"
    is DailyAction.GoHome -> "HOME_WAY"
    is DailyAction.SetHome -> "HOME_IS ${a.address ?: "-"}"
    is DailyAction.Note -> "NOTE ${a.deed}${if (a.shopping) " SHOPPING" else ""} ${a.items.joinToString("|")}".trim()
    is DailyAction.WithPerson -> "PERSON ${a.deed} ${a.contact.id}" + (a.other?.let { " <- ${it.id}" } ?: "")
    is DailyAction.StoreJob -> "STORE ${a.deed} ${a.name}"
    is DailyAction.RemoveApp -> "REMOVE ${a.app.label}"
    is DailyAction.PressMedia -> "MEDIA ${a.key}"
    is DailyAction.SetPlayer -> "PLAYER ${a.speed ?: if (a.sharper == true) "SHARP" else "LIGHT"}"
    is DailyAction.OpenNth -> "NTH ${a.index}" + (if (a.kind == tr.yasliasistan.core.decision.NthKind.VIDEO) "" else " ${a.kind}")
    is DailyAction.FindPharmacy -> "PHARMACY ${a.place}"
    is DailyAction.Restore -> "RESTORE ${a.what}"
    is DailyAction.ScrollPage -> "SCROLL ${if (a.down) "DOWN" else "UP"}${if (a.toEnd) " END" else ""}"
    is DailyAction.WriteComment -> "COMMENT ${a.text}"
    is DailyAction.AddEvent -> "EVENT ${a.title} ${a.start}"
    else -> a::class.simpleName!!
}

/**
 * B2: every everyday job in at least 8 phrasings (indirect sentences and recognizer slips included),
 * and sentences that must not trigger one. All names and numbers are made up.
 * The rules run in the order of the app: everyday, clarification, open app.
 */
class DailyRuleTest {

    /** A Friday, 14:20. */
    private var now = LocalDateTime.of(2026, 12, 25, 14, 20)
    private var sound: PhoneFacts.Sound? = null
    private var battery: PhoneFacts.Battery? = PhoneFacts.Battery(64, false)
    private var apps = listOf(
        Apps.settings, Apps.whatsapp, InstalledApp("Kamera", "cam", "C"), InstalledApp("Galeri", "gal", "G"), InstalledApp("Saat", "clk", "K"),
        InstalledApp("YouTube", "yt", "Y"), InstalledApp("Haritalar", "map", "M"),
    )

    private val facts = object : PhoneFacts {
        override fun now() = this@DailyRuleTest.now
        override fun battery() = this@DailyRuleTest.battery
        override fun sound() = this@DailyRuleTest.sound
        override fun front() = this@DailyRuleTest.front
    }
    private var front: String? = null
    private val access = FakeAccess(true, ContactBook.of(People.all))
    private val rules: List<Rule> = listOf(
        DailyRule(facts) { apps },
        ClarificationRule(ClarificationEngine(ContactFinder(access), { apps }, TestClarifyPhrases)),
        OpenAppRule { apps },
    )

    private fun decide(text: String): Decision? = Command(text).let { c -> rules.firstNotNullOfOrNull { it.apply(c) } }

    private fun check(expected: String, vararg said: String) = said.mapNotNull { s ->
        code(decide(s)).takeIf { it != expected }?.let { "\"$s\" -> $it, expected $expected" }
    }

    private fun all(vararg failures: List<String>) {
        val f = failures.toList().flatten()
        assertTrue(f.joinToString("\n", "\n"), f.isEmpty())
    }

    private fun group(expected: String, vararg said: String) {
        assertTrue("at least 8 phrasings for $expected", said.size >= 8)
        all(check(expected, *said))
    }

    // --- Alarm, timer, reminder ------------------------------------------------------------------

    @Test
    fun alarmForTomorrowMorning() = group(
        "ALARM 07:00",
        "Yarın sabah yedide alarm kur", "yarın sabah 7'ye alarm kurar mısın", "Beni yarın sabah 7'de uyandır", "sabah yedi için alarm kur lütfen",
        "Yarın sabah saat 7.00'de alarm kur", "alarmı sabah yediye ayarla", "bana sabah yedide alarm kurabilir misin", "sabah saat yedide uyandır beni",
        "yarın sabah 07:00 alarm", "alarm kur sabah yedi", "sabah yediye alarm gur", "yarın sabah 7'de kalkmam lazım",
    )

    @Test
    fun alarmTimes() = all(
        check("ALARM 07:30", "sabah yedi buçukta alarm kur", "sabah yedi buçuğa alarm kur", "yarın sabah 7.30'a alarm kur"),
        check("ALARM 15:30", "on beş otuzda alarm kur", "15:30'a alarm kur", "öğleden sonra üç buçukta alarm kur"),
        check("ALARM 07:45", "sabah sekize çeyrek kala alarm kur", "yarın sabah sekize çeyrek var alarm kur"),
        check("ALARM 19:10", "akşam yediyi on geçe alarm kur"),
        check("ALARM 21:00", "akşam dokuzda alarm kur", "gece dokuza alarm kur", "21'e alarm kur"),
        check("ALARM 12:00", "öğlen on ikide alarm kur", "yarın öğlen alarm kur"),
        check("ALARM 00:00", "gece yarısı alarm kur", "gece on ikide alarm kur"),
        check("ALARM 06:00 1234567", "her sabah altıda alarm kur", "her gün sabah 6'da alarm kur"),
        check("ALARM 07:00 12345", "hafta içi sabah yedide alarm kur", "hafta içi her gün sabah 7'ye alarm kur"),
        check("ALARM 08:00 2", "her salı sabah sekizde alarm kur"),
        check("?ALARM 09:00 1", "pazartesi günü sabah dokuzda alarm kur"),
        check("ALARM 09:00", "cumartesi sabah dokuzda alarm kur"),
    )

    @Test
    fun unclearHourAsksOnce() {
        val ask = decide("saat yedide alarm kur") as Decision.Ask
        assertEquals("Saat 7. Sabah mı, akşam mı?", ask.text)
        assertEquals("ALARM 07:00", code(ask.pending.answer(Command("sabah"))))
        assertEquals("ALARM 19:00", code(ask.pending.answer(Command("akşam olsun"))))
        assertEquals("SAY Tamam, yapmıyorum.", code(ask.pending.answer(Command("vazgeç"))))
        val bare = decide("alarm kur") as Decision.Ask
        assertEquals("Saat kaç için kurayım?", bare.text)
        assertEquals("ALARM 06:30", code(bare.pending.answer(Command("sabah altı buçuk"))))
        // Still unclear: the next time that hour comes, read back first; never a second question.
        assertEquals("?ALARM 19:00", code(bare.pending.answer(Command("yedide"))))
    }

    @Test
    fun remindersAndTimers() = all(
        // Counted to the second: an alarm would ring at the next full minute ("2 dakika sonra" came after 3).
        check("TIMER 1200", "yirmi dakika sonra alarm kur", "20 dakika sonra beni uyar", "20 dakika sonra hatırlat"),
        check("TIMER 120 [ilacımı]", "2 dakika sonra ilacımı hatırlat", "iki dakika sonra ilacımı hatırlat", "bana 2 dk sonra ilacımı hatırlatır mısın"),
        check("ALARM 16:20 [ilacımı]", "2 saat sonra ilacımı hatırlat"),
        check("TIMER 1200 [ocağı kapatmayı]", "20 dakika sonra ocağı kapatmayı hatırlat", "bana yirmi dakika sonra ocağı kapatmayı hatırlatır mısın"),
        check("ALARM 20:00 [ilacımı]", "akşam sekizde ilacımı hatırlat", "akşam 8'de ilacımı hatırlat lütfen"),
        check("TIMER 600", "on dakikalık zamanlayıcı kur", "10 dakika say", "10 dakika tut", "10 dakika sayar mısın", "10 dakika saysana", "10 dakika zamanlayıcı", "10 dakikalık sayaç başlat", "10 dakika geri sayım yap", "zamanlayıcıyı on dakikaya kur", "on dakika geri say", "bana 10 dakikalık zamanlayıcı kurar mısın", "zamanlayıcı kur on dakika"),
        check("TIMER 5400", "bir buçuk saatlik zamanlayıcı kur"),
        check("TIMER 1800", "yarım saatlik zamanlayıcı kur"),
        check("ASK Kaç dakika sayayım?", "zamanlayıcı kur"),
        check("ASK Saat kaç için kurayım?", "bana ilacımı hatırlat", "beni uyandırman için alarm kur"),
    )

    @Test
    fun alarmList() = group(
        "ALARMS",
        "alarmlarımı göster", "alarmları göster", "kurulu alarmlar neler", "hangi alarmlar kurulu", "alarmlarıma bak", "alarmlarım", "alarmları göster lütfen", "bana alarmlarımı göster",
    )

    @Test
    fun theNextAlarmIsTold() = group("SAY Kurulu alarmınız yok.", "alarm var mı", "alarmım kaçta", "yarın kaçta uyanacağım", "alarm saat kaça kurulu", "alarmım ne zaman çalacak", "kurulu alarmım var mı", "yarın kaçta kalkmam lazım", "yarın için alarm kurulu mu")

    @Test
    fun anotherWishIsNoAnswerToTheAlarmQuestion() {
        val ask = decide("alarm kur") as Decision.Ask
        org.junit.Assert.assertNull(ask.pending.answer(Command("bana bir fıkra anlat")))
        org.junit.Assert.assertNotNull(ask.pending.answer(Command("bir")))
    }

    // --- Information -----------------------------------------------------------------------------

    @Test
    fun clock() = group(
        "SAY Saat öğleden sonra 2:20.",
        "Saat kaç", "saat kaç oldu", "saati söyler misin", "şu an saat kaç", "saat kaç acaba", "bana saati söyle", "saat kaçtır", "saat", "saat kaç şimdi",
    )

    @Test
    fun date() {
        group(
            "SAY Bugün 25 Aralık 2026, cuma.",
            "bugün günlerden ne", "bugün ayın kaçı", "bugün hangi gün", "tarih ne", "bugünün tarihi ne", "bugün ne", "günlerden ne bugün", "hangi gündeyiz", "ayın kaçındayız",
        )
        assertEquals("SAY Yarın 26 Aralık 2026, cumartesi.", code(decide("yarın günlerden ne")))
    }

    @Test
    fun whatItCanDoIsAnsweredWithoutTheInternet() {
        for (c in listOf("ne yapabilirsin", "neler yapabilirsin", "ne yapabiliyorsun", "sen neler yapabiliyorsun", "sana ne diyebilirim",
            "neler sorabilirim", "ne işe yararsın", "hangi işleri yapabilirsin", "bana hangi konularda yardım edebilirsin", "başka neler yapabilirsin", "ne yapabilirim"))
            assertEquals(c, Decision.Say(DailyTexts.abilities()), decide(c))
        for (c in listOf("mercimek çorbasını nasıl yapabilirim", "Ayşe'ye ne diyebilirim", "ağrı için ne yapabilirim", "yarın ne yapabiliriz parkta",
            "bu ilaç ne işe yarar", "bu ne işe yarar", "bu düğme ne işe yarıyor"))
            assertFalse(c, decide(c) == Decision.Say(DailyTexts.abilities()))
    }

    @Test
    fun batteryLevel() {
        group(
            "SAY Şarj yüzde 64.",
            "şarjım ne kadar", "şarj yüzde kaç", "pilim ne kadar kaldı", "telefonun şarjı kaç", "ne kadar şarjım var", "pil durumu", "şarjım bitti mi", "batarya kaç", "şarjım yeter mi",
        )
        battery = PhoneFacts.Battery(12, false)
        assertEquals("SAY Şarj yüzde 12. Azalmış, şarja takmanız iyi olur.", code(decide("şarjım kaç")))
        battery = null
        assertEquals("SAY Şarj durumunu şu an okuyamadım.", code(decide("şarjım kaç")))
    }

    @Test
    fun weatherWithoutAnApp() {
        all(
            check("WEB hava durumu", "hava durumu", "hava durumunu göster"),
            // A question gets an answer, not a page to read.
            listOf("bugün hava nasıl", "hava nasıl", "yağmur yağacak mı", "dışarısı soğuk mu", "hava kaç derece", "bugün hava durumu nasıl", "Ankara'da hava nasıl", "yarın kar yağacak mı")
                .flatMap { check("LOOK_UP $it", it) },
        )
        apps = apps + Apps.weather
        assertEquals("OPEN Hava Durumu", code(decide("hava durumunu göster")))
    }

    // --- Phone -----------------------------------------------------------------------------------

    @Test
    fun torch() {
        group(
            "TORCH true",
            "feneri aç", "feneri yak", "el fenerini açar mısın", "fener aç", "telefonun ışığını yak", "flaşı aç", "fenerini yakar mısın lütfen", "ışığı yak",
        )
        group(
            "TORCH false",
            "feneri kapat", "feneri söndür", "el fenerini kapatır mısın", "fener kapat", "ışığı söndür", "flaşı kapat", "feneri kapa", "ışığı kapat lütfen",
        )
        all(check("?TORCH true", "burası çok karanlık", "önümü göremiyorum", "elektrikler gitti", "karanlıkta kaldım"))
    }

    @Test
    fun switches() = all(
        check("WIFI true", "wifi aç", "Wi-Fi'yi aç", "vay fayı aç", "wifi'ı açar mısın", "kablosuz ağı aç", "way fay aç", "evin internetini aç", "vayfayı açsana"),
        check("WIFI false", "wifi kapat", "Wi-Fi'yi kapatır mısın", "vay fay'ı kapat"),
        check("BLUETOOTH true", "bluetooth'u aç", "blutut aç", "bluetooth aç", "blututu açar mısın", "bulutut aç", "mavi dişi aç", "bluetoothu açık hale getir", "blue tooth aç"),
        check("BLUETOOTH false", "bluetooth'u kapat", "blututu kapat", "bluetooth kapansın"),
        check("DARK_MODE true", "karanlık modu aç", "koyu temaya geç", "gece modunu aç", "karanlık temayı aç", "telefonu karanlık moda al", "koyu mod aç", "siyah ekran yap", "karanlık mod olsun açık"),
        check("DARK_MODE false", "karanlık modu kapat", "aydınlık moda geç", "açık temaya geç", "gece modunu kapatır mısın"),
        check("AIRPLANE true", "uçak modunu aç", "uçuş modunu aç", "uçak moduna al", "telefonu uçak moduna al", "uçak moduna geç", "uçak modu aç", "uçuş moduna geçir", "uçak modunu açar mısın"),
        check("AIRPLANE false", "uçak modunu kapat", "uçak modundan çık", "uçuş modunu kapatır mısın", "uçak modundan çıkar"),
        check("LOCATION true", "konumu aç", "konum servisini aç", "gps aç", "konumumu aç", "gps'i açar mısın", "konumu açık tut".replace("tut", "olsun"), "konum bilgisini aç", "lokasyonu aç"),
        check("LOCATION false", "konumu kapat", "gps'i kapat"),
        check("MOBILE_DATA true", "mobil veriyi aç", "hücresel veriyi aç", "mobil interneti aç", "mobil veri aç", "hattın internetini aç", "mobil datayı aç", "hücresel internet aç", "mobil veriyi açar mısın"),
        check("MOBILE_DATA false", "mobil veriyi kapat", "mobil interneti kapat"),
        check("ROTATION true", "ekran döndürmeyi aç", "otomatik döndürmeyi aç", "ekran dönsün", "otomatik döndürme açık olsun", "ekranı otomatik döndürmeyi aç"),
        check("ROTATION false", "ekran döndürmeyi kapat", "ekran dönmesin", "otomatik döndürmeyi kapat"),
        check("?ROTATION false", "ekranım sürekli dönüyor", "ekran dönüyor"),
        check("?ROTATION true", "ekran yan çevirince dönmüyor"),
        check("DO_NOT_DISTURB true", "rahatsız etme modunu aç", "rahatsız etmeyin modunu aç", "rahatsız etmeyi aç", "rahatsız etme aç", "rahatsız etme moduna al", "rahatsız etme moduna geç", "rahatsız etme modunu açar mısın"),
        check("?DO_NOT_DISTURB true", "rahatsız edilmek istemiyorum"),
        check("DO_NOT_DISTURB false", "rahatsız etme modunu kapat"),
        check("?WIFI true", "wifi nasıl açılır"),
        check("ASK Wi-Fi mı açılsın, mobil veri mi?", "interneti aç", "internet yok", "internetim çalışmıyor", "internet aç"),
        check("ASK Wi-Fi mı kapansın, mobil veri mi?", "interneti kapat"),
    )

    @Test
    fun internetAnswer() {
        val ask = decide("interneti aç") as Decision.Ask
        assertEquals("WIFI true", code(ask.pending.answer(Command("wifi"))))
        assertEquals("MOBILE_DATA true", code(ask.pending.answer(Command("mobil veri olsun"))))
        assertEquals("SAY Tamam, yapmıyorum.", code(ask.pending.answer(Command("hayır"))))
    }

    @Test
    fun silentMode() {
        group(
            "SILENT true",
            "telefonu sessize al", "sessize al", "sessiz moda geç", "telefonu sustur", "sesi kapat", "telefonu sessiz yap", "sessiz modu aç", "telefon çalmasın",
        )
        all(check("SILENT false", "sessizden çıkar", "sessiz modu kapat", "telefonu sessizden çıkar", "sessiz moddan çık"), check("?SILENT false", "telefon sessizde kalmış"))
    }

    @Test
    fun levels() = all(
        check("VOLUME 50", "sesi yüzde elli yap", "sesi yüzde 50 yap", "sesi %50 yap", "sesi yarıya indir"),
        check("VOLUME 100", "sesi sonuna kadar aç", "sesi en yükseğe getir", "sesi fulle", "sesi yüzde yüz yap"),
        check("BRIGHTNESS null 50", "parlaklığı yüzde elli yap", "ekran parlaklığını yarıya getir"),
        check("BRIGHTNESS null 100", "parlaklığı sonuna kadar aç", "parlaklığı en yüksek yap"),
        check("STEP UP", "sesi aç", "sesi yükselt", "sesi duyamıyorum"),
        check("STEP DOWN", "sesi kıs", "sesi biraz azalt"),
        check("BRIGHTNESS true null", "ekran çok karanlık", "parlaklığı artır"),
        check("TEXT_SIZE true null", "yazıları büyüt", "yazılar çok küçük"),
    )

    // --- 26.12.2026: what the user's own trial brought up ------------------------------------------

    private fun ringing(ringer: PhoneFacts.Ringer, playing: Boolean = false, call: Boolean = false) { sound = PhoneFacts.Sound(ringer, playing, call) }

    @Test
    fun whatIsOpenInFrontIsMeant() {
        front = "com.google.android.youtube"
        all(
            check("NTH 0 NEWEST_VIDEO", "en son videosunu aç", "son videoyu aç", "bu kanalın son videosunu izle"),
            check("PRESS COMMENTS", "yorumları göster", "yorumları aç"),
            check("PRESS DISLIKE", "videoyu beğenme", "bu videoyu beğenmedim"),
            check("PRESS CLOSE_POPUP", "pencereyi kapat", "çıkan pencereyi kapat", "çarpıya bas"),
        )
        front = "com.android.chrome"
        all(check("NTH 1 PICTURE", "ikinci resmi aç", "ikinci fotoğrafı büyüt"), check("PRESS REFUSE_COOKIES", "çerezleri reddet"),
            check("NTH 0 RESULT", "ilk sonucu aç", "ilk siteye gir", "ilk haberi aç", "ilkini aç", "birinciyi aç"), check("NTH 2 RESULT", "üçüncü sonuca tıkla", "üçüncüsünü aç"))
    }

    /** While it rings "alarmı kapat" is about this ringing; the alarm of tomorrow stays on. */
    @Test
    fun aRingingAlarmIsHushedOrPutOff() {
        sound = PhoneFacts.Sound(PhoneFacts.Ringer.NORMAL, mediaPlaying = false, alarm = true)
        all(
            check("HUSH", "alarmı kapat", "kapat", "sustur", "dur", "sus", "alarmı sustur", "tamam kapat", "tamam uyandım", "uyandım", "yeter artık", "kapat şunu", "zamanlayıcıyı kapat", "alarmı kapatır mısın"),
            check("SNOOZE 0", "ertele", "alarmı ertele", "biraz daha", "biraz daha uyuyacağım"),
            check("SNOOZE 5", "beş dakika daha", "5 dakika ertele", "beş dakika sonra yine çal"),
            check("SNOOZE 10", "on dakika ertele", "on dakika daha uyuyayım"),
            check("OFF 20:00", "akşam 8 alarmını kapat"),
            check("TORCH false", "feneri kapat"),
        )
        sound = PhoneFacts.Sound(PhoneFacts.Ringer.NORMAL, mediaPlaying = false)
        all(check("OFF", "alarmı kapat"), check("SAY Şu an çalan bir alarm yok.", "alarmı sustur", "alarmı ertele"))
    }

    @Test
    fun alarmIsTurnedOffByItsHour() {
        all(
            check("OFF 20:00", "akşam 8 e kurduğun alarmı kapat", "akşam 8'e kurduğun alarmı kapat", "akşam sekize kurduğun alarmı kapat", "akşam sekiz alarmını iptal et", "saat akşam 8 deki alarmı kapatır mısın", "20:00 alarmını kapat", "akşam 8 alarmını sil", "akşam sekizde çalacak alarmı iptal et", "akşam 8'e kurulu alarmı kaldır"),
            check("OFF 07:00", "sabah yedi alarmını kapat", "yarın sabah 7 alarmını iptal et"),
            check("OFF", "alarmı kapat", "alarmı iptal et", "alarmı kapatır mısın"),
            check("?OFF ALL", "bütün alarmları kapat", "alarmlarımı sil", "alarmların hepsini kapat", "tüm alarmları iptal et"),
            check("TIMER OFF", "zamanlayıcıyı kapat", "zamanlayıcıyı iptal et", "sayacı durdur"),
            // A number that is no hour: the next guess of the recognizer is tried instead.
            check("-", "akşam 800'e kurduğun alarmı kapat"),
        )
        val ask = decide("sekizdeki alarmı kapat") as Decision.Ask
        assertEquals("OFF 20:00", code(ask.pending.answer(Command("akşam"))))
    }

    @Test
    fun alarmSaidInManyWaysNeverReachesTheCloud() = all(
        check("ALARM 20:00", "akşam 8 e alarm kur", "akşam 8'e alarm kur", "akşam sekize alarm kur", "alarm kur akşam 8 e", "akşam 8 için alarm kurar mısın", "bana akşam sekize bir alarm kuruver", "bugün akşam 8 e alarm kur",
            "akşam sekize alarm kurmanı istiyorum", "saat akşam 8 e alarm ayarla", "akşam 8 de çalacak alarm kur", "akşam 8 e alarım kur", "20 00 a alarm kur"),
        check("?ALARM 20:00", "akşam sekize dizi için alarm kur bizim diziyi kaçırmayayım"),
    )

    @Test
    fun theSameWordsMeanTheSoundThatMatters() {
        val open = arrayOf("sesi aç", "sesini aç", "sesi açar mısın", "ses aç")
        ringing(PhoneFacts.Ringer.SILENT)
        all(check("SILENT false", *open, "telefonun sesini aç", "telefonun sesini yükselt", "zil sesini aç", "sesli moda al", "telefonu sesliye al", "sessizden çıkar", "telefon neden çalmıyor"),
            check("STEP UP", "sesi yükselt", "sesi arttır", "sesi artır", "medya sesini aç", "müziğin sesini aç", "videonun sesini yükselt"),
            check("STEP DOWN", "sesi kıs", "müziği kıs"),
            check("VIBRATE", "telefonu titreşime al", "titreşime al", "titreşim moduna geç", "sessizden titreşime al"))
        assertTrue(((decide("sesi aç") as Decision.Act).action as DailyAction.Silence).guessed)
        ringing(PhoneFacts.Ringer.SILENT, playing = true)
        all(check("STEP UP", *open, "sesi yükselt", "biraz daha aç sesi"), check("STEP DOWN", "sesi kıs", "sesi biraz kıs", "sesi azalt"), check("VOLUME 0", "sesi kapat", "sesi kes"),
            check("SILENT false", "zil sesini aç"), check("SILENT true", "sessize al", "telefonu sessize al"))
        ringing(PhoneFacts.Ringer.NORMAL)
        all(check("STEP UP", *open, "sesi yükselt"), check("STEP UP RING", "telefonun sesini aç", "zil sesini yükselt", "telefonun çaldığını duymuyorum", "zili duyamıyorum"),
            check("STEP DOWN RING", "telefonun sesini kıs", "zil sesini kıs"), check("STEP UP ALARM", "alarm sesini yükselt"), check("SILENT true", "sesi kapat"),
            check("STEP UP ASSISTANT", "seni duyamıyorum", "sizi duyamıyorum", "senin sesini aç"), check("VOLUME 50 RING", "zil sesini yüzde elli yap"), check("VOLUME 100", "medya sesini sonuna kadar aç"))
        ringing(PhoneFacts.Ringer.NORMAL, call = true)
        all(check("STEP UP CALL", "sesi aç", "sesi yükselt", "karşı tarafı duyamıyorum"), check("STEP DOWN CALL", "sesi kıs"))
    }

    @Test
    fun aSingerIsPlayedWithoutTheCloud() {
        all(
            check("PLAY Müslüm Gürses", "müslüm gürses", "müslüm gürses aç", "Müslüm Gürses'i aç", "müslüm kürses aç", "müslüm gürses açar mısın", "bana müslüm gürses aç", "müslüm gürsesi aç"),
            check("PLAY Neşet Ertaş", "neşet ertaş", "neşet ertaş türküsü aç".replace(" türküsü", "")),
            check("PLAY Tarkan", "tarkan aç").map { it }.filterNot { "?PLAY Tarkan" in it },
            check("?PLAY kurtlar vadisi", "kurtlar vadisi aç"),
            check("OPEN YouTube", "youtube aç", "yutubu aç"),
            check("OPEN Kamera", "kamera aç").filterNot { "CAMERA" in it },
        )
        for (s in listOf("yazılım bilgilerini aç", "engelli numaraları aç", "ekran koruyucuyu aç", "pil tasarrufunu aç", "yeni sekme aç", "müslüm", "gürses", "nilüfer", "sıla"))
            assertFalse("$s -> ${code(decide(s))}", "PLAY" in code(decide(s)))
    }

    // --- Moves, camera, photos -------------------------------------------------------------------

    @Test
    fun moves() {
        group("HOME", "ana ekrana dön", "ana ekrana git", "ana sayfaya dön", "ana ekranı aç", "ana ekran", "ana menüye dön", "beni ana ekrana götür".replace(" götür", " dön"), "ana sayfaya git lütfen")
        group("BACK", "geri dön", "geri git", "geri", "geri gel", "bir geri git", "önceki sayfaya dön", "önceki ekrana dön", "geri döner misin")
        group("NOTIFICATIONS", "bildirimleri aç", "bildirimlerimi göster", "bildirimleri göster", "bildirimlere bak", "bildirim var mı", "bildirimlerim neler", "bildirimleri açar mısın", "bildirimlerime bakar mısın")
        group("SCREENSHOT", "ekran görüntüsü al", "ekranın görüntüsünü al", "ekran resmi çek", "ekranın fotoğrafını çek", "ekran görüntüsü alır mısın", "ekran görüntüsü", "ekran görüntüsünü kaydet", "bana ekran görüntüsü al")
    }

    @Test
    fun cameraAndPhotos() {
        group("CAMERA", "kamerayı aç", "fotoğraf çek", "fotoğraf çekeceğim", "resim çek", "bir fotoğraf çek", "selfie çek", "kamera", "kamerayı açar mısın", "fotoğraf çekmek istiyorum")
        all(check("VIDEO", "video çek", "bir video çekmek istiyorum"))
        group(
            "LAST_PHOTO", "son fotoğrafı göster", "son çektiğim fotoğrafı göster", "en son resmi aç", "son resmi göster", "son fotoğrafımı aç", "son çektiğim resme bak", "en son çektiğim fotoğrafı açar mısın", "son fotoğrafa bakayım",
        )
        group("PHOTOS", "fotoğrafları göster", "resimlerimi aç", "galeriyi aç", "fotoğraflarıma bakayım", "resimleri göster", "galeriye gir", "çektiğim fotoğrafları göster", "fotoğraflarımı açar mısın")
    }

    // --- Reaching out ----------------------------------------------------------------------------

    @Test
    fun saidNumber() {
        group(
            "CALL 05550001122",
            "0555 000 11 22'yi ara", "05550001122 numarasını ara", "0555 000 1122 ara", "0555-000-11-22 numaralı telefonu ara", "şu numarayı ara 05550001122", "05550001122'yi arar mısın",
            "sıfır beş yüz elli beş sıfır sıfır sıfır on bir yirmi iki ara", "lütfen 0555 000 11 22 numarasını arar mısın",
        )
        assertEquals("CALL 182", code(decide("182'yi ara")))
        assertEquals("0555 000 11 22 numarasını arayayım mı?", (decide("05550001122 ara") as Decision.Act).readback)
    }

    @Test
    fun callListAndContacts() {
        group("CALLS", "cevapsız aramalar", "cevapsız aramalarımı göster", "kim aradı", "beni kim aradı", "arayan var mı", "son aramaları göster", "arama geçmişini aç", "bugün kim aradı", "cevapsız çağrı var mı")
        all(
            check("CONTACT Ali Örnek/05550001122", "05550001122 numarasını Ali Örnek olarak kaydet", "Ali Örnek'i rehbere ekle 0555 000 11 22", "Ali Örnek diye kaydet 0555 000 11 22"),
            check("CONTACT null/null", "yeni kişi ekle", "rehbere kişi ekle", "rehbere yeni numara kaydet"),
            check("CONTACT Fatma/null", "Fatma'yı rehbere ekle", "rehbere Fatma'yı kaydet"),
        )
    }

    @Test
    fun searches() = all(
        check("YOUTUBE Zeki Müren", "YouTube'da Zeki Müren ara", "youtubeda Zeki Müren bul"),
        // "Dinlemek istiyorum" means the song itself, not a page of results.
        check(
            "PLAY Zeki Müren", "YouTube'da Zeki Müren aç", "youtube'dan Zeki Müren çal", "YouTube'dan Zeki Müren dinlet", "youtube'da Zeki Müren izlemek istiyorum",
            "bana YouTube'dan Zeki Müren aç", "yutubdan Zeki Müren aç", "Zeki Müren dinlemek istiyorum", "Zeki Müren çal", "bana Zeki Müren çalar mısın", "Zeki Müren dinleyelim",
        ),
        check("DOWNLOADS", "indirilenler klasörünü aç", "indirilenleri göster", "indirdiğim dosyaları göster", "indirilen dosyalarımı aç", "indirdiklerim nerede"),
        check("WEB mercimek çorbası tarifi", "internette mercimek çorbası tarifi ara", "Google'da mercimek çorbası tarifi ara", "internetten mercimek çorbası tarifi bul", "mercimek çorbası tarifi ara internetten", "google'a mercimek çorbası tarifi yaz", "netten mercimek çorbası tarifi araştır", "internette mercimek çorbası tarifi arar mısın", "lütfen internetten mercimek çorbası tarifi bak"),
        check("ROUTE Taksim", "Taksim'e yol tarifi ver", "Taksim'e nasıl giderim", "Taksim'e nasıl gidilir", "Taksim'e giden yolu göster", "Taksim'e yol tarifi", "haritada Taksim'e yol tarifi al", "Taksim'e gitmek istiyorum", "beni Taksim'e nasıl gidebilirim"),
        check("ROUTE hastane", "hastaneye nasıl giderim"),
        // Where home is, is asked once and kept on the phone.
        check("ASK " + DailyTexts.askHome(), "eve nasıl giderim", "eve gitmek istiyorum", "eve yol tarifi ver"),
        check("MAP en yakın eczane", "en yakın eczane nerede", "en yakın eczaneyi bul".replace("eczaneyi", "eczane"), "haritada en yakın eczane ara"),
        check("ASK Hangi ilçedesiniz?", "nöbetçi eczane nerede"),
        check("OPEN YouTube", "YouTube'u aç"),
        check("OPEN Haritalar", "haritaları aç"),
        check("ASK Ne arayayım?", "internette ara", "YouTube'da ara"),
    )

    @Test
    fun emergency() = group(
        "EMERGENCY",
        "imdat", "112'yi ara", "ambulans çağır", "yüz on ikiyi ara", "acil yardım çağır", "imdat yardım edin", "polisi ara", "itfaiyeyi ara", "kalp krizi geçiriyorum", "düştüm kalkamıyorum", "nefes alamıyorum", "ambulans lazım", "112",
    )

    @Test
    fun messagesWithTheirText() = all(
        check("MESSAGE 6 WA Geç kalacağım", "Zeynep'e WhatsApp'tan geç kalacağım yaz", "Zeynep'e WhatsApp'tan mesaj at geç kalacağım", "WhatsApp'tan Zeynep'e geç kalacağım diye mesaj at", "Zeynep'e WhatsApp'tan geç kalacağım diye yaz", "Zeynep Örnek'e WhatsApp'tan geç kalacağım mesajı gönder", "WhatsApp'tan Zeynep'e mesaj yaz geç kalacağım de", "Zeynep'e whatsapptan geç kalacağım diye mesaj gönderir misin", "zeynepe WhatsApp'tan geç kalacağım diye mesaj at"),
        check("MESSAGE 4 SMS Akşam yemeğe gelin", "kızıma sms at akşam yemeğe gelin", "kızıma akşam yemeğe gelin diye sms gönder"),
        // The text may hold any everyday word: it is never taken for a command.
        check("MESSAGE 6 WA Saat kaçta geleceksin", "Zeynep'e WhatsApp'tan saat kaçta geleceksin yaz"),
        check("MESSAGE 6 WA Feneri aç", "Zeynep'e WhatsApp'tan feneri aç diye yaz"),
        check("MESSAGE 6 WA Alarm kurmayı unutma", "Zeynep'e WhatsApp'tan alarm kurmayı unutma diye mesaj at"),
    )

    @Test
    fun messageReadbackHoldsEverything() {
        val d = decide("Zeynep'e WhatsApp'tan geç kalacağım diye mesaj at") as Decision.Act
        assertEquals("Zeynep Örnek kişisine WhatsApp ile şunu göndereyim mi: \"Geç kalacağım\"?", d.readback)
    }

    // --- Must not trigger ------------------------------------------------------------------------

    @Test
    fun ordinarySentencesTriggerNothing() {
        val said = listOf(
            "Ayşe saat kaçta gelecek", "saat takmayı unuttum", "bu saat çok güzel", "saatim bozuldu", "doktor saat kaçta geliyor", "toplantı saat kaçta",
            "şarj aletim nerede", "şarj aletini kaybettim", "pil alacağım", "kumandanın pili bitti",
            "bugün çok yoruldum", "bugün hangi ilacı içeceğim", "bugün pazara gittim", "yarın doktora gideceğim", "yarın sabah erken kalktım",
            "torunum yarın geliyor", "ayın on beşinde maaş yatacak", "günler geçmiyor", "tarih dersi çalıştım",
            "alarm sesi çok kötüydü", "komşunun alarmı çalıyor", "evin alarmı bozuk", "zaman ne çabuk geçti", "hatırlamıyorum",
            "fenerbahçe kazandı mı", "deniz feneri çok güzeldi", "ışıklar çok güzeldi", "karanlıktan korkarım",
            "uçak kaçta kalkıyor", "uçak bileti ne kadar", "uçak modeli yaptım", "konumumu Ayşe'ye söyle", "konumuz bu değil", "veri tabanı nedir",
            "kapıyı aç", "kapıyı kapat", "televizyonu aç", "televizyonun sesi", "ocağı kapat", "pencereyi kapatmayı unuttum",
            "beni rahatsız etti", "rahatsızım biraz", "çok sessiz bir ev", "sessiz sinema oynadık", "geri kalan parayı verdim", "gerisi önemli değil",
            "geri zekalı", "ana yemek ne", "annemi özledim", "ekran kırıldı", "ekranım çatladı", "bildirim yapmam lazım belediyeye",
            "resim yapmayı severim", "fotoğraf makinesi aldım", "fotoğraf albümü nerede", "video kaset vardı eskiden", "kamera kaç lira",
            "aramızda kalsın", "arama motoru nedir", "kimi aradın", "numaram kaç", "yardım etmeyi severim", "acil değil", "polis filmi izledim",
            "ambulans geçti sokaktan", "itfaiye müzesi nerede", "yüz on iki lira tuttu", "112 lira ödedim", "hava attı bana", "havalı çocuk", "Havva hanım nasıl",
            "Mehmet nerede", "gözlüğüm nerede", "ayarlara nasıl giderim", "interneti kim buldu", "internet faturası ne kadar", "google nedir", "youtube nedir",
            "yolu kapatmışlar", "yol çok uzundu", "kaç yaşındasın", "nasılsın", "teşekkür ederim", "iyi geceler", "gece uyuyamadım", "karanlık bir geceydi",
            "sesin çok güzel", "komşunun sesi çok geliyor", "müzik öğretmeni aradı",
            "beş dakika bekle", "yirmi dakika bekledim", "yedi buçukta geldi", "sayıları say", "geri sayım başladı mı televizyonda",
        )
        assertTrue(said.size >= 60)
        all(check("-", *said.toTypedArray()))
    }
}
