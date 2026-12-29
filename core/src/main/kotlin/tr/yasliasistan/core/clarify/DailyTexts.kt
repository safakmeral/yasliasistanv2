package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.MediaKey
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PersonDeed
import tr.yasliasistan.core.decision.PhonePage
import tr.yasliasistan.core.decision.PhoneThing
import tr.yasliasistan.core.decision.ScreenDeed
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.Restorable
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.StoreDeed
import tr.yasliasistan.core.decision.SystemScreen
import tr.yasliasistan.core.decision.VolumeChange
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Turkish sentences of the everyday jobs (B2; NFG-05: short, one question). They live here and not
 * in strings.xml because most are built from times, numbers and days, which the unit tests check
 * word by word (docs/SAPMALAR.md, final plan). Names are placed so that they need no case ending.
 */
object DailyTexts {
    fun ringer(r: PhoneFacts.Ringer) = when (r) {
        PhoneFacts.Ringer.NORMAL -> "Telefonunuzun sesi açık, sessizde değil."
        PhoneFacts.Ringer.VIBRATE -> "Telefonunuz titreşimde, çalmaz ama titrer."
        PhoneFacts.Ringer.SILENT -> "Telefonunuz sessizde."
    }

    fun switchState(t: PhoneToggle, on: Boolean) = "${cap(plain(t))} ${if (on) "açık" else "kapalı"}."

    private val days = listOf("pazartesi", "salı", "çarşamba", "perşembe", "cuma", "cumartesi", "pazar")
    private val months = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

    fun part(hour: Int): String = when (hour) {
        in 5..11 -> "sabah"
        in 12..13 -> "öğlen"
        in 14..16 -> "öğleden sonra"
        in 17..21 -> "akşam"
        else -> "gece"
    }

    /** "sabah 07:30", "akşam 7 buçuk" would differ between voices; the clock form is read right by all. */
    fun time(hour: Int, minute: Int): String {
        val h = if (hour % 12 == 0) 12 else hour % 12
        return part(hour) + " " + if (minute == 0) "$h" else "%d:%02d".format(h, minute)
    }

    fun repeat(weekdays: Set<Int>): String = when (weekdays) {
        (1..7).toSet() -> "her gün"
        (1..5).toSet() -> "hafta içi her gün"
        setOf(6, 7) -> "hafta sonu"
        else -> "her " + weekdays.sorted().joinToString(" ve ") { days[it - 1] }
    }

    fun length(seconds: Int): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return listOfNotNull("$h saat".takeIf { h > 0 }, "$m dakika".takeIf { m > 0 }, "$s saniye".takeIf { s > 0 }).joinToString(" ")
    }

    // --- Alarm -----------------------------------------------------------------------------------

    fun alarm(a: DailyAction.SetAlarm): String = when {
        a.weekdays.isNotEmpty() -> "Alarmı ${repeat(a.weekdays)} ${time(a.hour, a.minute)} için kuruyorum."
        a.label != null -> "${cap(time(a.hour, a.minute))} için hatırlatma kuruyorum: ${a.label}."
        else -> "Alarmı ${time(a.hour, a.minute)} için kuruyorum."
    }

    fun confirmAlarm(a: DailyAction.SetAlarm): String = when {
        a.weekdays.isNotEmpty() -> "${cap(repeat(a.weekdays))} ${time(a.hour, a.minute)} için alarm kurayım mı?"
        else -> "${cap(time(a.hour, a.minute))} için alarm kurayım mı?"
    }

    fun alarmDone(a: DailyAction.SetAlarm): String =
        (if (a.weekdays.isNotEmpty()) cap(repeat(a.weekdays)) + " " + time(a.hour, a.minute) else cap(time(a.hour, a.minute))) + " için kuruldu."

    /** The clock app knows no date: a day later than the next ring can only repeat weekly. */
    fun confirmWeekly(a: DailyAction.SetAlarm): String =
        "Saat uygulaması ileri bir gün için tek alarm kuramıyor. ${cap(repeat(a.weekdays))} ${time(a.hour, a.minute)} çalan alarm kurayım mı?"

    fun askWhen() = "Saat kaç için kurayım?"
    fun askPart(hour: Int, minute: Int): String {
        val (a, b) = TurkishTime.choices(hour)
        return "Saat ${if (minute == 0) "$hour" else "%d:%02d".format(hour, minute)}. ${cap(partName(a))} mı, ${partName(b)} mı?"
            .replace("Gece mı", "Gece mi").replace("öğlen mı", "öğlen mi")
    }

    private fun partName(p: DayPart) = when (p) {
        DayPart.MORNING -> "sabah"
        DayPart.NOON -> "öğlen"
        DayPart.AFTERNOON -> "öğleden sonra"
        DayPart.EVENING -> "akşam"
        DayPart.NIGHT -> "gece"
    }

    fun notUnderstoodTime() = "Saati anlayamadım. \"Yarın sabah yedide alarm kur\" gibi söyleyebilirsiniz."
    fun showAlarms() = "Alarmlarınızı açıyorum."
    fun cancelAlarm(a: DailyAction.CancelAlarm) = when {
        a.all -> "Bütün alarmları kapatıyorum."
        a.hour == null -> "Alarmı kapatıyorum."
        else -> "${cap(time(a.hour, a.minute))} alarmını kapatıyorum."
    }

    fun confirmCancelAlarm(a: DailyAction.CancelAlarm) = cancelAlarm(a).removeSuffix("kapatıyorum.") + "kapatayım mı?"
    fun alarmOff(a: DailyAction.CancelAlarm, already: Boolean): String = when {
        a.all -> if (already) "Açık alarmınız yok." else "Bütün alarmları kapattım."
        a.hour == null -> "Alarmı kapattım."
        already -> "${cap(time(a.hour, a.minute))} alarmı zaten kapalı."
        else -> "${cap(time(a.hour, a.minute))} alarmını kapattım."
    }

    fun noSuchAlarm(a: DailyAction.CancelAlarm) = "${cap(time(a.hour ?: 0, a.minute))} için kurulu bir alarm bulamadım."
    fun cancelTimer() = "Zamanlayıcıyı kapatıyorum."
    fun confirmCancelTimer() = "Zamanlayıcıyı kapatayım mı?"
    fun moving(m: DailyAction.MoveAlarm) = "Alarmı ${time(m.to.hour, m.to.minute)} için değiştiriyorum."
    fun confirmMoving(m: DailyAction.MoveAlarm) = "Alarmı ${time(m.to.hour, m.to.minute)} için değiştireyim mi?"
    fun moved(m: DailyAction.MoveAlarm, oldIsOff: Boolean) =
        "Alarm artık ${time(m.to.hour, m.to.minute)} için kurulu." + if (oldIsOff) "" else " Eski alarmı kapatamadım, o da çalabilir."

    fun extending(e: DailyAction.ExtendTimer) = "Süreyi ${length(kotlin.math.abs(e.by))} ${if (e.by > 0) "uzatıyorum" else "kısaltıyorum"}."
    fun confirmExtending(e: DailyAction.ExtendTimer) = "Süreyi ${length(kotlin.math.abs(e.by))} ${if (e.by > 0) "uzatayım mı" else "kısaltayım mı"}?"
    fun extended(e: DailyAction.ExtendTimer, left: Int) =
        "${cap(length(kotlin.math.abs(e.by)))} ${if (e.by > 0) "ekledim" else "kısalttım"}. ${cap(length(if (left >= 120) (left + 30) / 60 * 60 else left))} kaldı."

    fun askComment() = "Yoruma ne yazayım?"
    fun commenting() = "Yorumu yazıyorum."
    fun confirmComment(c: DailyAction.WriteComment) = "Şu yorumu yazıp göndereyim mi: \"${c.text}\"?"
    fun commented() = "Yorumunuzu gönderdim."
    fun commentsClosed() = "Burada yorumlar kapalı, yazamıyorum."
    fun noCommentBox() = "Yorum kutusunu bulamadım. Önce yorum yazmak istediğiniz videoyu açın. Hesabınız açık değilse de yorum yazılamıyor."
    fun whichVideo() = "Hangi videoya yazacağımı bilemedim. Önce videoyu açın, sonra yorumunuzu söyleyin."
    fun commentLeft() = "Yorumunuz yazılı duruyor ama gönder düğmesinden emin olamadım. Yazının sağındaki düğmeye siz dokunun."

    fun scrolling(s: DailyAction.ScrollPage) = if (s.toEnd) (if (s.down) "Sayfanın sonuna iniyorum." else "Sayfanın başına çıkıyorum.") else if (s.down) "Aşağı iniyorum." else "Yukarı çıkıyorum."
    fun confirmScrolling(s: DailyAction.ScrollPage) = if (s.down) "Sayfayı aşağı kaydırayım mı?" else "Sayfayı yukarı kaydırayım mı?"

    fun timer(t: DailyAction.StartTimer) = if (t.label == null) "${cap(length(t.seconds))} sayıyorum." else "${cap(length(t.seconds))} sonra hatırlatacağım: ${t.label}."
    fun confirmTimer(t: DailyAction.StartTimer) = "${cap(length(t.seconds))} için zamanlayıcı kurayım mı?"
    fun timerDone(t: DailyAction.StartTimer) = if (t.label == null) "${cap(length(t.seconds))} başladı." else "${cap(length(t.seconds))} sonra çalacak."
    fun askTimer() = "Kaç dakika sayayım?"

    // --- Information -----------------------------------------------------------------------------

    fun clock(now: LocalTime) = "Saat ${part(now.hour)} %d:%02d.".format(if (now.hour % 12 == 0) 12 else now.hour % 12, now.minute)

    fun date(d: LocalDate, prefix: String = "Bugün") = "$prefix ${d.dayOfMonth} ${months[d.monthValue - 1]} ${d.year}, ${days[d.dayOfWeek.value - 1]}."

    fun battery(percent: Int, charging: Boolean): String = when {
        charging && percent >= 100 -> "Telefonunuz tam dolu."
        charging -> "Şarj yüzde $percent. Telefon şu an şarj oluyor."
        percent <= 20 -> "Şarj yüzde $percent. Azalmış, şarja takmanız iyi olur."
        else -> "Şarj yüzde $percent."
    }

    /** "Şarj oluyor mu?" */
    fun charging(percent: Int, charging: Boolean): String =
        if (charging) "Evet, telefon şarj oluyor. Yüzde $percent." else "Hayır, şu an şarj olmuyor. Yüzde $percent. Takılıysa kabloyu ve prizi kontrol edin."

    fun abilities() = "Birini ararım, mesaj ve fotoğraf gönderirim. Alarm kurar, ilacınızı hatırlatırım. Şarkı ve video açar, uygulama indiririm. Sorularınızı yanıtlarım. " +
        "Sesi, ekranı, yazıları ve internet ayarlarını değiştiririm. Bilmediğim bir işi de söyleyin, yolunu bulmaya çalışırım. Hangisini yapayım?"

    fun getWell() = "Geçmiş olsun. İsterseniz bir yakınınızı ya da doktorunuzu arayayım. Kimi arayacağımı söylemeniz yeter."

    fun whoAmI() = "Adım Levi. Telefonda size yardım ederim. Bana “Liva” diye seslenin."

    fun batteryUnknown() = "Şarj durumunu şu an okuyamadım."

    // --- Phone -----------------------------------------------------------------------------------

    fun torch(on: Boolean) = if (on) "Feneri yakıyorum." else "Feneri söndürüyorum."
    fun confirmTorch(on: Boolean) = if (on) "Feneri yakayım mı?" else "Feneri söndüreyim mi?"
    fun silence(s: DailyAction.Silence) = when {
        s.on && s.vibrate -> "Telefonu titreşime alıyorum."
        s.on -> "Telefonu sessize alıyorum."
        else -> "Telefonun zil sesini açıyorum."
    }

    fun confirmSilence(s: DailyAction.Silence) = when {
        s.on && s.vibrate -> "Telefonu titreşime alayım mı?"
        s.on -> "Telefonu sessize alayım mı?"
        else -> "Telefonun zil sesini açayım mı?"
    }

    /** What was really reached, read back from the phone after the change. */
    fun silenced(s: DailyAction.Silence, already: Boolean): String = when {
        s.on && s.vibrate -> if (already) "Telefon zaten titreşimde." else "Telefon titreşimde."
        s.on -> if (already) "Telefon zaten sessizde." else "Telefon sessizde."
        already -> "Telefonun zil sesi zaten açık."
        else -> "Telefonun zil sesi açık." + if (s.guessed) " Müzik ya da videoyu yükseltmek için “medya sesini aç” deyin." else ""
    }

    /** Added to what was done, when the bell or the song had to be made louder to be heard. */
    const val MADE_LOUDER = " Çok kısıktı, yükselttim."
    const val STAYS_QUIET = " Ama ses çok kısık kaldı."
    const val DO_NOT_DISTURB_ON = " Ama rahatsız etme modu açık; o kapanana kadar çalmaz."
    const val ALARM_IS_MUTE = " Ama telefonun alarm sesi kapalı, çalınca duyulmaz."

    /** Object form: "Zil sesini". */
    fun soundObject(t: SoundTarget) = when (t) {
        SoundTarget.MEDIA -> "Medya sesini"
        SoundTarget.RING -> "Zil sesini"
        SoundTarget.NOTIFICATION -> "Bildirim sesini"
        SoundTarget.ALARM -> "Alarm sesini"
        SoundTarget.CALL -> "Görüşme sesini"
        SoundTarget.ASSISTANT -> "Kendi sesimi"
    }

    private fun soundName(t: SoundTarget) = when (t) {
        SoundTarget.MEDIA -> "Medya sesi"
        SoundTarget.RING -> "Zil sesi"
        SoundTarget.NOTIFICATION -> "Bildirim sesi"
        SoundTarget.ALARM -> "Alarm sesi"
        SoundTarget.CALL -> "Görüşme sesi"
        SoundTarget.ASSISTANT -> "Benim sesim"
    }

    fun soundStep(a: Action.AdjustVolume) = when (a.change) {
        VolumeChange.UP -> soundObject(a.target) + " yükseltiyorum."
        VolumeChange.DOWN -> soundObject(a.target) + " kısıyorum."
        VolumeChange.SHOW -> "Ses ayarını gösteriyorum."
    }

    fun confirmSoundStep(a: Action.AdjustVolume) = when (a.change) {
        VolumeChange.UP -> soundObject(a.target) + " yükselteyim mi?"
        VolumeChange.DOWN -> soundObject(a.target) + " kısayım mı?"
        VolumeChange.SHOW -> "Ses ayarını göstereyim mi?"
    }

    fun volume(percent: Int, target: SoundTarget) = when (percent) {
        100 -> soundObject(target) + " sonuna kadar açıyorum."
        0 -> soundObject(target) + " kapatıyorum."
        else -> soundObject(target) + " yüzde $percent yapıyorum."
    }

    fun confirmVolume(percent: Int, target: SoundTarget) = when (percent) {
        0 -> soundObject(target) + " kapatayım mı?"
        else -> soundObject(target) + " yüzde $percent yapayım mı?"
    }

    /** Said from the levels read before and after, never from the wish: nothing changed is told as it is. */
    fun soundReached(target: SoundTarget, before: Int, after: Int, max: Int, wantedUp: Boolean?): String = when {
        after == 0 -> soundName(target) + if (before == 0) " zaten kapalı." else " kapandı."
        before == after && wantedUp == true && after >= max -> soundName(target) + " zaten en yüksekte."
        before == after && wantedUp == false -> soundName(target) + " daha fazla kısılmıyor."
        before == after && wantedUp == true -> soundObject(target) + " yükseltemedim. Telefonun yanındaki ses tuşunu deneyin."
        after >= max -> soundName(target) + " en yüksekte."
        else -> soundName(target) + " yüzde ${(after * 100f / max).roundToInt()}."
    }

    /** Accusative form for sentences: "Wi-Fi'yi açıyorum". */
    fun toggleObject(t: PhoneToggle) = when (t) {
        PhoneToggle.WIFI -> "Wi-Fi bağlantısını"
        PhoneToggle.BLUETOOTH -> "Bluetooth bağlantısını"
        PhoneToggle.DARK_MODE -> "Karanlık modu"
        PhoneToggle.AIRPLANE -> "Uçak modunu"
        PhoneToggle.LOCATION -> "Konumu"
        PhoneToggle.MOBILE_DATA -> "Mobil veriyi"
        PhoneToggle.ROTATION -> "Ekran döndürmeyi"
        PhoneToggle.DO_NOT_DISTURB -> "Rahatsız etme modunu"
    }

    fun switching(s: DailyAction.SetSwitch) = toggleObject(s.toggle) + if (s.on) " açıyorum." else " kapatıyorum."
    fun confirmSwitch(s: DailyAction.SetSwitch): String {
        val note = when {
            s.toggle == PhoneToggle.AIRPLANE && s.on -> "Uçak modunda arama ve internet çalışmaz. "
            s.toggle == PhoneToggle.MOBILE_DATA && !s.on -> "Dışarıda internet çalışmaz. "
            else -> ""
        }
        return note + toggleObject(s.toggle) + if (s.on) " açayım mı?" else " kapatayım mı?"
    }

    fun switched(s: DailyAction.SetSwitch, already: Boolean): String {
        val what = toggleObject(s.toggle)
        return if (already) cap(plain(s.toggle)) + if (s.on) " zaten açık." else " zaten kapalı."
        else what + if (s.on) " açtım." else " kapattım."
    }

    fun plain(t: PhoneToggle) = when (t) {
        PhoneToggle.WIFI -> "Wi-Fi"
        PhoneToggle.BLUETOOTH -> "Bluetooth"
        PhoneToggle.DARK_MODE -> "karanlık mod"
        PhoneToggle.AIRPLANE -> "uçak modu"
        PhoneToggle.LOCATION -> "konum"
        PhoneToggle.MOBILE_DATA -> "mobil veri"
        PhoneToggle.ROTATION -> "ekran döndürme"
        PhoneToggle.DO_NOT_DISTURB -> "rahatsız etme modu"
    }

    fun whichInternet(on: Boolean) = if (on) "Wi-Fi mı açılsın, mobil veri mi?" else "Wi-Fi mı kapansın, mobil veri mi?"

    fun move(m: PhoneMove) = when (m) {
        PhoneMove.HOME -> "Ana ekrana dönüyorum."
        PhoneMove.BACK -> "Geri dönüyorum."
        PhoneMove.NOTIFICATIONS -> "Bildirimlerinizi açıyorum."
        PhoneMove.SCREENSHOT -> "Ekran görüntüsü alıyorum."
        PhoneMove.RECENTS -> "Son uygulamalarınızı gösteriyorum."
        PhoneMove.CLOSE_APPS -> "Açık uygulamaları kapatıyorum."
        PhoneMove.PREVIOUS_APP -> "Önceki uygulamaya dönüyorum."
        PhoneMove.LOCK -> "Ekranı kilitliyorum."
        PhoneMove.POWER_MENU -> "Kapatma menüsünü açıyorum."
        PhoneMove.ANSWER -> "Telefonu açıyorum."
        PhoneMove.HANG_UP -> "Telefonu kapatıyorum."
        PhoneMove.QUICK_SETTINGS -> "Hızlı ayarları açıyorum."
        PhoneMove.CLEAR_NOTIFICATIONS -> "Bildirimleri temizliyorum."
    }

    fun confirmMove(m: PhoneMove) = when (m) {
        PhoneMove.HOME -> "Ana ekrana döneyim mi?"
        PhoneMove.BACK -> "Geri döneyim mi?"
        PhoneMove.NOTIFICATIONS -> "Bildirimlerinizi açayım mı?"
        PhoneMove.SCREENSHOT -> "Ekran görüntüsü alayım mı?"
        PhoneMove.RECENTS -> "Son uygulamalarınızı göstereyim mi?"
        PhoneMove.CLOSE_APPS -> "Açık uygulamaları kapatayım mı?"
        PhoneMove.PREVIOUS_APP -> "Önceki uygulamaya döneyim mi?"
        PhoneMove.LOCK -> "Ekranı kilitleyeyim mi?"
        PhoneMove.POWER_MENU -> "Kapatma menüsünü açayım mı?"
        PhoneMove.ANSWER -> "Telefonu açayım mı?"
        PhoneMove.HANG_UP -> "Telefonu kapatayım mı?"
        PhoneMove.QUICK_SETTINGS -> "Hızlı ayarları açayım mı?"
        PhoneMove.CLEAR_NOTIFICATIONS -> "Bildirimleri temizleyeyim mi?"
    }

    private fun thingName(x: PhoneThing) = when (x) {
        PhoneThing.RECORDER -> "ses kaydedici"
        PhoneThing.STOPWATCH -> "kronometre"
        PhoneThing.WORLD_CLOCK -> "dünya saati"
        PhoneThing.CONTACTS -> "rehberiniz"
        PhoneThing.MESSAGES -> "mesajlarınız"
        PhoneThing.MAIL -> "e-postalarınız"
        PhoneThing.FILES -> "dosyalarınız"
        PhoneThing.CALENDAR -> "takviminiz"
        PhoneThing.STORE_UPDATES -> "uygulama güncellemeleri"
        PhoneThing.TRAFFIC -> "trafik durumu"
        PhoneThing.MY_PLACE -> "bulunduğunuz yer"
        PhoneThing.QR -> "kamera"
        PhoneThing.SCREEN_RECORD -> "ekran kaydı"
    }

    fun openingThing(x: PhoneThing) = "${cap(thingName(x))} açılıyor."
    fun thingOpen(x: PhoneThing) = when (x) {
        PhoneThing.RECORDER -> "Ses kaydedici açık. Kaydı başlatmak için kırmızı düğmeye dokunun."
        PhoneThing.STOPWATCH -> "Kronometre açık. Başlat'a dokunun."
        PhoneThing.STORE_UPDATES -> "Uygulama güncellemeleri ekranda. Tümünü güncelle'ye dokunun."
        PhoneThing.TRAFFIC -> "Trafik haritada. Kırmızı yollar kalabalık, yeşiller açık."
        PhoneThing.MY_PLACE -> "Haritadaki mavi nokta sizsiniz."
        PhoneThing.QR -> "Kamera açık. Kareli kodu ekranın ortasına getirin, çıkan bağlantıya dokunun."
        PhoneThing.SCREEN_RECORD -> "Ekran kaydı hazır. Başlatmak için ekrandaki düğmeye dokunun."
        PhoneThing.MESSAGES -> "Mesajlarınız ekranda. En yenisi en üstte."
        PhoneThing.MAIL -> "E-postalarınız ekranda. En yenisi en üstte."
        else -> "${cap(thingName(x))} ekranda."
    }

    fun readingScreen() = "Ekranda yazanları okuyorum."
    fun lookingUp() = "Hemen bakıyorum."
    fun nothingRings() = "Şu an çalan bir alarm yok."
    fun ringing(a: DailyAction.Ringing) = if (a.snooze == null) "Alarmı susturuyorum." else "Alarmı erteliyorum."
    fun confirmRinging(a: DailyAction.Ringing) = if (a.snooze == null) "Çalan alarmı susturayım mı?" else "Çalan alarmı erteleyeyim mi?"
    fun ringingDone(a: DailyAction.Ringing) = when (a.snooze) {
        null -> "Alarmı susturdum."
        0 -> "Alarmı erteledim, birazdan yine çalacak."
        else -> "Alarmı erteledim."
    }

    fun askNewHome() = "Ev adresiniz nedir? Mahalle, sokak ve ilçeyi söyleyin. Yalnız bu telefonda saklarım."
    fun askHome() = "Ev adresinizi bilmiyorum. Mahalle, sokak ve ilçeyi söyler misiniz? Yalnız bu telefonda saklarım."
    fun noting(n: DailyAction.Note) = when (n.deed) {
        DailyAction.Note.Deed.ADD -> if (n.shopping) "Listeye yazıyorum." else "Not ediyorum."
        DailyAction.Note.Deed.READ -> if (n.shopping) "Listenize bakıyorum." else "Notlarınıza bakıyorum."
        DailyAction.Note.Deed.REMOVE -> "Listeden çıkarıyorum."
        DailyAction.Note.Deed.CLEAR -> "Siliyorum."
        DailyAction.Note.Deed.FIND -> "Bakıyorum."
    }
    fun confirmNote(n: DailyAction.Note) = when (n.deed) {
        DailyAction.Note.Deed.CLEAR -> if (n.shopping) "Alışveriş listeniz tamamen silinsin mi?" else "Bütün notlarınız silinsin mi?"
        else -> noting(n).removeSuffix("yorum.") + "yorum, doğru mu?"
    }

    fun withPerson(w: DailyAction.WithPerson) = w.contact.displayName.let { who ->
        when (w.deed) {
            PersonDeed.OPEN_CHAT, PersonDeed.VOICE_MESSAGE -> "$who ile yazışmanız açılıyor."
            PersonDeed.SAY_NUMBER, PersonDeed.SHOW_CARD -> "$who için rehbere bakıyorum."
            PersonDeed.SEND_LOCATION, PersonDeed.SEND_LIVE_LOCATION -> "Konumunuzu gönderiyorum."
            PersonDeed.SEND_CONTACT -> "Numarayı gönderiyorum."
        }
    }

    fun confirmWithPerson(w: DailyAction.WithPerson, app: String?) = w.contact.displayName.let { who ->
        when (w.deed) {
            PersonDeed.SEND_LOCATION -> "$app uygulamasından $who kişisine şu anki konumunuzu göndereyim mi?"
            PersonDeed.SEND_LIVE_LOCATION -> "$app uygulamasından $who kişisine canlı konumunuzu göndereyim mi? Bir süre nerede olduğunuzu görür."
            PersonDeed.SEND_CONTACT -> "$who kişisine ${w.other?.displayName} için kayıtlı numarayı göndereyim mi?"
            else -> "$who kişisi, doğru mu?"
        }
    }

    /** What the page is about, as the object of a sentence. */
    private fun pageName(p: PhonePage) = when (p) {
        PhonePage.RINGTONE -> "ses ve zil sesi ayarları"
        PhonePage.STORAGE -> "depolama alanı"
        PhonePage.BATTERY_USE -> "pil kullanımı"
        PhonePage.BATTERY_SAVER -> "pil tasarrufu"
        PhonePage.UPDATE -> "yazılım güncelleme sayfası"
        PhonePage.LANGUAGE -> "dil ayarları"
        PhonePage.FONT -> "yazı ayarları"
        PhonePage.KEYBOARD -> "klavye ayarları"
        PhonePage.FINGERPRINT -> "parmak izi ve güvenlik ayarları"
        PhonePage.LOCK -> "ekran kilidi ve güvenlik ayarları"
        PhonePage.PRIVACY -> "izin ve gizlilik ayarları"
        PhonePage.APPS -> "yüklü uygulamalar"
        PhonePage.NFC -> "NFC ayarı"
        PhonePage.HOTSPOT -> "internet paylaşma ayarı"
        PhonePage.WIFI_LIST -> "Wi-Fi ağları"
        PhonePage.BLUETOOTH_LIST -> "Bluetooth cihazları"
        PhonePage.DATA_USAGE -> "internet kullanımı"
        PhonePage.NIGHT_LIGHT -> "göz konforu ayarı"
        PhonePage.SCREEN_SAVER -> "ekran koruyucu ayarı"
        PhonePage.DISPLAY -> "ekran ayarları"
        PhonePage.DATE_TIME -> "tarih ve saat ayarı"
        PhonePage.ACCESSIBILITY -> "erişilebilirlik ayarları"
        PhonePage.ACCOUNTS -> "hesaplar"
        PhonePage.DEFAULT_APPS -> "varsayılan uygulamalar"
        PhonePage.CAST -> "ekranı yansıtma sayfası"
        PhonePage.PRINT -> "yazıcı ayarları"
        PhonePage.ABOUT -> "telefon bilgileri"
        PhonePage.NOTIFICATIONS -> "bildirim ayarları"
        PhonePage.EMERGENCY_INFO -> "acil durum bilgileri"
        PhonePage.LOCATION -> "konum ayarları"
        PhonePage.SIM -> "SIM kart ayarları"
        PhonePage.APP_NOTIFICATIONS -> "bildirim ayarları"
        PhonePage.APP_INFO -> "uygulama bilgileri"
    }

    /** What is left to the user there. */
    private fun pageHint(p: PhonePage) = when (p) {
        PhonePage.RINGTONE -> " Zil sesi satırına dokunup beğendiğinizi seçin."
        PhonePage.WIFI_LIST -> " Bağlanmak istediğinize dokunun."
        PhonePage.BLUETOOTH_LIST -> " Bağlamak istediğinize dokunun."
        PhonePage.HOTSPOT, PhonePage.NFC, PhonePage.NIGHT_LIGHT, PhonePage.BATTERY_SAVER -> " Düğmesine dokunup açabilirsiniz."
        PhonePage.APP_NOTIFICATIONS -> " Üstteki düğmeyle açıp kapatabilirsiniz."
        PhonePage.APP_INFO -> " İzinler ve depolama buradan değişir."
        PhonePage.CAST -> " Televizyonunuzun adına dokunun."
        else -> ""
    }

    fun openingPage(p: PhonePage) = "${cap(pageName(p))} açılıyor."
    fun confirmPage(p: PhonePage) = "${cap(pageName(p))} açılsın mı?"
    fun pageOpen(p: PhonePage, app: tr.yasliasistan.core.decision.InstalledApp? = null) =
        (if (app == null) cap(pageName(p)) else "${app.label} için ${pageName(p)}") + " ekranda." + pageHint(p)
    fun openingAppPage(p: PhonePage, app: tr.yasliasistan.core.decision.InstalledApp) = "${app.label} için ${pageName(p)} açılıyor."

    fun pressing(d: ScreenDeed) = when (d) {
        ScreenDeed.LIKE -> "Beğeniyorum."
        ScreenDeed.SUBSCRIBE -> "Abone oluyorum."
        ScreenDeed.SHARE -> "Paylaşma seçeneklerini açıyorum."
        ScreenDeed.FULL_SCREEN -> "Tam ekran yapıyorum."
        ScreenDeed.SKIP_AD -> "Reklamı geçiyorum."
        ScreenDeed.CAPTIONS -> "Altyazıya dokunuyorum."
        ScreenDeed.WATCH_LATER -> "Daha sonra izlemek için kaydediyorum."
        ScreenDeed.FAVOURITE -> "Favorilere ekliyorum."
        ScreenDeed.DELETE -> "Siliyorum."
        ScreenDeed.REFRESH -> "Sayfayı yeniliyorum."
        ScreenDeed.NEW_TAB -> "Yeni sekme açıyorum."
        ScreenDeed.SHUTTER -> "Çekiyorum."
        ScreenDeed.SPEAKER -> "Hoparlöre dokunuyorum."
        ScreenDeed.FLIP_CAMERA -> "Kamerayı çeviriyorum."
        ScreenDeed.COMMENTS -> "Yorumları açıyorum."
        ScreenDeed.DISLIKE -> "Beğenmediğinizi işaretliyorum."
        ScreenDeed.CLOSE_POPUP -> "Kapatıyorum."
        ScreenDeed.REFUSE_COOKIES -> "Pencereyi kapatıyorum."
    }

    fun confirmPressing(d: ScreenDeed) = when (d) {
        ScreenDeed.DELETE -> "Ekrandakini sileyim mi?"
        ScreenDeed.LIKE -> "Beğeneyim mi?"
        ScreenDeed.SUBSCRIBE -> "Kanala abone olayım mı?"
        ScreenDeed.SHARE -> "Paylaşma seçeneklerini açayım mı?"
        else -> "Bunu yapayım mı?"
    }

    fun pressed(d: ScreenDeed) = when (d) {
        ScreenDeed.LIKE -> "Beğendim."
        ScreenDeed.SUBSCRIBE -> "Abone oldum."
        ScreenDeed.SHARE -> "Kiminle paylaşacağınızı seçin."
        ScreenDeed.FULL_SCREEN -> "Tam ekran oldu."
        ScreenDeed.SKIP_AD -> "Reklamı geçtim."
        ScreenDeed.CAPTIONS -> "Altyazı düğmesine dokundum."
        ScreenDeed.WATCH_LATER -> "Kaydettim."
        ScreenDeed.FAVOURITE -> "Favorilere ekledim."
        ScreenDeed.DELETE -> "Sildim."
        ScreenDeed.REFRESH -> "Sayfayı yeniledim."
        ScreenDeed.NEW_TAB -> "Yeni sekme açık."
        ScreenDeed.SHUTTER -> "Çektim."
        ScreenDeed.SPEAKER -> "Hoparlöre dokundum."
        ScreenDeed.FLIP_CAMERA -> "Kamerayı çevirdim."
        ScreenDeed.COMMENTS -> "Yorumlar ekranda."
        ScreenDeed.DISLIKE -> "Beğenmediğinizi işaretledim."
        ScreenDeed.CLOSE_POPUP -> "Kapattım."
        ScreenDeed.REFUSE_COOKIES -> "Çerez penceresini kapattım."
    }

    fun nextAlarm(at: java.time.LocalDateTime?, now: java.time.LocalDateTime): String {
        if (at == null) return "Kurulu alarmınız yok."
        val day = when (java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())) {
            0L -> "bugün"
            1L -> "yarın"
            else -> days[at.dayOfWeek.value - 1] + " günü"
        }
        return "Sıradaki alarmınız $day ${time(at.hour, at.minute)}."
    }

    fun timerLeft(seconds: Int) = "Zamanlayıcının bitmesine ${length(seconds)} var."

    fun running(minutes: Long): String {
        val d = minutes / 1440
        val h = minutes / 60 % 24
        val m = minutes % 60
        return "Telefonunuz " + when {
            d > 0 -> "$d gün" + if (h > 0) " $h saattir" else "dür"
            h > 0 -> "$h saat" + if (m > 0) " $m dakikadır" else "tir"
            else -> "$m dakikadır"
        } + " açık." + if (d >= 14) " Arada bir yeniden başlatmak iyi gelir." else ""
    }

    fun storage(s: PhoneFacts.Storage): String {
        val free = s.freeBytes / 1_000_000_000.0
        val total = s.totalBytes / 1_000_000_000.0
        // Sold as 64, 128, 256: the system's own share is counted in.
        val sold = generateSequence(8) { it * 2 }.first { it >= total * 0.98 }
        val left = if (free < 10) String.format(java.util.Locale.forLanguageTag("tr"), "%.1f", free) else free.toInt().toString()
        val tight = if (free < total * 0.1) " Yer azalmış, kullanmadığınız fotoğraf ve uygulamaları silebilirsiniz." else ""
        return "$sold gigabaytın $left gigabaytı boş.$tight"
    }

    fun screenStep(s: SystemScreen, up: Boolean) = when (s) {
        SystemScreen.TEXT_SIZE -> if (up) "Yazıları büyütüyorum." else "Yazıları küçültüyorum."
        SystemScreen.BRIGHTNESS -> if (up) "Ekranı parlaklaştırıyorum." else "Ekranı kısıyorum."
    }

    fun confirmScreenStep(s: SystemScreen, up: Boolean) = when (s) {
        SystemScreen.TEXT_SIZE -> if (up) "Yazıları büyüteyim mi?" else "Yazıları küçülteyim mi?"
        SystemScreen.BRIGHTNESS -> if (up) "Ekranı parlaklaştırayım mı?" else "Ekranı kısayım mı?"
    }

    fun camera(video: Boolean) = if (video) "Kamerayı video için açıyorum." else "Kamerayı açıyorum."
    fun confirmCamera() = "Kamerayı açayım mı?"
    fun photos(latest: Boolean) = if (latest) "Son fotoğrafınızı açıyorum." else "Fotoğraflarınızı açıyorum."
    fun confirmPhotos() = "Fotoğraflarınızı açayım mı?"

    // --- Reaching out ----------------------------------------------------------------------------

    /** "05551112233" -> "0555 111 22 33": read out in groups. */
    fun grouped(number: String): String {
        val d = number.filter(Char::isDigit)
        val plus = if (number.trim().startsWith("+")) "+" else ""
        return plus + when {
            d.length == 11 && d.startsWith("0") -> listOf(d.substring(0, 4), d.substring(4, 7), d.substring(7, 9), d.substring(9)).joinToString(" ")
            d.length == 10 -> listOf(d.substring(0, 3), d.substring(3, 6), d.substring(6, 8), d.substring(8)).joinToString(" ")
            d.length == 7 -> listOf(d.substring(0, 3), d.substring(3, 5), d.substring(5)).joinToString(" ")
            else -> d
        }
    }

    fun confirmCallNumber(number: String) = "${grouped(number)} numarasını arayayım mı?"
    fun callingNumber() = "Arıyorum."
    fun confirmAppCall(name: String, app: String, video: Boolean, exact: Boolean): String {
        val how = if (video) "görüntülü" else "sesli"
        return if (exact) "$name kişisini $app üzerinden $how arayayım mı?" else "Rehberde en yakın kişi $name. Onu $app üzerinden $how arayayım mı?"
    }
    fun appCalling(name: String, video: Boolean) = if (video) "$name için görüntülü arama başlatıyorum." else "$name için sesli arama başlatıyorum."
    fun addContact(name: String?) = if (name == null) "Yeni kişi sayfasını açıyorum. Bilgileri yazıp Kaydet'e dokunun." else "$name için kayıt sayfasını açıyorum. Kontrol edip Kaydet'e dokunun."
    fun confirmAddContact() = "Yeni kişi sayfasını açayım mı?"
    fun calls() = "Aramalarınızı açıyorum."
    fun confirmCalls() = "Aramalarınızı açayım mı?"

    fun search(s: DailyAction.Search) = when (s.place) {
        SearchPlace.WEB -> "İnternette arıyorum: ${s.query}."
        SearchPlace.IMAGES -> "Resimlerini arıyorum: ${s.query}."
        SearchPlace.MAP -> "Haritada arıyorum: ${s.query}."
        SearchPlace.ROUTE -> "Yol tarifini açıyorum: ${s.query}."
        SearchPlace.YOUTUBE -> "YouTube'da arıyorum: ${s.query}."
    }

    fun media(k: MediaKey) = when (k) {
        MediaKey.PAUSE -> "Durduruyorum."
        MediaKey.PLAY -> "Devam ettiriyorum."
        MediaKey.NEXT -> "Sıradakine geçiyorum."
        MediaKey.PREVIOUS -> "Öncekine dönüyorum."
        MediaKey.FORWARD -> "İleri alıyorum."
        MediaKey.BACK -> "Geri alıyorum."
        MediaKey.RESTART -> "Başa alıyorum."
    }

    fun confirmMedia(k: MediaKey) = when (k) {
        MediaKey.PAUSE -> "Çalanı durdurayım mı?"
        MediaKey.PLAY -> "Devam ettireyim mi?"
        MediaKey.NEXT -> "Sıradakine geçeyim mi?"
        MediaKey.PREVIOUS -> "Öncekine döneyim mi?"
        MediaKey.FORWARD -> "İleri alayım mı?"
        MediaKey.BACK -> "Geri alayım mı?"
        MediaKey.RESTART -> "Başa alayım mı?"
    }

    /** The key was pressed, but nobody can see whether the player listened. */
    fun seekTried() = "Denedim. Olmadıysa ekrandaki çubuğu parmağınızla kaydırın."

    fun mediaDone(k: MediaKey) = when (k) {
        MediaKey.PAUSE -> "Durdurdum."
        MediaKey.PLAY -> "Devam ediyor."
        MediaKey.NEXT -> "Sıradakine geçtim."
        MediaKey.PREVIOUS -> "Öncekine döndüm."
        MediaKey.FORWARD -> "İleri aldım."
        MediaKey.BACK -> "Geri aldım."
        MediaKey.RESTART -> "Baştan başlattım."
    }

    fun player(a: DailyAction.SetPlayer) = when {
        a.speed == 100 -> "Videoyu normal hıza alıyorum."
        a.speed != null -> if (a.speed > 100) "Videoyu hızlandırıyorum." else "Videoyu yavaşlatıyorum."
        a.sharper == true -> "Görüntüyü netleştiriyorum."
        else -> "Görüntü kalitesini düşürüyorum."
    }

    fun playerDone(a: DailyAction.SetPlayer) = when {
        a.speed == 100 -> "Video normal hızda."
        a.speed != null -> if (a.speed > 100) "Videoyu hızlandırdım." else "Videoyu yavaşlattım."
        a.sharper == true -> "Görüntü daha net olacak."
        else -> "Video artık daha az internet harcayacak."
    }

    fun play(p: DailyAction.Play) = if (p.channel) "${p.query} kanalını açıyorum." else "YouTube'da açıyorum: ${p.query}."
    fun confirmPlay(p: DailyAction.Play) = if (p.channel) "${p.query} kanalını açayım mı?" else "YouTube'da ${p.query} açayım mı?"
    fun played(watch: Boolean) = if (watch) "Açıldı. İyi seyirler." else "Açıldı. İyi dinlemeler."
    fun askPlay(watch: Boolean) = if (watch) "Ne izlemek istersiniz?" else "Ne dinlemek istersiniz?"
    fun downloads() = "İndirilenler klasörünü açıyorum."
    fun confirmDownloads() = "İndirilenler klasörünü açayım mı?"

    fun confirmSearch(s: DailyAction.Search) = search(s).removeSuffix(".") + ". Doğru mu?"
    fun askQuery(place: SearchPlace) = when (place) {
        SearchPlace.WEB, SearchPlace.IMAGES, SearchPlace.YOUTUBE -> "Ne arayayım?"
        SearchPlace.MAP -> "Nereyi arayayım?"
        SearchPlace.ROUTE -> "Nereye gitmek istiyorsunuz?"
    }

    // --- Apps, pharmacy, back to how it was ---------------------------------------------------------

    fun askApp() = "Hangi uygulamayı indireyim?"
    fun store(s: DailyAction.StoreJob) = if (s.deed == StoreDeed.INSTALL) "${s.name} uygulamasını indiriyorum." else "${s.name} uygulamasını güncelliyorum."
    fun confirmStore(s: DailyAction.StoreJob) = if (s.deed == StoreDeed.INSTALL) "${s.name} uygulamasını indireyim mi?" else "${s.name} uygulamasını güncelleyeyim mi?"
    fun removing(r: DailyAction.RemoveApp) = "${r.app.label} uygulamasını kaldırıyorum."
    fun confirmRemoving(r: DailyAction.RemoveApp) = "${r.app.label} uygulamasını telefondan sileyim mi?"

    fun askDistrict() = "Hangi ilçedesiniz?"
    fun pharmacy(p: DailyAction.FindPharmacy) = "${p.place} için bugünün nöbetçi eczanesine bakıyorum."
    fun confirmPharmacy(p: DailyAction.FindPharmacy) = "${p.place} için nöbetçi eczaneye bakayım mı?"

    fun restoring(w: Restorable) = when (w) {
        Restorable.BRIGHTNESS -> "Parlaklığı eski haline getiriyorum."
        Restorable.TEXT_SIZE -> "Yazıları eski boyuna getiriyorum."
        Restorable.SOUND -> "Sesi eski haline getiriyorum."
    }
    fun confirmRestoring(w: Restorable) = when (w) {
        Restorable.BRIGHTNESS -> "Parlaklığı eski haline getireyim mi?"
        Restorable.TEXT_SIZE -> "Yazıları eski boyuna getireyim mi?"
        Restorable.SOUND -> "Sesi eski haline getireyim mi?"
    }

    /** "23 Nisan 2027 cuma". */
    fun dayName(d: LocalDate) = "${d.dayOfMonth} ${months[d.monthValue - 1]} ${d.year} ${days[d.dayOfWeek.value - 1]}"

    fun emergency() = "Acil yardım sayfasını açıyorum. Aramak için kırmızı düğmeye basın."
    fun confirmEmergency() = "Acil yardım sayfasını açayım mı?"

    // --- Teaching (B3) ---------------------------------------------------------------------------

    fun askWhatToTeach() = "Neyi öğretmemi istersiniz?"
    fun teach() = "Tamam."
    /** One short sentence; the steps themselves say where to touch. */
    fun teachIntro(t: DailyAction.Teach): String = when (val job = t.task) {
        is DailyAction.SetAlarm -> "${cap(time(job.hour, job.minute))} için alarm kuralım."
        is DailyAction.SetSwitch -> cap(toggleObject(job.toggle)) + if (job.on) " açalım." else " kapatalım."
        else -> "Birlikte yapalım."
    }
    fun confirmTeach() = "Bunu size adım adım göstereyim mi?"
    fun cannotTeach() = "Bunu adım adım gösteremiyorum."

    // --- Message text ----------------------------------------------------------------------------

    fun confirmMessageText(name: String, app: String, text: String) = "$name kişisine $app ile şunu göndereyim mi: \"$text\"?"
    fun confirmMessageTextInexact(name: String, app: String, text: String) =
        "Rehberde en yakın kişi $name. Ona $app ile şunu göndereyim mi: \"$text\"?"
    fun callOrMessage(name: String) = "$name. Arayayım mı, mesaj mı yazayım?"

    fun askMessageText() = "Ne yazmamı istersiniz?"

    private fun cap(s: String): String = if (s.startsWith("i")) "İ" + s.drop(1) else s.replaceFirstChar { it.uppercaseChar() }
}
