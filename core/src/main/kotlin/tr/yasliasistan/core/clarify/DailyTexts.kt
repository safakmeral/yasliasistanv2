package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SearchPlace
import java.time.LocalDate
import java.time.LocalTime

/**
 * Turkish sentences of the everyday jobs (B2; NFG-05: short, one question). They live here and not
 * in strings.xml because most are built from times, numbers and days, which the unit tests check
 * word by word (docs/SAPMALAR.md, final plan). Names are placed so that they need no case ending.
 */
object DailyTexts {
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
    fun cancelAlarm() = "Alarmlarınızı açıyorum. Kapatmak istediğiniz alarmın yanındaki düğmeye dokunun."
    fun shifted(a: DailyAction.SetAlarm) =
        "Yeni alarmı ${time(a.hour, a.minute)} için kuruyorum. Eski alarm da duruyor; isterseniz Saat uygulamasından kapatın."

    fun timer(seconds: Int) = "${cap(length(seconds))} sayıyorum."
    fun confirmTimer(seconds: Int) = "${cap(length(seconds))} için zamanlayıcı kurayım mı?"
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

    fun abilities() = "Saati söyler, alarm kurar, feneri açarım. Birini arar, mesaj yazarım. " +
        "“Feneri aç” ya da “Yazıları büyüt” deyin. Kendiniz öğrenmek isterseniz “öğret” deyin."

    fun batteryUnknown() = "Şarj durumunu şu an okuyamadım."

    // --- Phone -----------------------------------------------------------------------------------

    fun torch(on: Boolean) = if (on) "Feneri yakıyorum." else "Feneri söndürüyorum."
    fun confirmTorch(on: Boolean) = if (on) "Feneri yakayım mı?" else "Feneri söndüreyim mi?"
    fun silence(on: Boolean) = if (on) "Telefonu sessize alıyorum." else "Telefonun sesini geri açıyorum."
    fun confirmSilence(on: Boolean) = if (on) "Telefonu sessize alayım mı?" else "Telefonu sessizden çıkarayım mı?"
    fun volume(percent: Int) = if (percent == 100) "Sesi sonuna kadar açıyorum." else "Sesi yüzde $percent yapıyorum."
    fun confirmVolume(percent: Int) = "Sesi yüzde $percent yapayım mı?"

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
    }

    fun confirmMove(m: PhoneMove) = when (m) {
        PhoneMove.HOME -> "Ana ekrana döneyim mi?"
        PhoneMove.BACK -> "Geri döneyim mi?"
        PhoneMove.NOTIFICATIONS -> "Bildirimlerinizi açayım mı?"
        PhoneMove.SCREENSHOT -> "Ekran görüntüsü alayım mı?"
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
        SearchPlace.MAP -> "Haritada arıyorum: ${s.query}."
        SearchPlace.ROUTE -> "Yol tarifini açıyorum: ${s.query}."
        SearchPlace.YOUTUBE -> "YouTube'da arıyorum: ${s.query}."
    }

    fun play(p: DailyAction.Play) = "YouTube'da açıyorum: ${p.query}."
    fun confirmPlay(p: DailyAction.Play) = "YouTube'da ${p.query} açayım mı?"
    fun played(watch: Boolean) = if (watch) "Açıldı. İyi seyirler." else "Açıldı. İyi dinlemeler."
    fun askPlay(watch: Boolean) = if (watch) "Ne izlemek istersiniz?" else "Ne dinlemek istersiniz?"
    fun downloads() = "İndirilenler klasörünü açıyorum."
    fun confirmDownloads() = "İndirilenler klasörünü açayım mı?"

    fun confirmSearch(s: DailyAction.Search) = search(s).removeSuffix(".") + ". Doğru mu?"
    fun askQuery(place: SearchPlace) = when (place) {
        SearchPlace.WEB, SearchPlace.YOUTUBE -> "Ne arayayım?"
        SearchPlace.MAP -> "Nereyi arayayım?"
        SearchPlace.ROUTE -> "Nereye gitmek istiyorsunuz?"
    }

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
